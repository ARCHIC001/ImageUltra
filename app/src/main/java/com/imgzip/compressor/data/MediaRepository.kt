package com.imgzip.compressor.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 访问系统媒体库（MediaStore）的唯一入口：相册聚合、照片查询、权限判断 */
object MediaRepository {

    val COMPRESSED_COPY_REGEX = Regex("""^(.*)_compressed(?:_hdr)?\.[^.]+$""")

    fun requiredPermissions(): Array<String> = when {
        // Android 14+：同时申请完整与“仅部分照片”授权，以及后台进度通知权限
        Build.VERSION.SDK_INT >= 34 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        Build.VERSION.SDK_INT >= 33 -> arrayOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.POST_NOTIFICATIONS,
        )
        Build.VERSION.SDK_INT >= 30 -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        else -> arrayOf(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        )
    }

    fun hasReadPermission(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33) {
            val full = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_MEDIA_IMAGES)
            if (full == PackageManager.PERMISSION_GRANTED) return true
            // Android 14+ 用户可能只授权了“选中的照片”
            return Build.VERSION.SDK_INT >= 34 &&
                ContextCompat.checkSelfPermission(
                    ctx, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED
                ) == PackageManager.PERMISSION_GRANTED
        }
        return ContextCompat.checkSelfPermission(
            ctx, Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** API 30+ 通过 createWriteRequest 系统弹窗授权，无需静态权限 */
    fun hasWritePermission(ctx: Context): Boolean =
        Build.VERSION.SDK_INT >= 30 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            PackageManager.PERMISSION_GRANTED

    fun imageUri(id: Long): Uri =
        ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)

    /** 加载全部相册（按 BUCKET_ID 分组，封面取最新一张） */
    suspend fun loadAlbums(ctx: Context): List<Album> = withContext(Dispatchers.IO) {
        try {
            loadAlbumsUnsafe(ctx)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun loadAlbumsUnsafe(ctx: Context): List<Album> {
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.BUCKET_ID,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        // bucketId -> (最新照片id, 相册名)
        val buckets = LinkedHashMap<Long, Pair<Long, String>>()
        val counts = HashMap<Long, Int>()
        ctx.contentResolver.query(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            projection, null, null,
            MediaStore.Images.Media.DATE_ADDED + " DESC"
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val iBucket = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val bucket = c.getLong(iBucket)
                counts[bucket] = (counts[bucket] ?: 0) + 1
                if (!buckets.containsKey(bucket)) {
                    buckets[bucket] = c.getLong(iId) to (c.getString(iName) ?: "相册")
                }
            }
        }
        return buckets.map { (bucket, first) ->
            Album(bucket, first.second, imageUri(first.first), counts[bucket] ?: 0)
        }.sortedByDescending { it.count }
    }

    /** 加载指定相册的全部照片 */
    suspend fun loadAlbumItems(ctx: Context, bucketId: Long): List<PhotoItem> =
        withContext(Dispatchers.IO) {
            try {
                loadAlbumItemsUnsafe(ctx, bucketId)
            } catch (_: Exception) {
                emptyList()
            }
        }

    /**
     * 为“批量时间还原”加载待检测照片列表与同目录未压缩原图索引：
     * - [bucketIds] 为 null 时扫描全设备相册；否则仅扫描指定相册集合
     * - [processedOnly] 为 true 时仅返回 `*_compressed(_hdr)` 处理过的照片；否则返回全部非受保护图片
     */
    suspend fun loadTimeRestoreCandidates(
        ctx: Context,
        bucketIds: Set<Long>?,
        processedOnly: Boolean,
    ): Pair<List<PhotoItem>, Map<Pair<Long, String>, PhotoItem>> = withContext(Dispatchers.IO) {
        try {
            if (bucketIds != null && bucketIds.isEmpty()) {
                return@withContext emptyList<PhotoItem>() to emptyMap()
            }
            val all = if (bucketIds != null) {
                val placeholders = bucketIds.joinToString(",") { "?" }
                queryPhotosUnsafe(
                    ctx = ctx,
                    selection = "${MediaStore.Images.Media.BUCKET_ID} IN ($placeholders)",
                    selectionArgs = bucketIds.map { it.toString() }.toTypedArray(),
                    fixedBucketId = if (bucketIds.size == 1) bucketIds.first() else null,
                )
            } else {
                queryPhotosUnsafe(ctx = ctx, selection = null, selectionArgs = null, fixedBucketId = null)
            }
            val siblingOriginals = HashMap<Pair<Long, String>, PhotoItem>()
            for (p in all) {
                if (!p.isCompressedCopy) {
                    val base = p.name.substringBeforeLast('.')
                    siblingOriginals.putIfAbsent(p.bucketId to base, p)
                }
            }
            val candidates = if (processedOnly) all.filter { it.isCompressedCopy } else all
            candidates to siblingOriginals
        } catch (_: Exception) {
            emptyList<PhotoItem>() to emptyMap()
        }
    }

    private fun loadAlbumItemsUnsafe(ctx: Context, bucketId: Long): List<PhotoItem> =
        queryPhotosUnsafe(
            ctx = ctx,
            selection = "${MediaStore.Images.Media.BUCKET_ID} = ?",
            selectionArgs = arrayOf(bucketId.toString()),
            fixedBucketId = bucketId,
        )

    private fun queryPhotosUnsafe(
        ctx: Context,
        selection: String?,
        selectionArgs: Array<String>?,
        fixedBucketId: Long?,
    ): List<PhotoItem> {
            val isModern = Build.VERSION.SDK_INT >= 29
            val projection = buildList {
                add(MediaStore.Images.Media._ID)
                if (fixedBucketId == null) add(MediaStore.Images.Media.BUCKET_ID)
                add(MediaStore.Images.Media.DISPLAY_NAME)
                add(MediaStore.Images.Media.DATE_TAKEN)
                add(MediaStore.Images.Media.DATE_ADDED)
                add(MediaStore.Images.Media.DATE_MODIFIED)
                add(MediaStore.Images.Media.MIME_TYPE)
                if (isModern) {
                    // SIZE/WIDTH/HEIGHT/RELATIVE_PATH 是 API 29+ 的列，
                    // 旧系统查询它们会抛异常导致整相册加载失败
                    add(MediaStore.Images.Media.SIZE)
                    add(MediaStore.Images.Media.WIDTH)
                    add(MediaStore.Images.Media.HEIGHT)
                    add(MediaStore.Images.Media.RELATIVE_PATH)
                } else {
                    add(MediaStore.Images.Media.DATA)
                }
                add(MediaStore.Images.Media.ORIENTATION)
            }.toTypedArray()

            val list = mutableListOf<PhotoItem>()
            ctx.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                MediaStore.Images.Media.DATE_ADDED + " DESC"
            )?.use { c ->
                val iId = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                val iBucket = if (fixedBucketId == null) c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_ID) else -1
                val iName = c.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                val iDateTaken = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
                val iDateAdded = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                val iDateModified = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_MODIFIED)
                val iMime = c.getColumnIndexOrThrow(MediaStore.Images.Media.MIME_TYPE)
                val iSize = if (isModern) c.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE) else -1
                val iW = if (isModern) c.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH) else -1
                val iH = if (isModern) c.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT) else -1
                val iOrient = c.getColumnIndexOrThrow(MediaStore.Images.Media.ORIENTATION)
                val iPath = if (isModern)
                    c.getColumnIndexOrThrow(MediaStore.Images.Media.RELATIVE_PATH)
                else c.getColumnIndexOrThrow(MediaStore.Images.Media.DATA)

                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val bId = fixedBucketId ?: c.getLong(iBucket)
                    val uri = imageUri(id)
                    val dataPath = if (!isModern) c.getString(iPath) else null
                    var size = if (isModern) c.getLong(iSize) else 0L
                    var w = if (isModern) c.getInt(iW) else 0
                    var h = if (isModern) c.getInt(iH) else 0
                    if (size <= 0) {
                        // API<29 兜底：优先直接用文件路径读取（快），再退回 ContentResolver
                        size = dataPath?.let { File(it).length() } ?: fdLength(ctx, uri)
                    }
                    if (w <= 0 || h <= 0) {
                        val b = if (dataPath != null) decodeBoundsPath(dataPath)
                        else decodeBounds(ctx, uri)
                        if (b != null) { w = b.first; h = b.second }
                    }
                    val taken = c.getLong(iDateTaken)
                    val added = c.getLong(iDateAdded)
                    val modified = c.getLong(iDateModified)
                    val resolvedTaken = when {
                        taken > 0L -> taken
                        modified > 0L -> modified * 1000L
                        else -> added * 1000L
                    }
                    list += PhotoItem(
                        id = id,
                        bucketId = bId,
                        name = c.getString(iName) ?: "IMG_$id",
                        size = size,
                        width = w,
                        height = h,
                        dateTaken = resolvedTaken,
                        mimeType = c.getString(iMime) ?: "image/jpeg",
                        dateAdded = added,
                        dateModified = modified,
                        relativePath = if (Build.VERSION.SDK_INT >= 29) c.getString(iPath) else null,
                        dataPath = dataPath,
                        orientation = c.getInt(iOrient),
                    )
                }
            }
            // 识别压缩副本（*_compressed.ext / *_compressed_hdr.ext）并标记“已有压缩副本”的原图
            val copyBases = list.mapNotNull { p ->
                COMPRESSED_COPY_REGEX.find(p.name)?.groupValues?.get(1)?.let { p.bucketId to it }
            }.toSet()
            return list.map { item ->
                val isCopy = COMPRESSED_COPY_REGEX.matches(item.name)
                val baseKey = item.bucketId to item.name.substringBeforeLast('.')
                item.copy(
                    isCompressedCopy = isCopy,
                    hasCompressedCopy = !isCopy && baseKey in copyBases,
                )
            }
                // 关键：统一按拍摄时间（DATE_TAKEN，无 EXIF 时回退到导入时间）降序排列，
                // 否则按导入时间排序会让“后来同步进来的老照片”排在错误位置，导致拖动错乱
                .sortedByDescending { it.dateTaken }
        }

    /** 只读图片宽高（不完整解码） */
    fun decodeBounds(ctx: Context, uri: Uri): Pair<Int, Int>? = try {
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFileDescriptor(pfd.fileDescriptor, null, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
        }
    } catch (_: Exception) {
        null
    }

    /** 获取文件真实字节数（SIZE 列为空时的兜底） */
    fun fdLength(ctx: Context, uri: Uri): Long = try {
        ctx.contentResolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: 0L
    } catch (_: Exception) {
        0L
    }

    /** 通过文件路径直接读取宽高（仅 API<29 兜底，避免逐图打开 ContentResolver） */
    fun decodeBoundsPath(path: String): Pair<Int, Int>? = try {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, opts)
        if (opts.outWidth > 0 && opts.outHeight > 0) opts.outWidth to opts.outHeight else null
    } catch (_: Exception) {
        null
    }
}
