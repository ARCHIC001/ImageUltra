package com.imgzip.compressor.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.imgzip.compressor.AppViewModel
import com.imgzip.compressor.data.MediaRepository
import com.imgzip.compressor.ui.components.KeepsakeGround
import com.imgzip.compressor.ui.screens.AlbumListScreen
import com.imgzip.compressor.ui.screens.AlbumScreen
import com.imgzip.compressor.ui.screens.CompressScreen
import com.imgzip.compressor.ui.screens.TimeRestoreScreen

/** 根路由：相册总览 → 相册选择 → 压缩设置（Iris Keepsake 柔滑方向转场） */
@Composable
fun AppRoot(
    vm: AppViewModel,
    darkTheme: Boolean,
    onToggleTheme: () -> Unit,
) {
    val album by vm.currentAlbum.collectAsState()
    val inCompress by vm.inCompress.collectAsState()
    val inTimeRestore by vm.inTimeRestore.collectAsState()

    var granted by remember { mutableStateOf(MediaRepository.hasReadPermission(vm.appContext())) }

    // 系统返回键 / 侧滑返回：时间还原 → 压缩设置 → 相册详情 → 相册总览 → 退出
    BackHandler(enabled = album != null || inTimeRestore) {
        when {
            inTimeRestore -> vm.closeTimeRestore()
            inCompress -> vm.closeCompress()
            else -> vm.closeAlbum()
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        val ok = MediaRepository.hasReadPermission(vm.appContext())
        granted = ok
        if (ok) vm.onPermissionGranted()
    }

    LaunchedEffect(Unit) {
        if (granted) {
            vm.onPermissionGranted()
        } else {
            permissionLauncher.launch(MediaRepository.requiredPermissions())
        }
    }

    val page = when {
        inTimeRestore -> 3
        inCompress && album != null -> 2
        album != null -> 1
        else -> 0
    }

    KeepsakeGround {
        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState > initialState
                val enter = slideInHorizontally(
                    animationSpec = tween(290, easing = FastOutSlowInEasing),
                    initialOffsetX = { if (forward) (it * 0.14f).toInt() else -(it * 0.10f).toInt() },
                ) + fadeIn(tween(240))
                val exit = slideOutHorizontally(
                    animationSpec = tween(240, easing = FastOutSlowInEasing),
                    targetOffsetX = { if (forward) -(it * 0.08f).toInt() else (it * 0.12f).toInt() },
                ) + fadeOut(tween(180))
                enter togetherWith exit
            },
            label = "keepsakeRoute",
        ) { p ->
            when (p) {
                3 -> TimeRestoreScreen(vm)
                2 -> CompressScreen(vm)
                1 -> AlbumScreen(vm, granted) {
                    permissionLauncher.launch(MediaRepository.requiredPermissions())
                }
                else -> AlbumListScreen(
                    vm = vm,
                    granted = granted,
                    darkTheme = darkTheme,
                    onToggleTheme = onToggleTheme,
                    onRequestPermission = {
                        permissionLauncher.launch(MediaRepository.requiredPermissions())
                    },
                )
            }
        }
    }
}
