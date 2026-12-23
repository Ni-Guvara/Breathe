package app.opal.core.service

import android.os.Build
import java.util.Locale

/** Hints only. A brand cannot prove the state of a vendor-specific switch. */
internal enum class BackgroundProfile(val title: String, val hint: String) {
    XIAOMI("小米后台权限", "暂停页没出现？检查「后台弹出界面」和「自启动」。"),
    OPPO("OPPO 后台运行", "在电池设置中检查「允许后台活动」，部分版本在「自启动」。"),
    ONEPLUS("一加后台运行", "检查 breathe 的「允许后台活动」和「自启动」。"),
    REALME("realme 后台运行", "检查 breathe 的「允许后台活动」和「自启动」。"),
    VIVO("vivo 后台运行", "在「后台耗电管理」检查 breathe，并核对「自启动」。"),
    IQOO("iQOO 后台运行", "在「后台耗电管理」检查 breathe，并核对「自启动」。"),
    GENERIC("应用信息", "服务常断开时，检查 breathe 的后台运行限制。");

    companion object {
        val current by lazy { detect(Build.BRAND, Build.MANUFACTURER, Build.DISPLAY) }

        fun detect(brand: String, manufacturer: String, display: String): BackgroundProfile {
            // iQOO can report vivo as its manufacturer. Prefer the retail brand.
            for (value in listOf(brand, manufacturer)) {
                when (value.trim().lowercase(Locale.ROOT)) {
                    "xiaomi", "redmi", "poco" -> return XIAOMI
                    "oppo" -> return OPPO
                    "oneplus" -> return ONEPLUS
                    "realme" -> return REALME
                    "vivo" -> return VIVO
                    "iqoo" -> return IQOO
                }
            }
            return when {
                display.contains("MIUI", true) || display.contains("HyperOS", true) -> XIAOMI
                display.contains("ColorOS", true) -> OPPO
                display.contains("OriginOS", true) || display.contains("Funtouch", true) -> VIVO
                else -> GENERIC
            }
        }
    }
}
