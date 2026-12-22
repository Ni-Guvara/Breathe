package app.opal.core.design

internal fun formatDuration(ms: Long): String {
    if (ms <= 0) return "0秒"
    if (ms < 1_000) return "<1秒"
    if (ms < 60_000) return "${ms / 1000}秒"
    val minutes = ms / 60_000
    val hours = minutes / 60
    val seconds = ms / 1_000 % 60
    return when {
        hours > 0 && minutes % 60 == 0L -> "${hours}小时"
        hours > 0 -> "${hours}小时${minutes % 60}分"
        seconds == 0L -> "${minutes}分钟"
        else -> "${minutes}分${seconds}秒"
    }
}
