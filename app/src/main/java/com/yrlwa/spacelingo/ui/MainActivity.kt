package com.yrlwa.spacelingo.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yrlwa.spacelingo.data.HistoryStore
import com.yrlwa.spacelingo.data.SettingsRepository
import com.yrlwa.spacelingo.local.LocalModels
import com.yrlwa.spacelingo.model.EntryPhase
import com.yrlwa.spacelingo.service.TranslationService
import com.yrlwa.spacelingo.state.LiveState
import com.yrlwa.spacelingo.ui.theme.SpaceLingoTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        setContent {
            val settings by SettingsRepository.settings.collectAsStateWithLifecycle()
            SpaceLingoTheme(settings = settings) {
                SpaceLingoRoot()
            }
        }
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    @Composable
    private fun SpaceLingoRoot() {
        val settings by SettingsRepository.settings.collectAsStateWithLifecycle()
        val live by LiveState.state.collectAsStateWithLifecycle()
        val lifecycleOwner = LocalLifecycleOwner.current
        val scope = rememberCoroutineScope()

        var tab by rememberSaveable { mutableIntStateOf(0) }
        var hasOverlay by remember { mutableStateOf(Settings.canDrawOverlays(this@MainActivity)) }
        var hasMic by remember { mutableStateOf(hasPermission(Manifest.permission.RECORD_AUDIO)) }
        var hasNotifications by remember {
            mutableStateOf(
                Build.VERSION.SDK_INT < 33 ||
                    hasPermission(Manifest.permission.POST_NOTIFICATIONS),
            )
        }

        fun refreshPermissions() {
            hasOverlay = Settings.canDrawOverlays(this@MainActivity)
            hasMic = hasPermission(Manifest.permission.RECORD_AUDIO)
            hasNotifications = Build.VERSION.SDK_INT < 33 ||
                hasPermission(Manifest.permission.POST_NOTIFICATIONS)
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) refreshPermissions()
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val projectionLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.StartActivityForResult(),
        ) { result ->
            if (result.resultCode == RESULT_OK && result.data != null) {
                val serviceIntent = Intent(this@MainActivity, TranslationService::class.java).apply {
                    action = TranslationService.ACTION_START
                    putExtra(TranslationService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(TranslationService.EXTRA_RESULT_DATA, result.data)
                }
                try {
                    ContextCompat.startForegroundService(this@MainActivity, serviceIntent)
                    toast("已开始，等待本地引擎加载完成")
                } catch (t: Throwable) {
                    toast("启动同传失败：${t.message ?: t.javaClass.simpleName}")
                }
            } else {
                toast("已取消音频捕获授权")
            }
        }

        val micLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            hasMic = granted
            if (granted) toast("录音权限已获得，再点“开始同传”即可") else toast("需要录音权限才能捕获内部音频")
        }

        val notificationLauncher = rememberLauncherForActivityResult(
            ActivityResultContracts.RequestPermission(),
        ) { granted ->
            hasNotifications = granted
            if (!granted) toast("未开启通知权限，不影响同传但可能看不到常驻通知")
        }

        fun launchProjection() {
            val manager = getSystemService(MediaProjectionManager::class.java)
            try {
                projectionLauncher.launch(manager.createScreenCaptureIntent())
            } catch (t: Throwable) {
                toast("无法打开录屏/音频授权：${t.message ?: t.javaClass.simpleName}")
            }
        }

        val openOverlaySettings: () -> Unit = {
            val packageUri = Uri.parse("package:$packageName")
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri)
            val launched = runCatching { startActivity(intent) }.isSuccess ||
                runCatching { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION)) }.isSuccess
            if (launched) toast("请开启“显示在其他应用上层”，返回后再点开始")
        }

        val onPrimaryAction: () -> Unit = {
            if (live.running) {
                try {
                    startService(
                        Intent(this@MainActivity, TranslationService::class.java)
                            .setAction(TranslationService.ACTION_STOP),
                    )
                } catch (t: Throwable) {
                    toast("停止失败：${t.message ?: t.javaClass.simpleName}")
                }
            } else {
                when {
                    !LocalModels.isReady() -> {
                        tab = 1
                        toast("请先在设置里下载本地模型")
                    }
                    !hasOverlay -> openOverlaySettings()
                    !hasMic -> micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    else -> launchProjection()
                }
            }
        }

        val onExport: () -> Unit = {
            val entries = LiveState.state.value.allEntriesNewestFirst.filter {
                !it.streaming && it.phase != EntryPhase.FAILED && it.hasText
            }
            if (entries.isEmpty()) {
                toast("没有可以导出的字幕")
            } else {
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        HistoryStore.exportToDownloads(applicationContext, entries)
                    }
                    result.onSuccess { toast("已导出到 $it") }
                        .onFailure { toast("导出失败：${it.message ?: "未知错误"}") }
                }
            }
        }

        val onClearHistory: () -> Unit = {
            LiveState.clearHistory(applicationContext)
            toast("已清空本机字幕记录")
        }

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                IosTabBar(
                    selectedTab = tab,
                    onSelect = { tab = it },
                )
            },
        ) { innerPadding ->
            Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
                if (tab == 0) {
                    HomeScreen(
                        settings = settings,
                        live = live,
                        hasOverlay = hasOverlay,
                        hasMic = hasMic,
                        hasNotifications = hasNotifications,
                        onPrimaryAction = onPrimaryAction,
                        onGrantOverlay = openOverlaySettings,
                        onRequestMic = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                        onRequestNotification = {
                            if (Build.VERSION.SDK_INT >= 33) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onSelectLanguage = { id ->
                            SettingsRepository.update(
                                SettingsRepository.settings.value.copy(targetLanguageId = id),
                            )
                        },
                        onOpenSettings = { tab = 1 },
                        onExport = onExport,
                        onClearHistory = onClearHistory,
                    )
                } else {
                    SettingsScreen(settings = settings, live = live)
                }
            }
        }
    }
}
