package com.imgzip.compressor.data

import android.content.Context
import com.imgzip.compressor.service.BatchKeepAliveService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.max

/**
 * 进程级批量任务调度器：
 * 将压缩与批量时间还原的协程生命周期从 ViewModel 解耦到 Application 级别，
 * 配合 [BatchKeepAliveService]（ForegroundService + PARTIAL_WAKE_LOCK），
 * 确保切到桌面或息屏期间只要未在最近任务划掉应用即可持续运行。
 */
object BatchWorkRunner {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _compressUi = MutableStateFlow<CompressUiState>(CompressUiState.Idle)
    val compressUi: StateFlow<CompressUiState> = _compressUi

    private val _timeScanUi = MutableStateFlow<TimeScanUiState>(TimeScanUiState.Idle)
    val timeScanUi: StateFlow<TimeScanUiState> = _timeScanUi

    private val _timeRestoreUi = MutableStateFlow<TimeRestoreUiState>(TimeRestoreUiState.Idle)
    val timeRestoreUi: StateFlow<TimeRestoreUiState> = _timeRestoreUi

    @Volatile private var compressJob: Job? = null
    @Volatile private var scanJob: Job? = null
    @Volatile private var restoreJob: Job? = null

    fun setCompressUi(state: CompressUiState) {
        _compressUi.value = state
    }

    fun resetTimeStates() {
        scanJob?.cancel()
        _timeScanUi.value = TimeScanUiState.Idle
        if (_timeRestoreUi.value !is TimeRestoreUiState.Running) {
            _timeRestoreUi.value = TimeRestoreUiState.Idle
        }
    }

    fun cancelTimeScan() {
        scanJob?.cancel()
        if (_timeScanUi.value is TimeScanUiState.Scanning) {
            _timeScanUi.value = TimeScanUiState.Idle
        }
    }

    fun resetTimeRestoreDialog() {
        if (_timeRestoreUi.value !is TimeRestoreUiState.Running) {
            _timeRestoreUi.value = TimeRestoreUiState.Idle
        }
    }

    fun startCompression(
        ctx: Context,
        targets: List<PhotoItem>,
        cfg: CompressSettings,
        onFinishedRefresh: suspend () -> Unit,
    ) {
        val appCtx = ctx.applicationContext
        val total = targets.size
        if (total == 0) {
            _compressUi.value = CompressUiState.Idle
            return
        }
        compressJob?.cancel()
        compressJob = scope.launch {
            _compressUi.value = CompressUiState.Running(0, total)
            BatchKeepAliveService.startOrUpdate(
                ctx = appCtx,
                title = "ImageUltra 正在压缩照片",
                text = "0 / $total · 切到桌面或息屏仍可继续",
                progress = 0,
                max = total,
            )
            var lastNotifAt = 0L
            var success = 0
            var failed = 0
            var savedBytes = 0L
            try {
                for ((index, item) in targets.withIndex()) {
                    ensureActive()
                    try {
                        val res = CompressionEngine.compressOne(
                            ctx = appCtx,
                            uri = item.uri,
                            cfg = cfg,
                            fallbackDateTaken = item.dateTaken,
                            fallbackModifiedSec = item.dateModified,
                            fallbackAddedSec = item.dateAdded,
                        )
                        val ok = if (cfg.saveMode == SaveMode.OVERWRITE) {
                            MediaWriter.writeOverwrite(appCtx, item, res)
                        } else {
                            MediaWriter.writeCopy(appCtx, item, res) != null
                        }
                        res.tempFile.delete()
                        if (ok) {
                            success++
                            savedBytes += max(0L, item.size - res.bytes)
                        } else {
                            failed++
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed++
                    }
                    val done = index + 1
                    _compressUi.value = CompressUiState.Running(done, total)
                    val now = System.currentTimeMillis()
                    if (done == total || now - lastNotifAt >= 450L) {
                        lastNotifAt = now
                        BatchKeepAliveService.startOrUpdate(
                            ctx = appCtx,
                            title = "ImageUltra 正在压缩照片",
                            text = "$done / $total · 切到桌面或息屏仍可继续",
                            progress = done,
                            max = total,
                        )
                    }
                }
                _compressUi.value = CompressUiState.Done(success, failed, savedBytes)
                runCatching { onFinishedRefresh() }
            } catch (_: CancellationException) {
                if (_compressUi.value is CompressUiState.Running) {
                    _compressUi.value = CompressUiState.Idle
                }
            } finally {
                compressJob = null
                stopServiceIfIdle(appCtx)
            }
        }
    }

    fun startTimeScan(
        ctx: Context,
        bucketIds: Set<Long>?,
        processedOnly: Boolean,
    ) {
        val appCtx = ctx.applicationContext
        scanJob?.cancel()
        scanJob = scope.launch {
            _timeScanUi.value = TimeScanUiState.Scanning(0, 0, 0)
            var startedForeground = false
            try {
                val summary = runScanInternal(appCtx, bucketIds, processedOnly) { done, total, issues ->
                    _timeScanUi.value = TimeScanUiState.Scanning(done, total, issues)
                    if (total > 40 && (done == 0 || done == total || done % 25 == 0)) {
                        startedForeground = true
                        BatchKeepAliveService.startOrUpdate(
                            ctx = appCtx,
                            title = "ImageUltra 正在检测照片时间",
                            text = "$done / $total · 已发现 $issues 张异常",
                            progress = done,
                            max = total,
                        )
                    }
                }
                _timeScanUi.value = TimeScanUiState.Ready(summary)
            } catch (_: CancellationException) {
                if (_timeScanUi.value is TimeScanUiState.Scanning) {
                    _timeScanUi.value = TimeScanUiState.Idle
                }
            } finally {
                scanJob = null
                if (startedForeground) stopServiceIfIdle(appCtx)
            }
        }
    }

    fun startTimeRestore(
        ctx: Context,
        issues: List<TimeAuditItem>,
        bucketIds: Set<Long>?,
        processedOnly: Boolean,
        onFinishedRefresh: suspend () -> Unit,
    ) {
        val appCtx = ctx.applicationContext
        val total = issues.size
        if (total == 0) return
        restoreJob?.cancel()
        restoreJob = scope.launch {
            _timeRestoreUi.value = TimeRestoreUiState.Running(0, total)
            BatchKeepAliveService.startOrUpdate(
                ctx = appCtx,
                title = "ImageUltra 正在还原照片时间",
                text = "0 / $total · 切到桌面或息屏仍可继续",
                progress = 0,
                max = total,
            )
            var lastNotifAt = 0L
            var success = 0
            var failed = 0
            try {
                for ((index, audit) in issues.withIndex()) {
                    ensureActive()
                    val ok = try {
                        MediaWriter.restoreTimestamps(appCtx, audit)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        false
                    }
                    if (ok) success++ else failed++
                    val done = index + 1
                    _timeRestoreUi.value = TimeRestoreUiState.Running(done, total)
                    val now = System.currentTimeMillis()
                    if (done == total || now - lastNotifAt >= 450L) {
                        lastNotifAt = now
                        BatchKeepAliveService.startOrUpdate(
                            ctx = appCtx,
                            title = "ImageUltra 正在还原照片时间",
                            text = "$done / $total · 切到桌面或息屏仍可继续",
                            progress = done,
                            max = total,
                        )
                    }
                }
                _timeRestoreUi.value = TimeRestoreUiState.Done(success, failed)
                // 还原完成后立即复检，刷新最新一致状态与相册数据
                val refreshed = runCatching {
                    runScanInternal(appCtx, bucketIds, processedOnly) { _, _, _ -> }
                }.getOrNull()
                if (refreshed != null) {
                    _timeScanUi.value = TimeScanUiState.Ready(refreshed)
                }
                runCatching { onFinishedRefresh() }
            } catch (_: CancellationException) {
                if (_timeRestoreUi.value is TimeRestoreUiState.Running) {
                    _timeRestoreUi.value = TimeRestoreUiState.Idle
                }
            } finally {
                restoreJob = null
                stopServiceIfIdle(appCtx)
            }
        }
    }

    private suspend fun runScanInternal(
        ctx: Context,
        bucketIds: Set<Long>?,
        processedOnly: Boolean,
        onProgress: (done: Int, total: Int, issuesFound: Int) -> Unit,
    ): TimeScanSummary {
        val (candidates, siblingOriginals) = MediaRepository.loadTimeRestoreCandidates(
            ctx = ctx,
            bucketIds = bucketIds,
            processedOnly = processedOnly,
        )
        val total = candidates.size
        onProgress(0, total, 0)
        var clean = 0
        var noOrig = 0
        var exifBad = 0
        var physBad = 0
        var msBad = 0
        val issues = mutableListOf<TimeAuditItem>()
        var lastEmit = 0L

        for ((index, photo) in candidates.withIndex()) {
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            val match = MediaRepository.COMPRESSED_COPY_REGEX.find(photo.name)
            val sibling = match?.groupValues?.get(1)?.let { base -> siblingOriginals[photo.bucketId to base] }
            val audit = TimePreserve.inspectTimeState(ctx, photo, sibling)
            when {
                audit == null -> noOrig++
                !audit.needsAnyFix -> clean++
                else -> {
                    if (audit.needsExifFix) exifBad++
                    if (audit.needsPhysicalFix) physBad++
                    if (audit.needsMediaStoreFix) msBad++
                    issues += audit
                }
            }
            val done = index + 1
            val now = System.currentTimeMillis()
            if (done == total || now - lastEmit >= 120L) {
                lastEmit = now
                onProgress(done, total, issues.size)
            }
        }

        return TimeScanSummary(
            totalCandidates = total,
            cleanCount = clean,
            noOriginalExifCount = noOrig,
            exifMismatchCount = exifBad,
            physicalMismatchCount = physBad,
            mediaStoreMismatchCount = msBad,
            issueItems = issues,
        )
    }

    fun cancelAll() {
        compressJob?.cancel()
        scanJob?.cancel()
        restoreJob?.cancel()
    }

    private fun stopServiceIfIdle(ctx: Context) {
        val anyRunning = (compressJob?.isActive == true) ||
            (scanJob?.isActive == true) ||
            (restoreJob?.isActive == true)
        if (!anyRunning) {
            BatchKeepAliveService.stop(ctx)
        }
    }
}
