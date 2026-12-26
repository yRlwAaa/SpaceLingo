package com.yrlwa.spacelingo.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yrlwa.spacelingo.model.EntryPhase
import com.yrlwa.spacelingo.model.SubtitleEntry
import com.yrlwa.spacelingo.ui.theme.IosSystemGray
import com.yrlwa.spacelingo.ui.theme.IosSystemGray3
import com.yrlwa.spacelingo.ui.theme.IosSystemGray5
import com.yrlwa.spacelingo.ui.theme.IosSystemGreen
import com.yrlwa.spacelingo.ui.theme.IosSystemRed
import com.yrlwa.spacelingo.ui.theme.IosGroupedBackground
import com.yrlwa.spacelingo.ui.theme.IosLabel
import com.yrlwa.spacelingo.ui.theme.IosSecondaryGroupedBackground
import com.yrlwa.spacelingo.ui.theme.IosSecondaryLabel
import com.yrlwa.spacelingo.ui.theme.IosSeparator
import com.yrlwa.spacelingo.ui.theme.IosTertiaryLabel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun IosLargeTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = IosLabel,
        style = MaterialTheme.typography.displayLarge,
        modifier = modifier,
    )
}

@Composable
fun IosSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            color = IosSystemGray,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
        if (trailing != null) trailing()
    }
}

@Composable
fun IosGroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(IosSecondaryGroupedBackground),
        content = content,
    )
}

@Composable
fun IosRow(
    modifier: Modifier = Modifier,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

@Composable
fun IosDivider(startInset: Int = 16) {
    HorizontalDivider(
        color = IosSeparator,
        thickness = 0.5.dp,
        modifier = Modifier.padding(start = startInset.dp),
    )
}

enum class IosButtonTone { Blue, GrayDestructive }

@Composable
fun IosPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tone: IosButtonTone = IosButtonTone.Blue,
) {
    val container = if (tone == IosButtonTone.Blue) MaterialTheme.colorScheme.primary else IosSystemGray5
    val content = if (tone == IosButtonTone.Blue) Color.White else IosSystemRed
    Button(
        onClick = onClick,
        modifier = modifier.fillMaxWidth().height(50.dp),
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = content,
            disabledContainerColor = IosSystemGray5,
            disabledContentColor = IosTertiaryLabel,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun IosTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    color: Color? = null,
) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp),
        colors = ButtonDefaults.textButtonColors(
            contentColor = color ?: MaterialTheme.colorScheme.primary,
            disabledContentColor = IosTertiaryLabel,
        ),
    ) {
        Text(text = text, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
fun IosChevron(modifier: Modifier = Modifier, color: Color = IosSystemGray3) {
    Text(
        text = "›",
        color = color,
        fontSize = 22.sp,
        lineHeight = 22.sp,
        modifier = modifier,
    )
}

@Composable
fun IosSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        label = "iosSwitchThumb",
    )
    Box(
        modifier = modifier
            .width(51.dp)
            .height(31.dp)
            .clip(RoundedCornerShape(50))
            .background(if (checked) IosSystemGreen else IosSystemGray5)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
    ) {
        Box(
            modifier = Modifier
                .offset(x = 2.dp + thumbOffset, y = 2.dp)
                .size(27.dp)
                .shadow(1.dp, CircleShape)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

@Composable
fun IosSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(IosSystemGray5)
            .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (selected) IosSecondaryGroupedBackground else Color.Transparent)
                    .then(if (selected) Modifier.shadow(1.dp, RoundedCornerShape(7.dp)) else Modifier)
                    .clickable { onSelect(index) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = IosLabel,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
fun IosTabBar(
    selectedTab: Int,
    onSelect: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(IosSecondaryGroupedBackground)
            .navigationBarsPadding(),
    ) {
        HorizontalDivider(color = IosSeparator, thickness = 0.5.dp)
        Row(modifier = Modifier.fillMaxWidth().height(49.dp)) {
            IosTabItem(
                selected = selectedTab == 0,
                label = "同传",
                onClick = { onSelect(0) },
                modifier = Modifier.weight(1f),
                icon = {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                    )
                },
            )
            IosTabItem(
                selected = selectedTab == 1,
                label = "设置",
                onClick = { onSelect(1) },
                modifier = Modifier.weight(1f),
                icon = {
                    Icon(
                        Icons.Filled.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(23.dp),
                    )
                },
            )
        }
    }
}

@Composable
private fun IosTabItem(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    icon: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val color = if (selected) MaterialTheme.colorScheme.primary else IosSystemGray
    Column(
        modifier = modifier
            .fillMaxHeight()
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        androidx.compose.runtime.CompositionLocalProvider(
            androidx.compose.material3.LocalContentColor provides color,
        ) { icon() }
        Text(
            text = label,
            color = color,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, lineHeight = 12.sp),
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
fun StatusDot(color: Color, modifier: Modifier = Modifier, size: Int = 8) {
    Box(
        modifier = modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(color),
    )
}

@Composable
fun TranscriptRow(entry: SubtitleEntry, modifier: Modifier = Modifier) {
    val formatter = remember(entry.timestamp) { SimpleDateFormat("HH:mm", Locale.getDefault()) }
    val time = remember(entry.timestamp) { formatter.format(Date(entry.timestamp)) }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = time,
                color = IosTertiaryLabel,
                style = MaterialTheme.typography.bodySmall,
            )
            if (entry.streaming) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "翻译中",
                    color = IosSystemGray,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Spacer(Modifier.weight(1f))
            entry.latencyMs?.let { latency ->
                Text(
                    text = formatLatency(latency),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (entry.source.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = entry.source,
                color = IosSecondaryLabel,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(5.dp))
        when {
            entry.translation.isNotBlank() -> Text(
                text = entry.translation,
                color = IosLabel,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 8,
                overflow = TextOverflow.Ellipsis,
            )
            entry.streaming -> Text(
                text = if (entry.source.isBlank()) "正在听…" else "正在翻译…",
                color = IosSystemGray,
                style = MaterialTheme.typography.bodyMedium,
            )
            entry.phase == EntryPhase.FAILED -> Text(
                text = "翻译失败",
                color = IosSystemRed,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

fun formatLatency(ms: Long): String =
    if (ms < 1000) "${ms}ms" else String.format(Locale.US, "%.1fs", ms / 1000f)

@Composable
fun AudioLevelTrack(level: Float, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(3.dp)
            .clip(RoundedCornerShape(50))
            .background(IosSystemGray5),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(level.coerceIn(0.02f, 1f))
                .fillMaxHeight()
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.primary),
        )
    }
}
