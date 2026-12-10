package com.snapcht.app

import kotlinx.serialization.Serializable

@Serializable
data class Video(
    val id: String, val user_id: String, val username: String = "",
    val description: String? = null, val video_url: String,
    val likes: Int = 0, val views: Int = 0, val created_at: String? = null
)

@Serializable
data class Profile(
    val id: String, val username: String = "", val display_name: String? = null,
    val bio: String? = null, val location: String? = null, val avatar_url: String? = null,
    val follower_count: Int = 0, val role: String = "user", val banned: Boolean = false
) {
    val shownName: String get() = display_name?.takeIf { it.isNotBlank() } ?: username
}

@Serializable
data class Comment(val id: String, val username: String = "", val comment_text: String = "", val created_at: String? = null)

data class Session(val access: String, val refresh: String, val userId: String, val expiresAt: Long)

// ===== Lencana pengikut (sama seperti laman web) =====
data class Tier(val min: Int, val label: String, val icon: String, val name: String)

val TIERS = listOf(
    Tier(1_000_000, "1M", "👑", "Mahkota"), Tier(500_000, "500K", "💐", "Jambangan"),
    Tier(100_000, "100K", "🌹", "Mawar"), Tier(50_000, "50K", "🌺", "Raya"),
    Tier(10_000, "10K", "🌸", "Sakura"), Tier(5_000, "5K", "🌼", "Kekwa"),
    Tier(1_000, "1K", "🌱", "Tunas")
)
fun badgeFor(n: Int): Tier? = TIERS.firstOrNull { n >= it.min }

fun formatNum(n: Int): String = when {
    n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format("%.1fK", n / 1_000.0)
    else -> n.toString()
}

data class Embed(val label: String, val src: String, val thumb: String?, val ytId: String? = null)

/** Hanya URL embed rasmi dibina di sini; URL pengguna tidak pernah dimuatkan terus ke WebView. */
fun parseEmbed(raw: String): Embed? {
    val u = runCatching { java.net.URI(raw.trim()) }.getOrNull() ?: return null
    if (u.scheme != "https" && u.scheme != "http") return null
    val host = (u.host ?: return null).lowercase().removePrefix("www.").removePrefix("m.").removePrefix("mobile.")
    val path = u.path ?: ""
    fun yt(id: String) = Embed("YouTube",
        "https://www.youtube-nocookie.com/embed/$id?autoplay=1&mute=1&playsinline=1&rel=0&loop=1&playlist=$id&origin=${java.net.URLEncoder.encode(BuildConfig.WEB_URL, "UTF-8")}",
        "https://img.youtube.com/vi/$id/hqdefault.jpg", id)
    if (host == "youtu.be") Regex("^/([\\w-]{11})").find(path)?.let { return yt(it.groupValues[1]) }
    if (host == "youtube.com" || host == "music.youtube.com") {
        val v = (u.rawQuery ?: "").split("&").map { it.split("=", limit = 2) }.firstOrNull { it[0] == "v" }?.getOrNull(1)
        if (path == "/watch" && v != null && Regex("^[\\w-]{11}$").matches(v)) return yt(v)
        Regex("^/(shorts|embed|live)/([\\w-]{11})").find(path)?.let { return yt(it.groupValues[2]) }
    }
    if (host == "tiktok.com")
        Regex("^/@[\\w.-]+/video/(\\d{8,25})").find(path)?.let { return Embed("TikTok", "https://www.tiktok.com/embed/v2/${it.groupValues[1]}", null) }
    if (host == "facebook.com" || host == "fb.watch") {
        val ok = host == "fb.watch" || Regex("/(videos|reel|reels)/").containsMatchIn(path) || path == "/watch" || Regex("^/share/[vr]/").containsMatchIn(path)
        if (ok) return Embed("Facebook", "https://www.facebook.com/plugins/video.php?href=${java.net.URLEncoder.encode(raw.trim(), "UTF-8")}&show_text=false&width=500", null)
    }
    if (host == "instagram.com")
        Regex("^/(p|reel|reels|tv)/([\\w-]{5,20})").find(path)?.let {
            val t = if (it.groupValues[1] == "reels") "reel" else it.groupValues[1]
            return Embed("Instagram", "https://www.instagram.com/$t/${it.groupValues[2]}/embed", null)
        }
    return null
}

fun platformOf(url: String): String? = parseEmbed(url)?.label

/** Gambar kecil: YouTube / Cloudinary diambil terus; fail video lain guna bingkai video (Coil). */
fun thumbOf(url: String): String? {
    parseEmbed(url)?.let { return it.thumb }
    val clean = url.substringBefore('?')
    if ("res.cloudinary.com" in clean && "/video/upload/" in clean)
        return clean.replace("/video/upload/", "/video/upload/so_0,w_480,h_640,c_fill/").substringBeforeLast('.') + ".jpg"
    return null
}

@Serializable
data class Msg(val id: String, val from_user: String, val to_user: String, val message: String = "", val created_at: String? = null)

data class Convo(val partner: String, val last: String, val mine: Boolean)


@kotlinx.serialization.Serializable
data class LiveSession(
    val id: String, val host_user_id: String, val host_username: String = "",
    val title: String = "LIVE", val channel_name: String, val status: String = "live",
    val created_at: String? = null
)

@kotlinx.serialization.Serializable
data class VoiceRoom(
    val id: String, val owner_user_id: String, val owner_username: String = "",
    val title: String = "Voice Room", val channel_name: String, val status: String = "open",
    val created_at: String? = null
)

@kotlinx.serialization.Serializable
data class LiveChatMessage(
    val id: String, val live_id: String, val user_id: String,
    val username: String = "", val message: String = "", val created_at: String? = null
)

data class AgoraJoinInfo(val appId: String, val token: String, val uid: Int)
