package com.imgzip.compressor

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.imgzip.compressor.data.Album
import com.imgzip.compressor.data.BatchWorkRunner
import com.imgzip.compressor.data.CompressSettings
import com.imgzip.compressor.data.CompressUiState
import com.imgzip.compressor.data.CompressionEngine
import com.imgzip.compressor.data.FilterState
import com.imgzip.compressor.data.MediaRepository
import com.imgzip.compressor.data.PhotoItem
import com.imgzip.compressor.data.SaveMode
import com.imgzip.compressor.data.SelectionInfo
import com.imgzip.compressor.data.TimeRestoreScope
import com.imgzip.compressor.data.TimeRestoreUiState
import com.imgzip.compressor.data.TimeScanUiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 全局应用状态与压缩流程编排 */
class AppViewModel(app: Application) : AndroidViewModel(app) {

    fun appContext(): Context = getApplication()

    /* ---------- 导航 ---------- */
    private val _currentAlbum = MutableStateFlow<Album?>(null)
    val currentAlbum: StateFlow<Album?> = _currentAlbum
    private val _inCompress = MutableStateFlow(false)
    val inCompress: StateFlow<Boolean> = _inCompress
    private val _inTimeRestore = MutableStateFlow(false)
    val inTimeRestore: StateFlow<Boolean> = _inTimeRestore
    private val _timeRestoreAlbum = MutableStateFlow<Album?>(null)
    val timeRestoreAlbum: StateFlow<Album?> = _timeRestoreAlbum
    private val _timeRestoreScope = MutableStateFlow(TimeRestoreScope.PROCESSED_ONLY)
    val timeRestoreScope: StateFlow<TimeRestoreScope> = _timeRestoreScope
    private val _timeAllAlbums = MutableStateFlow(true)
    val timeAllAlbums: StateFlow<Boolean> = _timeAllAlbums
    private val _timeSelectedBucketIds = MutableStateFlow<Set<Long>>(emptySet())
    val timeSelectedBucketIds: StateFlow<Set<Long>> = _timeSelectedBucketIds
    private val _timeScopeDirty = MutableStateFlow(false)
    val timeScopeDirty: StateFlow<Boolean> = _timeScopeDirty
    private val _selectedTimeIssueIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedTimeIssueIds: StateFlow<Set<Long>> = _selectedTimeIssueIds

    /* ---------- 相册 ---------- */
    private val _albums = MutableStateFlow<List<Album>>(emptyList())
    val albums: StateFlow<List<Album>> = _albums
    private val _albumsLoading = MutableStateFlow(false)
    val albumsLoading: StateFlow<Boolean> = _albumsLoading

    /* ---------- 相册内照片与筛选 ---------- */
    private val _items = MutableStateFlow<List<PhotoItem>>(emptyList())
    private val _itemsLoading = MutableStateFlow(false)
    val itemsLoading: StateFlow<Boolean> = _itemsLoading
    private val _filters = MutableStateFlow(FilterState())
    val filters: StateFlow<FilterState> = _filters
    private val _selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    val selectedIds: StateFlow<Set<Long>> = _selectedIds

    /** 筛选后的照片（界面网格的数据源） */
    val filteredItems: StateFlow<List<PhotoItem>> =
        combine(_items, _filters) { list, f -> list.filter { f.matches(it) } }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 实时统计：已选 X 张 · 共 Y 体积 */
    val selection: StateFlow<SelectionInfo> =
        combine(_items, _selectedIds) { list, ids ->
            val sel = list.filter { it.id in ids }
            SelectionInfo(sel.size, sel.sumOf { it.size })
        }.stateIn(viewModelScope, SharingStarted.Eagerly, SelectionInfo(0, 0))

    /* ---------- 压缩设置 ---------- */
    private val _settings = MutableStateFlow(CompressSettings())
    val settings: StateFlow<CompressSettings> = _settings

    /** 单张预估体积（基于真实编码采样） */
    private val _estimate = MutableStateFlow<Long?>(null)
    val estimate: StateFlow<Long?> = _estimate
    private val _estimateLoading = MutableStateFlow(false)
    val estimateLoading: StateFlow<Boolean> = _estimateLoading
    private var estimateJob: Job? = null

    /* ---------- 压缩与时间还原流程（由进程级 BatchWorkRunner 托管以支持后台保活） ---------- */
    val compressUi: StateFlow<CompressUiState> = BatchWorkRunner.compressUi
    val timeScanUi: StateFlow<TimeScanUiState> = BatchWorkRunner.timeScanUi
    val timeRestoreUi: StateFlow<TimeRestoreUiState> = BatchWorkRunner.timeRestoreUi

    init {
        viewModelScope.launch {
            timeScanUi.collect { state ->
                if (state is TimeScanUiState.Ready) {
                    _selectedTimeIssueIds.value = state.summary.issueItems.map { it.photo.id }.toSet()
                }
            }
        }
    }

    fun onPermissionGranted() = loadAlbums()

    fun loadAlbums() {
        viewModelScope.launch {
            _albumsLoading.value = true
            _albums.value = MediaRepository.loadAlbums(appContext())
            _albumsLoading.value = false
        }
    }

    fun openAlbum(album: Album) {
        _currentAlbum.value = album
        _inCompress.value = false
        _inTimeRestore.value = false
        _selectedIds.value = emptySet()
        BatchWorkRunner.setCompressUi(CompressUiState.Idle)
        viewModelScope.launch {
            _itemsLoading.value = true
            _items.value = MediaRepository.loadAlbumItems(appContext(), album.bucketId)
            _itemsLoading.value = false
        }
    }

    fun closeAlbum() {
        _currentAlbum.value = null
        _inCompress.value = false
        _inTimeRestore.value = false
        _selectedIds.value = emptySet()
        BatchWorkRunner.setCompressUi(CompressUiState.Idle)
    }

    /* ---------- 批量时间还原页 ---------- */
    fun openTimeRestore(album: Album? = null) {
        _timeRestoreAlbum.value = album
        if (album != null) {
            _timeAllAlbums.value = false
            _timeSelectedBucketIds.value = setOf(album.bucketId)
        } else {
            _timeAllAlbums.value = true
            _timeSelectedBucketIds.value = _albums.value.map { it.bucketId }.toSet()
        }
        _timeScopeDirty.value = false
        _selectedTimeIssueIds.value = emptySet()
        BatchWorkRunner.resetTimeStates()
        _inCompress.value = false
        _inTimeRestore.value = true
    }

    fun closeTimeRestore() {
        _inTimeRestore.value = false
        BatchWorkRunner.resetTimeStates()
    }

    fun setTimeRestoreScope(scope: TimeRestoreScope) {
        if (_timeRestoreScope.value == scope) return
        _timeRestoreScope.value = scope
        if (timeScanUi.value !is TimeScanUiState.Idle) {
            BatchWorkRunner.cancelTimeScan()
            _timeScopeDirty.value = timeScanUi.value is TimeScanUiState.Ready
        }
    }

    fun setTimeAllAlbums(all: Boolean) {
        if (_timeAllAlbums.value == all) return
        _timeAllAlbums.value = all
        if (!all && _timeSelectedBucketIds.value.isEmpty()) {
            _timeSelectedBucketIds.value = _albums.value.map { it.bucketId }.toSet()
        }
        if (timeScanUi.value !is TimeScanUiState.Idle) {
            BatchWorkRunner.cancelTimeScan()
            _timeScopeDirty.value = timeScanUi.value is TimeScanUiState.Ready
        }
    }

    fun toggleTimeAlbum(bucketId: Long) {
        _timeAllAlbums.value = false
        _timeSelectedBucketIds.value = _timeSelectedBucketIds.value.let {
            if (bucketId in it) it - bucketId else it + bucketId
        }
        if (timeScanUi.value !is TimeScanUiState.Idle) {
            BatchWorkRunner.cancelTimeScan()
            _timeScopeDirty.value = timeScanUi.value is TimeScanUiState.Ready
        }
    }

    fun selectAllTimeAlbums() {
        _timeAllAlbums.value = false
        _timeSelectedBucketIds.value = _albums.value.map { it.bucketId }.toSet()
        if (timeScanUi.value !is TimeScanUiState.Idle) {
            BatchWorkRunner.cancelTimeScan()
            _timeScopeDirty.value = timeScanUi.value is TimeScanUiState.Ready
        }
    }

    fun clearTimeAlbums() {
        _timeAllAlbums.value = false
        _timeSelectedBucketIds.value = emptySet()
        if (timeScanUi.value !is TimeScanUiState.Idle) {
            BatchWorkRunner.cancelTimeScan()
            _timeScopeDirty.value = timeScanUi.value is TimeScanUiState.Ready
        }
    }

    fun cancelTimeScan() {
        BatchWorkRunner.cancelTimeScan()
    }

    fun toggleTimeIssue(photoId: Long) {
        _selectedTimeIssueIds.value = _selectedTimeIssueIds.value.let {
            if (photoId in it) it - photoId else it + photoId
        }
    }

    fun toggleTimeIssueAlbum(bucketId: Long) {
        val ready = timeScanUi.value as? TimeScanUiState.Ready ?: return
        val albumPhotoIds = ready.summary.issueItems
            .asSequence()
            .filter { it.photo.bucketId == bucketId }
            .map { it.photo.id }
            .toSet()
        if (albumPhotoIds.isEmpty()) return
        val current = _selectedTimeIssueIds.value
        val allSelected = albumPhotoIds.all { it in current }
        _selectedTimeIssueIds.value = if (allSelected) current - albumPhotoIds else current + albumPhotoIds
    }

    fun selectAllTimeIssues() {
        val ready = timeScanUi.value as? TimeScanUiState.Ready ?: return
        _selectedTimeIssueIds.value = ready.summary.issueItems.map { it.photo.id }.toSet()
    }

    fun clearTimeIssues() {
        _selectedTimeIssueIds.value = emptySet()
    }

    private fun currentTimeBucketIds(): Set<Long>? =
        if (_timeAllAlbums.value) null else _timeSelectedBucketIds.value

    fun scanTimeIssues() {
        val bucketIds = currentTimeBucketIds()
        if (bucketIds != null && bucketIds.isEmpty()) return
        _timeScopeDirty.value = false
        val processedOnly = _timeRestoreScope.value == TimeRestoreScope.PROCESSED_ONLY
        BatchWorkRunner.startTimeScan(appContext(), bucketIds, processedOnly)
    }

    fun runTimeRestore() {
        val ready = timeScanUi.value as? TimeScanUiState.Ready ?: return
        val selectedIds = _selectedTimeIssueIds.value
        val issues = ready.summary.issueItems.filter { it.photo.id in selectedIds }
        if (issues.isEmpty()) return
        val bucketIds = currentTimeBucketIds()
        val processedOnly = _timeRestoreScope.value == TimeRestoreScope.PROCESSED_ONLY
        viewModelScope.launch {
            if (Build.VERSION.SDK_INT >= 30) {
                val granted = requestOverwriteConsent(issues.map { it.photo.uri })
                if (!granted) return@launch
            }
            BatchWorkRunner.startTimeRestore(
                ctx = appContext(),
                issues = issues,
                bucketIds = bucketIds,
                processedOnly = processedOnly,
            ) {
                _currentAlbum.value?.let { album ->
                    _items.value = MediaRepository.loadAlbumItems(appContext(), album.bucketId)
                }
                _albums.value = MediaRepository.loadAlbums(appContext())
            }
        }
    }

    fun finishTimeRestoreDialog() {
        BatchWorkRunner.resetTimeRestoreDialog()
    }

    /* ---------- 筛选 ---------- */
    fun updateFilters(f: FilterState) {
        _filters.value = f
    }

    fun resetFilters() {
        _filters.value = FilterState()
    }

    /* ---------- 选择 ---------- */
    fun toggleSelect(id: Long) {
        _selectedIds.value = _selectedIds.value.let { if (id in it) it - id else it + id }
    }

    /** 相册内全选（作用于当前筛选结果） */
    fun selectAllVisible() {
        _selectedIds.value = filteredItems.value.map { it.id }.toSet()
    }

    fun clearSelection() {
        _selectedIds.value = emptySet()
    }

    /* ---------- 压缩页 ---------- */
    fun openCompress() {
        if (selection.value.count == 0) return
        _inCompress.value = true
        refreshEstimate()
    }

    fun closeCompress() {
        _inCompress.value = false
        BatchWorkRunner.setCompressUi(CompressUiState.Idle)
    }

    fun updateSettings(s: CompressSettings) {
        _settings.value = s
        refreshEstimate()
    }

    /** 重新采样预估体积（防抖 250ms，取消旧任务） */
    fun refreshEstimate() {
        estimateJob?.cancel()
        val targets = selectedItems()
        if (targets.isEmpty()) {
            _estimate.value = null
            _estimateLoading.value = false
            return
        }
        _estimateLoading.value = true
        estimateJob = viewModelScope.launch {
            delay(250)
            val e = CompressionEngine.probeEstimate(appContext(), targets.first().uri, _settings.value)
            ensureActive() // 参数又变了导致本任务被取消时，丢弃过期结果，避免覆盖新预估
            _estimate.value = if (e > 0) e else null
            _estimateLoading.value = false
        }
    }

    private fun selectedItems(): List<PhotoItem> {
        val ids = _selectedIds.value
        return _items.value.filter { it.id in ids }
    }

    /* ---------- 确认弹窗与执行 ---------- */
    fun requestConfirm() {
        val targets = selectedItems()
        if (targets.isEmpty()) return
        val original = targets.sumOf { it.size }
        val est = _estimate.value
        BatchWorkRunner.setCompressUi(
            CompressUiState.Confirm(
                count = targets.size,
                originalBytes = original,
                estTotal = if (est != null && est > 0) est * targets.size else (original * 0.6).toLong(),
            )
        )
    }

    fun dismissConfirm() {
        BatchWorkRunner.setCompressUi(CompressUiState.Idle)
    }

    fun runCompression() {
        val targets = selectedItems().sortedBy { it.id }
        val cfg = _settings.value
        val total = targets.size
        if (total == 0) {
            BatchWorkRunner.setCompressUi(CompressUiState.Idle)
            return
        }
        viewModelScope.launch {
            // 覆盖原图在 API 30+ 需要系统授权弹窗（在切后台前于前台提前拿齐授权）
            if (cfg.saveMode == SaveMode.OVERWRITE) {
                val granted = requestOverwriteConsent(targets.map { it.uri })
                if (!granted) {
                    BatchWorkRunner.setCompressUi(CompressUiState.Idle)
                    return@launch
                }
            }
            BatchWorkRunner.startCompression(appContext(), targets, cfg) {
                _currentAlbum.value?.let { album ->
                    _items.value = MediaRepository.loadAlbumItems(appContext(), album.bucketId)
                }
                _albums.value = MediaRepository.loadAlbums(appContext())
            }
        }
    }

    /** 删除“已压缩”视图中的原图（保留 _compressed 副本），用于定期去重 */
    @SuppressLint("NewApi")
    fun deleteCompressedOriginals() {
        val targets = filteredItems.value.filter { it.hasCompressedCopy }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val resolver = appContext().contentResolver
            if (Build.VERSION.SDK_INT >= 30) {
                // Android 11+ 删除他人照片需系统授权弹窗（二次确认的一部分）
                val sender = MediaStore.createDeleteRequest(resolver, targets.map { it.uri }).intentSender
                val deferred = CompletableDeferred<Boolean>()
                ConsentBridge.requests.tryEmit(ConsentBridge.WriteRequest(sender, deferred))
                val granted = deferred.await()
                if (!granted) return@launch
            }
            for (item in targets) {
                try {
                    resolver.delete(item.uri, null, null)
                } catch (_: Exception) {
                }
            }
            _selectedIds.value = emptySet()
            _currentAlbum.value?.let { album ->
                _items.value = MediaRepository.loadAlbumItems(appContext(), album.bucketId)
            }
            loadAlbums()
        }
    }

    /** 压缩完成确认：关闭进度弹窗并返回相册选择界面（刷新相册列表） */
    fun finishCompression() {
        estimateJob?.cancel()
        BatchWorkRunner.setCompressUi(CompressUiState.Idle)
        _inCompress.value = false
        _currentAlbum.value = null
        _selectedIds.value = emptySet()
        loadAlbums()
    }

    /** API 30+ 覆盖原图：通过 createWriteRequest 请求系统授权 */
    private suspend fun requestOverwriteConsent(uris: List<Uri>): Boolean {
        if (Build.VERSION.SDK_INT < 30) return MediaRepository.hasWritePermission(appContext())
        val sender = MediaStore.createWriteRequest(appContext().contentResolver, uris).intentSender
        val deferred = CompletableDeferred<Boolean>()
        ConsentBridge.requests.tryEmit(ConsentBridge.WriteRequest(sender, deferred))
        return deferred.await()
    }

}

/** Activity 与 ViewModel 之间的系统写授权桥（顶层单例，避免嵌套在 companion 中的解析问题） */
object ConsentBridge {
    data class WriteRequest(val sender: IntentSender, val done: CompletableDeferred<Boolean>)
    val requests = MutableSharedFlow<WriteRequest>(replay = 1, extraBufferCapacity = 8)
    @Volatile
    var pending: WriteRequest? = null
    fun onActivityResult(ok: Boolean) {
        pending?.let { it.done.complete(ok) }
        pending = null
    }
}
