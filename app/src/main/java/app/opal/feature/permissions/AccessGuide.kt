package app.opal.feature.permissions

import android.os.Build
import app.opal.core.service.BackgroundProfile

/** Menu names are hints: a service may be a row in a group or on a separate page. */
internal data class AccessGuide(
    val device: String,
    val list: String,
    val alternative: String,
    val scrollHint: String? = null
) {
    companion object {
        fun current() = forDevice(Build.BRAND, Build.MANUFACTURER, Build.DISPLAY, Build.VERSION.SDK_INT)

        fun forDevice(brand: String, maker: String, display: String, sdk: Int): AccessGuide {
            val older = sdk < 31
            val family = BackgroundProfile.detect(brand, maker, display)
            return when (family) {
                BackgroundProfile.XIAOMI -> AccessGuide(
                    if (brand.equals("redmi", true)) "REDMI" else "小米",
                    if (older) "通用 · 服务" else "通用 · 已下载的应用",
                    "在「通用」页向上滑，部分版本叫「已下载的服务」或「服务」。",
                    "在「通用」页向上滑"
                )
                BackgroundProfile.OPPO, BackgroundProfile.ONEPLUS, BackgroundProfile.REALME -> AccessGuide(
                    when (family) {
                        BackgroundProfile.ONEPLUS -> "一加"
                        BackgroundProfile.REALME -> "realme"
                        else -> "OPPO"
                    },
                    if (older) "服务" else "已下载的应用",
                    "在「辅助功能」或「无障碍」的「通用」页找「服务」或「已安装的服务」。"
                )
                BackgroundProfile.VIVO, BackgroundProfile.IQOO -> AccessGuide(
                    if (family == BackgroundProfile.IQOO) "iQOO" else "vivo",
                    "无障碍 · 服务",
                    "在「快捷与辅助」里的「无障碍」向上滑。部分版本在「已下载的应用」中。"
                )
                BackgroundProfile.GENERIC -> when {
                    brand.equals("HONOR", true) || maker.equals("HONOR", true) ||
                        display.contains("MagicOS", true) ->
                        AccessGuide("荣耀", "下载服务", "在「辅助功能」里打开「无障碍」，向上滑到服务列表。")
                    brand.equals("HUAWEI", true) || maker.equals("HUAWEI", true) ||
                        display.contains("EMUI", true) ->
                        AccessGuide("华为", "已安装的服务", "在「辅助功能」里打开「无障碍」，也可以找「下载服务」。")
                    brand.equals("samsung", true) || maker.equals("samsung", true) ->
                        AccessGuide("三星", if (older) "已安装的服务" else "已安装的应用程序",
                            "在「辅助功能」里找「已安装的应用」或「服务」。")
                    else -> AccessGuide("Android", if (older) "下载的服务" else "已下载的应用",
                        "在系统设置搜索「无障碍」或「辅助功能」，向上滑到服务列表。")
                }
            }
        }
    }
}
