package io.github.exulansis404.callrecorder.ui

import android.os.Build
import io.github.exulansis404.callrecorder.R

/**
 * Works out which phone this is, so every guide can show steps that match the user's brand,
 * model and Android version instead of a generic wall of text. Brand is read from the
 * manufacturer; where a maker ships a known skin (MIUI, One UI, ColorOS...) the steps follow
 * that skin. Unknown makers fall back to plain, stock-Android steps.
 */
enum class Brand(private val makers: List<String>) {
    SAMSUNG(listOf("samsung")),
    XIAOMI(listOf("xiaomi", "redmi", "poco")),
    OPPO(listOf("oppo")),
    REALME(listOf("realme")),
    VIVO(listOf("vivo", "iqoo")),
    ONEPLUS(listOf("oneplus")),
    MOTOROLA(listOf("motorola", "lenovo")),
    NOTHING(listOf("nothing")),
    HONOR(listOf("honor")),
    HUAWEI(listOf("huawei")),
    PIXEL(listOf("google")),
    OTHER(emptyList());

    companion object {
        fun detect(): Brand {
            val maker = Build.MANUFACTURER.orEmpty().lowercase()
            val brandTag = Build.BRAND.orEmpty().lowercase()
            return entries.firstOrNull { b ->
                b.makers.any { maker.contains(it) || brandTag.contains(it) }
            } ?: OTHER
        }
    }
}

object Device {
    val brand: Brand get() = Brand.detect()

    /** "Motorola edge 60 stylus" — the maker's own model name, tidied for display. */
    val model: String
        get() {
            val m = Build.MODEL.orEmpty().trim()
            val maker = Build.MANUFACTURER.orEmpty().trim()
            return when {
                m.isEmpty() -> maker.ifEmpty { "your phone" }
                m.lowercase().startsWith(maker.lowercase()) || maker.isEmpty() -> m
                else -> "${maker.replaceFirstChar { it.uppercase() }} $m"
            }
        }

    /** The Android version, e.g. "Android 16". */
    val androidVersion: String get() = "Android ${Build.VERSION.RELEASE}"

    val sdk: Int get() = Build.VERSION.SDK_INT

    /** One line for the top of a guide: "Motorola edge 60 stylus · Android 16". */
    val label: String get() = "$model · $androidVersion"

    /** Whether we have hand-written, brand-specific steps (vs the generic fallback). */
    val isKnownBrand: Boolean get() = brand != Brand.OTHER

    /** The brand's battery / don't-kill steps. */
    val batterySteps: Int
        get() = when (brand) {
            Brand.SAMSUNG -> R.string.batt_steps_samsung
            Brand.XIAOMI -> R.string.batt_steps_xiaomi
            Brand.OPPO -> R.string.batt_steps_oppo
            Brand.REALME -> R.string.batt_steps_realme
            Brand.VIVO -> R.string.batt_steps_vivo
            Brand.ONEPLUS -> R.string.batt_steps_oneplus
            Brand.MOTOROLA -> R.string.batt_steps_motorola
            Brand.NOTHING -> R.string.batt_steps_nothing
            Brand.HONOR -> R.string.batt_steps_honor
            Brand.HUAWEI -> R.string.batt_steps_huawei
            Brand.PIXEL -> R.string.batt_steps_pixel
            Brand.OTHER -> R.string.batt_steps_generic
        }

    /** Whether this brand also needs a separate "autostart / app launch" switch. */
    val hasAutostart: Boolean
        get() = brand in setOf(
            Brand.XIAOMI, Brand.OPPO, Brand.REALME, Brand.VIVO, Brand.HONOR, Brand.HUAWEI
        )
}
