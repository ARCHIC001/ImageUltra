package com.imgzip.compressor.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.imgzip.compressor.AppViewModel
import com.imgzip.compressor.data.Album
import com.imgzip.compressor.ui.components.KeepsakeCard
import com.imgzip.compressor.ui.components.KeepsakeControlCapsule
import com.imgzip.compressor.ui.components.KeepsakeControlCircle
import com.imgzip.compressor.ui.components.KeepsakeGround
import com.imgzip.compressor.ui.components.KeepsakeIrisButton
import com.imgzip.compressor.ui.components.KeepsakeSectionLabel
import com.imgzip.compressor.ui.components.KeepsakeSummaryWashCard
import com.imgzip.compressor.ui.components.WashSideStat
import com.imgzip.compressor.ui.theme.KeepsakeRadii
import com.imgzip.compressor.ui.theme.KeepsakeSpacing
import com.imgzip.compressor.ui.theme.KeepsakeTheme

/**
 * 第一屏：相册总览（Iris Keepsake Home / Overview 原型）
 * 珍珠灰柔粉底 → 粗体标题 + 白色胶囊顶栏控件 → 长春花紫摘要渐变卡 → 8dp 白边 13dp 圆角相册白卡网格
 */
@Composable
fun AlbumListScreen(
    vm: AppViewModel,
    granted: Boolean,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onRequestPermission: () -> Unit,
) {
    val albums by vm.albums.collectAsState()
    val loading by vm.albumsLoading.collectAsState()
    val c = KeepsakeTheme.colors
    val haptic = LocalHapticFeedback.current
    val totalPhotos = remember(albums) { albums.sumOf { it.count } }

    KeepsakeGround {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
            contentPadding = PaddingValues(
                start = KeepsakeSpacing.Side,
                end = KeepsakeSpacing.Side,
                top = 12.dp,
                bottom = 32.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(KeepsakeSpacing.CardGap),
            verticalArrangement = Arrangement.spacedBy(KeepsakeSpacing.CardGap),
        ) {
            /* —— 根屏标题行（上方灰色副行 + 31sp 粗体标题 + 右侧 38dp 白色双操作胶囊） —— */
            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = "ImageUltra · 完整保留 EXIF",
                            style = KeepsakeTheme.type.headerDate,
                            color = c.grey,
                            maxLines = 1,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "相册",
                            style = KeepsakeTheme.type.screenTitle,
                            color = c.ink,
                            maxLines = 1,
                        )
                    }
                    KeepsakeControlCircle(
                        icon = Icons.Rounded.History,
                        contentDescription = "批量时间还原",
                        onClick = { vm.openTimeRestore(album = null) },
                    )
                    Spacer(Modifier.width(6.dp))
                    KeepsakeControlCapsule {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    vm.loadAlbums()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "刷新相册",
                                tint = c.ink,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Box(
                            Modifier
                                .width(1.dp)
                                .height(16.dp)
                                .background(c.hairline)
                        )
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onToggleTheme()
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (darkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                contentDescription = if (darkTheme) "切换浅色模式" else "切换深色模式",
                                tint = c.ink,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }

            /* —— Tier 2 摘要渐变卡（长春花紫 → 柔藕粉，58sp 白色主数字） —— */
            item(span = { GridItemSpan(maxLineSpan) }, key = "wash") {
                KeepsakeSummaryWashCard(
                    label = "本地照片库",
                    heroFigure = totalPhotos.toString(),
                    unitPrimary = "张照片",
                    unitSecondary = if (albums.isEmpty()) "等待扫描" else "可无损感压缩",
                    sideStats = listOf(
                        WashSideStat(
                            icon = Icons.Rounded.PhotoLibrary,
                            figure = albums.size.toString(),
                            label = "个本地相册",
                        ),
                    ),
                    isLoading = loading,
                )
            }

            /* —— 独立工具入口：批量时间检测与还原 —— */
            if (granted) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "timeRestoreEntry") {
                    KeepsakeCard(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                        onClick = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.openTimeRestore(album = null)
                        },
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(KeepsakeRadii.Full)
                                    .background(c.chip),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = c.hueTeal,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "批量时间还原",
                                    style = KeepsakeTheme.type.cardTitle,
                                    color = c.ink,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "检测已处理图片并还原至 EXIF 最原始时间，修正相册排序",
                                    style = KeepsakeTheme.type.note,
                                    color = c.grey,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = c.faint,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            /* —— 未授权提示卡片（内含本屏唯一鸢尾紫按钮） —— */
            if (!granted) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "perm") {
                    KeepsakeCard {
                        Text(
                            text = "需要访问您的照片",
                            style = KeepsakeTheme.type.cardTitle,
                            color = c.ink,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "授权后即可按相册浏览、按条件筛选并在原相册无损感压缩照片。",
                            style = KeepsakeTheme.type.body,
                            color = c.body,
                        )
                        Spacer(Modifier.height(14.dp))
                        KeepsakeIrisButton(
                            label = "去授权访问照片",
                            onClick = onRequestPermission,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            /* —— 加载中 / 空态 / 相册卡片网格 —— */
            if (loading && albums.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "loading") {
                    KeepsakeCard {
                        Text(
                            text = "正在扫描设备相册…",
                            style = KeepsakeTheme.type.cardTitle,
                            color = c.ink,
                        )
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            color = c.paleIris,
                            trackColor = c.chip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(KeepsakeRadii.Full),
                        )
                    }
                }
            } else if (albums.isEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                    KeepsakeCard {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = if (granted) "没有找到任何照片" else "尚未获得照片访问权限",
                                style = KeepsakeTheme.type.cardTitle,
                                color = c.ink,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (granted) "请确认设备中存在图片，或点击右上角刷新重试"
                                else "点击上方按钮授予照片访问权限即可显示相册",
                                style = KeepsakeTheme.type.note,
                                color = c.grey,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            } else {
                item(span = { GridItemSpan(maxLineSpan) }, key = "sec_albums") {
                    KeepsakeSectionLabel(
                        title = "全部相册",
                        modifier = Modifier.padding(top = 6.dp),
                        trailing = {
                            Text(
                                text = "轻点进入压缩",
                                style = KeepsakeTheme.type.note,
                                color = c.grey,
                            )
                        },
                    )
                }

                items(albums, key = { it.bucketId }) { album ->
                    AlbumKeepsakeCard(
                        album = album,
                        onClick = { vm.openAlbum(album) },
                    )
                }

                /* —— DESIGN.md §4 底部静默状态行 —— */
                item(span = { GridItemSpan(maxLineSpan) }, key = "status_line") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, start = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = c.paleIris,
                            modifier = Modifier.size(12.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "所有压缩均在本地离线完成，保留原始拍摄时间与 EXIF 信息",
                            style = KeepsakeTheme.type.note,
                            color = c.grey,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * DESIGN.md §4 图片白卡规范：
 * 20dp 纯白卡 + 8dp 白色相框留白 + 13dp 圆角封面图（绝不在照片上烘焙遮挡标题）+ 下方 16.5sp 半粗体相册名与灰色张数。
 */
@Composable
private fun AlbumKeepsakeCard(
    album: Album,
    onClick: () -> Unit,
) {
    val c = KeepsakeTheme.colors
    val context = LocalContext.current
    val coverRequest = remember(album.coverUri) {
        ImageRequest.Builder(context)
            .data(album.coverUri)
            .size(480)
            .crossfade(false)
            .build()
    }
    val placeholder = remember(c.photoPlaceholder) { ColorPainter(c.photoPlaceholder) }

    KeepsakeCard(
        cornerRadius = 20.dp,
        contentPadding = PaddingValues(start = 8.dp, top = 8.dp, end = 8.dp, bottom = 12.dp),
        onClick = onClick,
    ) {
        AsyncImage(
            model = coverRequest,
            contentDescription = album.name,
            contentScale = ContentScale.Crop,
            placeholder = placeholder,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3.1f)
                .clip(KeepsakeRadii.Picture)
                .background(c.photoPlaceholder),
        )
        Spacer(Modifier.height(10.dp))
        Column(Modifier.padding(horizontal = 6.dp)) {
            Text(
                text = album.name,
                style = KeepsakeTheme.type.cardTitle,
                color = c.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = "${album.count} 张",
                style = KeepsakeTheme.type.note,
                color = c.grey,
                maxLines = 1,
            )
        }
    }
}
