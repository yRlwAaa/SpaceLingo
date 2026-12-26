package com.yrlwa.spacelingo.service

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.WindowMetrics
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.yrlwa.spacelingo.R
import com.yrlwa.spacelingo.data.SettingsRepository
import com.yrlwa.spacelingo.model.AppFont
import com.yrlwa.spacelingo.model.EngineMode
import com.yrlwa.spacelingo.model.EntryPhase
import com.yrlwa.spacelingo.model.SubtitleEntry
import com.yrlwa.spacelingo.model.LiveUiState
import java.util.Locale
import kotlin.math.max

data class OverlayData(
    val entries: List<SubtitleEntry>,
    val status: String,
    val lastLatencyMs: Long?,
    val activeEntryId: String?,
    val activeMode: EngineMode?,
)

/**
 * Draws the floating subtitle card over X Spaces using a programmatic view tree. It is
 * added by the foreground service and remains visible while the user is in X.
 */
class OverlayController(
    context: Context,
    private val onClose: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val windowManager = appContext.getSystemService(WindowManager::class.java)
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private var root: FrameLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var card: LinearLayout? = null
    private var header: LinearLayout? = null
    private var titleView: TextView? = null
    private var dotView: View? = null
    private var entriesContainer: LinearLayout? = null
    private var statusView: TextView? = null
    private var latencyView: TextView? = null
    private var collapseButton: TextView? = null
    private var lastData: OverlayData? = null
    private var collapsed = false
    private var renderScheduled = false
    private val loliBaseTypeface: Typeface by lazy { appContext.resources.getFont(R.font.loli) }

    private val renderRunnable = Runnable {
        renderScheduled = false
        renderNow()
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attach() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { attach() }
            return
        }
        if (root != null) return
        check(Settings.canDrawOverlays(appContext)) { "缺少悬浮窗权限，请先在设置里授予“显示在其他应用上层”" }
        val (screenWidth, screenHeight) = screenSize()
        val cardWidth = screenWidth - dp(24)
        val cardView = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(12), dp(12), dp(12))
            background = cardBackground()
            elevation = dp(14).toFloat()
            clipToOutline = false
        }
        val headerRow = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(32)
        }
        val dot = View(appContext).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(10, 132, 255))
            }
            layoutParams = LinearLayout.LayoutParams(dp(6), dp(6)).apply { marginEnd = dp(9) }
        }
        val title = TextView(appContext).apply {
            text = "空间译"
            setTextColor(Color.rgb(245, 243, 238))
            textSize = 12.5f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            letterSpacing = 0.08f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val collapse = iconButton("—").apply {
            contentDescription = "折叠字幕"
            setOnClickListener {
                collapsed = !collapsed
                updateWindowSize()
                renderNow()
            }
        }
        val close = iconButton("×").apply {
            contentDescription = "停止同传"
            setOnClickListener { onClose() }
        }
        headerRow.addView(dot)
        headerRow.addView(title)
        headerRow.addView(collapse)
        headerRow.addView(close)

        val entries = LinearLayout(appContext).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
        }
        val footer = LinearLayout(appContext).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
        }
        val status = TextView(appContext).apply {
            setTextColor(Color.rgb(166, 161, 150))
            textSize = 10.5f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val latency = TextView(appContext).apply {
            setTextColor(Color.rgb(10, 132, 255))
            textSize = 10.5f
            typeface = Typeface.MONOSPACE
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) }
        }
        footer.addView(status)
        footer.addView(latency)

        cardView.addView(headerRow)
        cardView.addView(entries)
        cardView.addView(footer)

        val container = FrameLayout(appContext).apply {
            addView(
                cardView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        val windowParams = WindowManager.LayoutParams(
            cardWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt(KEY_X, dp(12)).coerceIn(0, max(0, screenWidth - cardWidth))
            y = prefs.getInt(KEY_Y, (screenHeight * 0.60f).toInt()).coerceIn(0, max(0, screenHeight - dp(120)))
        }

        headerRow.setOnTouchListener { _, event -> handleDrag(event) }

        root = container
        card = cardView
        header = headerRow
        titleView = title
        dotView = dot
        entriesContainer = entries
        statusView = status
        latencyView = latency
        collapseButton = collapse
        params = windowParams

        try {
            windowManager.addView(container, windowParams)
        } catch (t: Throwable) {
            root = null
            params = null
            card = null
            throw IllegalStateException("悬浮字幕添加失败：${t.message ?: t.javaClass.simpleName}", t)
        }
        container.post { clampPosition() }
        renderNow()
    }

    fun detach() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post { detach() }
            return
        }
        root?.let { runCatching { windowManager.removeViewImmediate(it) } }
        root = null
        params = null
        card = null
        header = null
        titleView = null
        dotView = null
        entriesContainer = null
        statusView = null
        latencyView = null
        collapseButton = null
        renderScheduled = false
        mainHandler.removeCallbacks(renderRunnable)
    }

    fun render(data: OverlayData) {
        lastData = data
        scheduleRender()
    }

    fun refreshStyle() {
        scheduleRender()
    }

    private fun scheduleRender() {
        if (root == null || renderScheduled) return
        renderScheduled = true
        mainHandler.post(renderRunnable)
    }

    private fun renderNow() {
        val data = lastData ?: return
        val container = root ?: return
        val cardView = card ?: return
        val entries = entriesContainer ?: return
        val footerVisible = !collapsed
        val style = SettingsRepository.settings.value
        val accent = Color.rgb(10, 132, 255)

        dotView?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(accent)
        }
        titleView?.typeface = overlayTypeface(style.fontOption, bold = true)
        statusView?.typeface = overlayTypeface(style.fontOption, bold = false)
        latencyView?.setTextColor(accent)
        latencyView?.typeface = overlayTypeface(style.fontOption, bold = false)

        titleView?.text = if (collapsed && data.lastLatencyMs != null) {
            "空间译 · ${formatLatency(data.lastLatencyMs)}"
        } else {
            "空间译"
        }
        collapseButton?.text = if (collapsed) "+" else "—"
        entries.visibility = if (footerVisible) View.VISIBLE else View.GONE
        statusView?.parent?.let { (it as? View)?.visibility = if (footerVisible) View.VISIBLE else View.GONE }

        cardView.background = cardBackground()

        entries.removeAllViews()
        val visible = data.entries.takeLast(2)
        if (visible.isEmpty()) {
            entries.addView(hintView("等待 X Spaces 的声音…", style.fontOption))
        } else {
            visible.forEachIndexed { index, entry ->
                if (index > 0) entries.addView(divider())
                val isLatest = index == visible.lastIndex
                addEntryViews(
                    parent = entries,
                    entry = entry,
                    latest = isLatest,
                    showOriginal = style.showOriginal,
                    fontScale = style.overlayFontScale.toDouble(),
                    font = style.fontOption,
                )
            }
        }

        statusView?.text = data.status.ifBlank { "正在聆听 X Spaces…" }
        val latency = data.lastLatencyMs
        latencyView?.text = latency?.let { "延迟 ${formatLatency(it)}" }.orEmpty()
        latencyView?.visibility = if (latency != null) View.VISIBLE else View.GONE

        if (container.width > 0) clampPosition()
    }

    private fun addEntryViews(
        parent: LinearLayout,
        entry: SubtitleEntry,
        latest: Boolean,
        showOriginal: Boolean,
        fontScale: Double,
        font: AppFont,
    ) {
        val original = entry.source.trim()
        val translation = entry.translation.trim()
        val textAlpha = if (latest) 255 else 150

        if (showOriginal && original.isNotBlank()) {
            parent.addView(TextView(appContext).apply {
                text = original
                setTextColor(Color.argb((textAlpha * 0.78f).toInt(), 207, 202, 190))
                textSize = (11.5 * fontScale).toFloat().coerceIn(9.5f, 16f)
                typeface = overlayTypeface(font, bold = false)
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(0f, 1.05f)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = dp(2) }
            })
        }

        val translationText = when {
            translation.isNotBlank() -> translation
            entry.phase == EntryPhase.FAILED -> "翻译失败"
            entry.streaming -> if (original.isNotBlank() || entry.phase == EntryPhase.TRANSLATING) "正在翻译…" else "正在听…"
            else -> ""
        }
        if (translationText.isNotBlank()) {
            parent.addView(TextView(appContext).apply {
                text = translationText
                setTextColor(Color.argb(textAlpha, 255, 253, 248))
                textSize = (18.0 * fontScale).toFloat().coerceIn(14f, 26f)
                typeface = overlayTypeface(font, bold = latest)
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
                setLineSpacing(0f, 1.12f)
                includeFontPadding = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                )
            })
        }
    }

    private fun hintView(text: String, font: AppFont): TextView = TextView(appContext).apply {
        this.text = text
        setTextColor(Color.rgb(166, 161, 150))
        textSize = 13f
        typeface = overlayTypeface(font, bold = false)
        setPadding(0, dp(8), 0, dp(5))
    }

    private fun overlayTypeface(font: AppFont, bold: Boolean): Typeface {
        val style = if (bold) Typeface.BOLD else Typeface.NORMAL
        if (font == AppFont.LOLI) {
            return Typeface.create(loliBaseTypeface, style)
        }
        val family = when (font) {
            AppFont.SYSTEM -> "sans-serif"
            AppFont.SERIF -> "serif"
            AppFont.MONO -> "monospace"
            AppFont.LOLI -> "sans-serif"
        }
        return Typeface.create(family, style)
    }

    private fun divider(): View = View(appContext).apply {
        setBackgroundColor(Color.argb(22, 255, 255, 255))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            1,
        ).apply {
            topMargin = dp(6)
            bottomMargin = dp(6)
        }
    }

    private fun iconButton(label: String): TextView = TextView(appContext).apply {
        text = label
        setTextColor(Color.argb(210, 233, 230, 221))
        textSize = 18f
        gravity = Gravity.CENTER
        includeFontPadding = false
        setPadding(dp(10), dp(2), dp(10), dp(4))
        isClickable = true
        isFocusable = true
    }

    private fun cardBackground(): GradientDrawable {
        val opacity = SettingsRepository.settings.value.overlayOpacity.coerceIn(0.35f, 0.98f)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20).toFloat()
            setColor(Color.argb((opacity * 255).toInt(), 28, 28, 30))
            setStroke(dp(1), Color.argb(30, 235, 235, 245))
        }
    }

    private fun formatLatency(ms: Long): String =
        if (ms < 1000) "${ms}ms" else String.format(Locale.US, "%.1fs", ms / 1000f)

    private fun updateWindowSize() {
        val container = root ?: return
        val layout = params ?: return
        val (screenWidth, screenHeight) = screenSize()
        val desiredWidth = if (collapsed) dp(176).coerceAtMost(screenWidth - dp(24)) else screenWidth - dp(24)
        layout.width = desiredWidth
        layout.x = if (collapsed) {
            prefs.getInt(KEY_X, dp(12)).coerceIn(0, max(0, screenWidth - desiredWidth))
        } else {
            dp(12).coerceIn(0, max(0, screenWidth - dp(24)))
        }
        layout.y = layout.y.coerceIn(0, max(0, screenHeight - dp(80)))
        runCatching { windowManager.updateViewLayout(container, layout) }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun handleDrag(event: MotionEvent): Boolean {
        val container = root ?: return false
        val layout = params ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                dragStartX = layout.x
                dragStartY = layout.y
                touchStartX = event.rawX
                touchStartY = event.rawY
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val (screenWidth, screenHeight) = screenSize()
                val dx = (event.rawX - touchStartX).toInt()
                val dy = (event.rawY - touchStartY).toInt()
                layout.x = (dragStartX + dx).coerceIn(0, max(0, screenWidth - layout.width))
                layout.y = (dragStartY + dy).coerceIn(0, max(0, screenHeight - max(dp(64), container.height)))
                runCatching { windowManager.updateViewLayout(container, layout) }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                prefs.edit().putInt(KEY_X, layout.x).putInt(KEY_Y, layout.y).apply()
                return true
            }
        }
        return false
    }

    private fun clampPosition() {
        val container = root ?: return
        val layout = params ?: return
        val (screenWidth, screenHeight) = screenSize()
        val height = max(dp(64), container.height)
        layout.x = layout.x.coerceIn(0, max(0, screenWidth - layout.width))
        layout.y = layout.y.coerceIn(0, max(0, screenHeight - height))
        runCatching { windowManager.updateViewLayout(container, layout) }
    }

    private fun screenSize(): Pair<Int, Int> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = windowManager.currentWindowMetrics.bounds
            bounds.width() to bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        appContext.resources.displayMetrics,
    ).toInt()

    private var dragStartX = 0
    private var dragStartY = 0
    private var touchStartX = 0f
    private var touchStartY = 0f

    private companion object {
        const val PREFS_NAME = "spacelingo_overlay"
        const val KEY_X = "window_x"
        const val KEY_Y = "window_y"
    }
}
