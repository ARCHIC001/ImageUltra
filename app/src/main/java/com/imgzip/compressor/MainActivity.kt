package com.imgzip.compressor

import android.app.Activity
import android.content.pm.ActivityInfo
import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.imgzip.compressor.ui.AppRoot
import com.imgzip.compressor.ui.theme.IMGZIPTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    private val writeConsentLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        ConsentBridge.onActivityResult(result.resultCode == Activity.RESULT_OK)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 启用系统 HDR 合成通道，确保 App 内与相册均可正确激发 Ultra HDR 高光
        window.colorMode = ActivityInfo.COLOR_MODE_HDR
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        // 收集覆盖原图的系统授权请求（createWriteRequest）
        lifecycleScope.launch {
            ConsentBridge.requests.collect { req ->
                ConsentBridge.pending = req
                writeConsentLauncher.launch(IntentSenderRequest.Builder(req.sender).build())
            }
        }
        setContent {
            // Iris Keepsake 默认浅色珍珠底（#F2F0F5），顶栏可随时切换派生暗色模式（#0E0D12）
            var darkTheme by rememberSaveable { mutableStateOf(false) }

            SideEffect {
                val barStyle = if (darkTheme) {
                    SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                } else {
                    SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                }
                enableEdgeToEdge(
                    statusBarStyle = barStyle,
                    navigationBarStyle = barStyle,
                )
            }

            IMGZIPTheme(darkTheme = darkTheme) {
                AppRoot(
                    vm = vm,
                    darkTheme = darkTheme,
                    onToggleTheme = { darkTheme = !darkTheme },
                )
            }
        }
    }
}
