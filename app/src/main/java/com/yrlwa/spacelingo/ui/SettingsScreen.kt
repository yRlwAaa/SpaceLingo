package com.yrlwa.spacelingo.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yrlwa.spacelingo.data.SettingsRepository
import com.yrlwa.spacelingo.local.LocalModels
import com.yrlwa.spacelingo.model.APP_AUTHOR
import com.yrlwa.spacelingo.model.AppBackground
import com.yrlwa.spacelingo.model.AppFont
import com.yrlwa.spacelingo.model.AppSettings
import com.yrlwa.spacelingo.model.LiveUiState
import com.yrlwa.spacelingo.ui.theme.IosLabel
import com.yrlwa.spacelingo.ui.theme.IosSecondaryGroupedBackground
import com.yrlwa.spacelingo.ui.theme.IosSecondaryLabel
import com.yrlwa.spacelingo.ui.theme.IosSeparator
import com.yrlwa.spacelingo.ui.theme.IosSystemGray
import com.yrlwa.spacelingo.ui.theme.IosSystemGray5
import com.yrlwa.spacelingo.ui.theme.IosSystemGreen
import com.yrlwa.spacelingo.ui.theme.IosSystemRed
import com.yrlwa.spacelingo.ui.theme.IosTertiaryLabel
import kotlin.math.abs

@Composable
fun SettingsScreen(settings: AppSettings, live: LiveUiState) {
    val context = LocalContext.current
    val modelState by LocalModels.state.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        item {
            IosLargeTitle(
                text = "设置",
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
            )
        }

        item {
            Column(Modifier.fillMaxWidth()) {
                IosSectionHeader(text = "本地模型")
                IosGroupedCard(Modifier.padding(horizontal = 16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "本地多语种引擎",
                                color = IosLabel,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Qwen3-ASR-0.6B · HY-MT1.5-1.8B",
                                color = IosSecondaryLabel,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(
                            text = when {
                                modelState.ready -> "已就绪"
                                modelState.downloading -> "下载中"
                                else -> "未下载"
                            },
                            color = when {
                                modelState.ready -> IosSystemGreen
                                modelState.downloading -> MaterialTheme.colorScheme.primary
                                else -> IosSystemGray
                            },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }

                    if (modelState.downloading) {
                        IosDivider()
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            val total = modelState.totalBytes.coerceAtLeast(1L)
                            val fraction = (modelState.downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            Text(
                                text = "正在下载 ${(fraction * 100).toInt()}% · ${formatBytes(modelState.downloadedBytes)} / ${formatBytes(total)}",
                                color = IosSecondaryLabel,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(8.dp))
                            IosProgressBar(fraction)
                            modelState.currentFile?.let { file ->
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "当前：$file",
                                    color = IosTertiaryLabel,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            modelState.error?.let { error ->
                                Spacer(Modifier.height(6.dp))
                                Text(error, color = IosSystemRed, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    } else if (!modelState.ready) {
                        IosDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable {
                                    LocalModels.downloadAll()
                                    toast(context, "开始下载，请保持本页面打开")
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = if (modelState.error != null) "继续下载本地模型（约 2.2GB）" else "下载本地模型（约 2.2GB）",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                        modelState.error?.let { error ->
                            IosDivider()
                            Text(
                                text = error,
                                color = IosSystemRed,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            )
                        }
                    } else {
                        IosDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .clickable {
                                    LocalModels.refresh()
                                    toast(context, "已重新检查模型文件")
                                }
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "重新检查本地模型",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodyLarge,
                            )
                        }
                    }
                }
                Text(
                    text = when {
                        modelState.downloading -> "下载中请保持 App 打开；中断后再次点击可续传。"
                        modelState.ready -> "识别 30 种语言 + 22 种中文方言；翻译 33 种语言。全部在本机处理。"
                        else -> "首次下载约 2.2GB，需要联网；下载完成后可完全离线使用。"
                    },
                    color = IosSecondaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                )
            }
        }

        item {
            Column(Modifier.fillMaxWidth()) {
                IosSectionHeader(text = "字幕外观")
                IosGroupedCard(Modifier.padding(horizontal = 16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("显示原文", color = IosLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IosSwitch(
                            checked = settings.showOriginal,
                            onCheckedChange = { checked ->
                                SettingsRepository.update(settings.copy(showOriginal = checked))
                            },
                        )
                    }
                    IosDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("字体", color = IosLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IosSegmentedControl(
                            options = AppFont.entries.map { it.label },
                            selectedIndex = settings.fontOption.ordinal,
                            onSelect = { index ->
                                SettingsRepository.update(
                                    settings.copy(fontOption = AppFont.entries[index]),
                                )
                            },
                            modifier = Modifier.width(208.dp),
                        )
                    }
                    IosDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("字号", color = IosLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        IosSegmentedControl(
                            options = listOf("小", "标准", "大"),
                            selectedIndex = fontScaleIndex(settings.overlayFontScale),
                            onSelect = { index ->
                                SettingsRepository.update(settings.copy(overlayFontScale = FONT_SCALES[index]))
                            },
                            modifier = Modifier.width(168.dp),
                        )
                    }
                    IosDivider()
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("背景不透明度", color = IosLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Text(
                                text = "${(settings.overlayOpacity * 100).toInt()}%",
                                color = IosSecondaryLabel,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        Slider(
                            value = settings.overlayOpacity,
                            onValueChange = { value ->
                                SettingsRepository.update(settings.copy(overlayOpacity = value))
                            },
                            valueRange = 0.35f..0.98f,
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = IosSystemGray5,
                                activeTickColor = Color.Transparent,
                                inactiveTickColor = Color.Transparent,
                            ),
                        )
                    }
                }
                Text(
                    text = "可选系统、衬线、等宽、萝莉体；字体、字号与不透明度会同时应用到界面和悬浮字幕。",
                    color = IosSecondaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                )
            }
        }

        item {
            Column(Modifier.fillMaxWidth()) {
                IosSectionHeader(text = "主题颜色")
                IosGroupedCard(Modifier.padding(horizontal = 16.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text("页面背景", color = IosLabel, style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "只改变 App 页面背景，不影响文字颜色与悬浮字幕",
                            color = IosSecondaryLabel,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            AppBackground.entries.forEach { option ->
                                BackgroundSwatch(
                                    option = option,
                                    selected = settings.background == option,
                                    onClick = {
                                        SettingsRepository.update(settings.copy(background = option))
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
                Text(
                    text = "背景会立即应用；悬浮字幕保持深色，保证在 X 上可读。",
                    color = IosSecondaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp),
                )
            }
        }

        item {
            Column(Modifier.fillMaxWidth()) {
                IosSectionHeader(text = "关于")
                IosGroupedCard(Modifier.padding(horizontal = 16.dp)) {
                    InfoRow(label = "作者", value = APP_AUTHOR)
                    IosDivider()
                    InfoRow(label = "版本", value = "1.5.0-local")
                    IosDivider()
                    InfoRow(label = "运行方式", value = "本地离线")
                    IosDivider()
                    InfoRow(label = "声音来源", value = "系统内部音频")
                    IosDivider()
                    InfoRow(label = "目标语言", value = settings.targetLanguage.nativeName)
                }
                Text(
                    text = "模型来自 Qwen3-ASR（Apache-2.0）、腾讯混元 HY-MT1.5（Tencent Hunyuan License）；本地推理运行时为 llama.cpp（MIT）。",
                    color = IosSecondaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp),
                )
                Text(
                    text = "只保存文字历史，不保存音频、不采集画面；不需要 API Key。",
                    color = IosSecondaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp),
                )
            }
        }

        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "空间译 1.5.0-local",
                    color = IosSecondaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Designed & developed by $APP_AUTHOR",
                    color = IosTertiaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "© 2026 $APP_AUTHOR",
                    color = IosTertiaryLabel,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun BackgroundSwatch(
    option: AppBackground,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = "页面背景 ${option.label}", onClick = onClick)
            .padding(vertical = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(Color(option.argb))
                .border(1.dp, IosSeparator, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = "已选择${option.label}",
                    tint = IosLabel,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = option.label,
            color = if (selected) IosLabel else IosSecondaryLabel,
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun IosProgressBar(fraction: Float) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(IosSystemGray5),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction.coerceIn(0f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = IosLabel, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Text(value, color = IosSecondaryLabel, style = MaterialTheme.typography.bodyLarge)
    }
}

private val FONT_SCALES = floatArrayOf(0.88f, 1.0f, 1.15f)

private fun fontScaleIndex(current: Float): Int =
    FONT_SCALES.indices.minByOrNull { abs(current - FONT_SCALES[it]) } ?: 1

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
    bytes >= 1024L * 1024L -> "%.0f MB".format(bytes / 1024.0 / 1024.0)
    else -> "$bytes B"
}

private fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}
