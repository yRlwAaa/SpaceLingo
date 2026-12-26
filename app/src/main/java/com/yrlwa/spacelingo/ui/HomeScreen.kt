package com.yrlwa.spacelingo.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yrlwa.spacelingo.local.LocalModels
import com.yrlwa.spacelingo.model.AppSettings
import com.yrlwa.spacelingo.model.Language
import com.yrlwa.spacelingo.model.Languages
import com.yrlwa.spacelingo.model.LiveUiState
import com.yrlwa.spacelingo.ui.theme.IosLabel
import com.yrlwa.spacelingo.ui.theme.IosSecondaryGroupedBackground
import com.yrlwa.spacelingo.ui.theme.IosSecondaryLabel
import com.yrlwa.spacelingo.ui.theme.IosSeparator
import com.yrlwa.spacelingo.ui.theme.IosSystemGray
import com.yrlwa.spacelingo.ui.theme.IosSystemGray3
import com.yrlwa.spacelingo.ui.theme.IosSystemGray5
import com.yrlwa.spacelingo.ui.theme.IosSystemGreen
import com.yrlwa.spacelingo.ui.theme.IosSystemOrange
import com.yrlwa.spacelingo.ui.theme.IosSystemRed
import com.yrlwa.spacelingo.ui.theme.IosTertiaryLabel

@Composable
fun HomeScreen(
    settings: AppSettings,
    live: LiveUiState,
    hasOverlay: Boolean,
    hasMic: Boolean,
    hasNotifications: Boolean,
    onPrimaryAction: () -> Unit,
    onGrantOverlay: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotification: () -> Unit,
    onSelectLanguage: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onExport: () -> Unit,
    onClearHistory: () -> Unit,
) {
    val models by LocalModels.state.collectAsStateWithLifecycle()
    val allEntries = live.allEntriesNewestFirst.filter { it.hasText || it.streaming }
    val displayEntries = allEntries.take(30)
    val requiredReady = models.ready && hasOverlay && hasMic
    val notificationMissing = Build.VERSION.SDK_INT >= 33 && !hasNotifications
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
                IosLargeTitle(text = "空间译")
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "X Spaces 实时字幕",
                    color = IosSecondaryLabel,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
        item {
            Spacer(Modifier.height(20.dp))
            LiveStatusCard(
                settings = settings,
                live = live,
                modelsReady = models.ready,
                onSelectLanguage = { showLanguageDialog = true },
                modifier = Modifier.padding(horizontal = 16.dp),
            )
        }
        item {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                IosPrimaryButton(
                    text = when {
                        live.running && live.connecting -> "停止加载"
                        live.running -> "停止同传"
                        else -> "开始同传"
                    },
                    tone = if (live.running) IosButtonTone.GrayDestructive else IosButtonTone.Blue,
                    onClick = onPrimaryAction,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        live.running && live.connecting -> "正在加载本地模型，请等到状态变为“正在聆听”后再切到 X Spaces。"
                        live.running -> "字幕会显示在 X 上方，可拖动标题栏移动。"
                        else -> "开始并授权后会先加载本地模型，就绪后再切到 X Spaces。"
                    },
                    color = IosSecondaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (!requiredReady || notificationMissing) {
            item {
                Column(Modifier.fillMaxWidth()) {
                    IosSectionHeader(text = if (requiredReady) "可选设置" else "开始前")
                    IosGroupedCard(Modifier.padding(horizontal = 16.dp)) {
                        SetupRows(
                            modelsReady = models.ready,
                            modelsDownloading = models.downloading,
                            hasOverlay = hasOverlay,
                            hasMic = hasMic,
                            hasNotifications = hasNotifications,
                            notificationMissing = notificationMissing,
                            onOpenSettings = onOpenSettings,
                            onGrantOverlay = onGrantOverlay,
                            onRequestMic = onRequestMic,
                            onRequestNotification = onRequestNotification,
                        )
                    }
                }
            }
        }

        item {
            Column(Modifier.fillMaxWidth()) {
                IosSectionHeader(
                    text = "字幕记录",
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IosTextButton(
                                text = "导出",
                                enabled = allEntries.any { it.hasText && !it.streaming },
                                onClick = onExport,
                            )
                            IosTextButton(
                                text = "清空",
                                enabled = !live.running && allEntries.isNotEmpty(),
                                color = IosSystemRed,
                                onClick = { showClearDialog = true },
                            )
                        }
                    },
                )
                IosGroupedCard(Modifier.padding(horizontal = 16.dp)) {
                    if (displayEntries.isEmpty()) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "暂无字幕",
                                color = IosSystemGray,
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "开始同传后，原文和译文会显示在这里。",
                                color = IosSecondaryLabel,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                            )
                        }
                    } else {
                        displayEntries.forEachIndexed { index, entry ->
                            TranscriptRow(entry = entry)
                            if (index < displayEntries.lastIndex) IosDivider()
                        }
                    }
                }
                if (allEntries.size > displayEntries.size) {
                    Text(
                        text = "仅显示最近 ${displayEntries.size} 条，导出会包含全部记录。",
                        color = IosTertiaryLabel,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                    )
                }
            }
        }

        item {
            Text(
                text = "音频在本机处理，不上传服务器",
                color = IosTertiaryLabel,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 20.dp, start = 16.dp, end = 16.dp),
            )
        }
    }

    if (showLanguageDialog) {
        LanguageActionSheet(
            selectedId = settings.targetLanguageId,
            onDismiss = { showLanguageDialog = false },
            onSelect = { id ->
                showLanguageDialog = false
                onSelectLanguage(id)
            },
        )
    }

    if (showClearDialog) {
        ClearHistoryAlert(
            onDismiss = { showClearDialog = false },
            onConfirm = {
                showClearDialog = false
                onClearHistory()
            },
        )
    }
}

@Composable
private fun LiveStatusCard(
    settings: AppSettings,
    live: LiveUiState,
    modelsReady: Boolean,
    onSelectLanguage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val running = live.running
    val stateLabel = when {
        live.connecting -> "正在加载"
        running -> "正在同传"
        else -> "准备开听"
    }
    val dotColor = when {
        live.error != null -> IosSystemRed
        live.connecting -> IosSystemOrange
        running -> IosSystemGreen
        modelsReady -> IosSystemGray3
        else -> IosSystemGray3
    }
    val detail = when {
        running || live.connecting -> live.status
        modelsReady -> "本地多语种引擎已就绪"
        else -> "先下载本地模型（约 2.2GB）"
    }

    IosGroupedCard(modifier = modifier) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusDot(color = dotColor, size = 8)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = stateLabel,
                    color = IosLabel,
                    style = MaterialTheme.typography.titleLarge,
                )
                Spacer(Modifier.weight(1f))
                if (running) {
                    live.lastLatencyMs?.let { latency ->
                        Text(
                            text = formatLatency(latency),
                            color = IosSystemGray,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                text = detail,
                color = IosSecondaryLabel,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (live.error != null) {
                Spacer(Modifier.height(5.dp))
                Text(
                    text = live.error,
                    color = IosSystemRed,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (running) {
                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("音频", color = IosSystemGray, style = MaterialTheme.typography.bodySmall)
                    AudioLevelTrack(level = live.level, modifier = Modifier.weight(1f))
                }
            }
        }
        IosDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp)
                .clickable(enabled = !running, onClick = onSelectLanguage)
                .alpha(if (running) 0.5f else 1f)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("翻译至", color = IosLabel, style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.weight(1f))
            Text(
                text = settings.targetLanguage.nativeName,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.width(4.dp))
            IosChevron()
        }
    }
}

@Composable
private fun SetupRows(
    modelsReady: Boolean,
    modelsDownloading: Boolean,
    hasOverlay: Boolean,
    hasMic: Boolean,
    hasNotifications: Boolean,
    notificationMissing: Boolean,
    onOpenSettings: () -> Unit,
    onGrantOverlay: () -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotification: () -> Unit,
) {
    data class SetupRowData(
        val title: String,
        val detail: String?,
        val ready: Boolean,
        val readyText: String,
        val action: String?,
        val onClick: () -> Unit,
    )

    val rows = buildList {
        add(
            SetupRowData(
                title = "本地模型",
                detail = if (modelsDownloading) "正在下载 Qwen3-ASR + HY-MT" else "Qwen3-ASR + HY-MT · 约 2.2GB",
                ready = modelsReady,
                readyText = "已就绪",
                action = if (modelsDownloading) "下载中" else "下载",
                onClick = onOpenSettings,
            ),
        )
        add(
            SetupRowData(
                title = "悬浮窗权限",
                detail = "让字幕显示在 X 上方",
                ready = hasOverlay,
                readyText = "已开启",
                action = "去开启",
                onClick = onGrantOverlay,
            ),
        )
        add(
            SetupRowData(
                title = "录音权限",
                detail = "系统内录所需，不采集麦克风",
                ready = hasMic,
                readyText = "已开启",
                action = "去开启",
                onClick = onRequestMic,
            ),
        )
        if (notificationMissing) {
            add(
                SetupRowData(
                    title = "通知权限",
                    detail = "显示正在同传的常驻通知（可选）",
                    ready = hasNotifications,
                    readyText = "已开启",
                    action = "去开启",
                    onClick = onRequestNotification,
                ),
            )
        }
    }

    rows.forEachIndexed { index, row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 50.dp)
                .clickable(onClick = row.onClick)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(row.title, color = IosLabel, style = MaterialTheme.typography.bodyLarge)
                if (row.detail != null) {
                    Spacer(Modifier.height(2.dp))
                    Text(row.detail, color = IosSecondaryLabel, style = MaterialTheme.typography.bodySmall)
                }
            }
            if (row.ready) {
                Text(
                    text = row.readyText,
                    color = IosSystemGreen,
                    style = MaterialTheme.typography.bodyLarge,
                )
            } else if (row.action != null) {
                Text(
                    text = row.action,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
        }
        if (index < rows.lastIndex) IosDivider()
    }
}

@Composable
private fun LanguageActionSheet(
    selectedId: String,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 10.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Column(modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp)) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(IosSecondaryGroupedBackground),
                ) {
                    Text(
                        text = "翻译至",
                        color = IosSecondaryLabel,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    )
                    IosDivider(startInset = 0)
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(items = Languages.all, key = { it.id }) { language ->
                            LanguageRow(
                                language = language,
                                selected = language.id == selectedId,
                                onClick = { onSelect(language.id) },
                            )
                            if (language != Languages.all.last()) IosDivider()
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(IosSecondaryGroupedBackground)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "取消",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.titleLarge,
                    )
                }
            }
        }
    }
}

@Composable
private fun LanguageRow(language: Language, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = language.nativeName,
                color = IosLabel,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                text = language.englishName,
                color = IosSecondaryLabel,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun ClearHistoryAlert(
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Column(
                modifier = Modifier
                    .width(270.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(IosSecondaryGroupedBackground),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "清空字幕记录？",
                        color = IosLabel,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "会删除本机保存的全部历史字幕，当前会话不受影响。",
                        color = IosSecondaryLabel,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = TextAlign.Center,
                    )
                }
                IosDivider(startInset = 0)
                Row(modifier = Modifier.fillMaxWidth().height(44.dp)) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxSize().clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("取消", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyLarge)
                    }
                    Box(Modifier.width(0.5.dp).fillMaxSize().background(IosSeparator))
                    Box(
                        modifier = Modifier.weight(1f).fillMaxSize().clickable(onClick = onConfirm),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("清空", color = IosSystemRed, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}
