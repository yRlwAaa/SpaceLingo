package com.yrlwa.spacelingo.model

/**
 * User-selectable interface/subtitle font. The options map to Android system font
 * families so no third-party font files are redistributed with the app.
 */
enum class AppFont(val storageKey: String, val label: String) {
    SYSTEM("system", "系统"),
    SERIF("serif", "衬线"),
    MONO("mono", "等宽"),
    LOLI("loli", "萝莉体");

    companion object {
        fun fromKey(value: String?): AppFont =
            entries.firstOrNull { it.storageKey == value } ?: SYSTEM
    }
}

/**
 * User-selectable page background. These are light iOS-style canvas colors; text
 * color, accent blue and the dark floating subtitle card stay deliberately unchanged.
 */
enum class AppBackground(
    val storageKey: String,
    val label: String,
    val argb: Long,
) {
    MIST("mist", "雾灰", 0xFFF2F2F7),
    SAND("sand", "暖沙", 0xFFF5EFE6),
    SKY("sky", "雾蓝", 0xFFEAF2FB),
    MINT("mint", "薄荷", 0xFFEAF4EC),
    LILAC("lilac", "丁香", 0xFFF3EEFA),
    SAKURA("sakura", "樱花", 0xFFFBEDF0);

    companion object {
        fun fromKey(value: String?): AppBackground =
            entries.firstOrNull { it.storageKey == value } ?: MIST
    }
}

const val APP_AUTHOR = "yRlwAaa"
