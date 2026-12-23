package io.github.zell71.shieldiptv.ui.media

/** 6420 seconds -> "1h 47m"; 2700 -> "45m". */
fun lengthText(seconds: Int?): String? {
    if (seconds == null || seconds <= 0) return null
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

/** 2_530_000 ms -> "42:10"; 4_000_000 -> "1:06:40". */
fun clockText(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun ratingText(rating: Double?): String? = rating?.let { "★ %.1f".format(it) }
