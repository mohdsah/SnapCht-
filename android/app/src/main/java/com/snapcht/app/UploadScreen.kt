package com.snapcht.app

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private const val MAX_MB = 50
private const val MAX_SECONDS = 90

private fun sizeOf(ctx: Context, uri: Uri): Long =
    ctx.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else -1L } ?: -1L

private fun durationMs(ctx: Context, uri: Uri): Long = runCatching {
    val r = MediaMetadataRetriever(); r.setDataSource(ctx, uri)
    val d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    r.release(); d
}.getOrDefault(0L)

/** Teks kosong = pautan sah. */
private fun linkProblem(raw: String): String {
    val u = raw.trim()
    if (u.isEmpty()) return "Masukkan pautan video."
    if (u.startsWith("https://") && (parseEmbed(u) != null || Regex("\\.(mp4|webm|mov)$", RegexOption.IGNORE_CASE).containsMatchIn(u.substringBefore('?')))) return ""
    val h = runCatching { java.net.URI(u).host?.lowercase() }.getOrNull().orEmpty()
    return when {
        h.startsWith("vm.tiktok") || h.startsWith("vt.tiktok") -> "Pautan pendek TikTok tak disokong. Buka video di pelayar dan salin pautan penuh (tiktok.com/@nama/video/...)."
        h.endsWith("instagram.com") -> "Pautan Instagram mesti ke siaran atau reel awam."
        h.endsWith("facebook.com") -> "Pautan Facebook mesti ke video atau reel awam."
        h.endsWith("youtube.com") -> "Pautan YouTube mesti ke video (watch?v=..., /shorts/...)."
        else -> "Pautan tidak disokong. Guna .mp4/.webm/.mov atau pautan awam YouTube, TikTok, Facebook, Instagram."
    }
}

@Composable
fun UploadScreen(vm: AppVm) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val lineColor = MaterialTheme.colorScheme.primary
    var mode by remember { mutableIntStateOf(0) } // 0 fail (Cloudinary), 1 pautan
    var uri by remember { mutableStateOf<Uri?>(null) }
    var sizeBytes by remember { mutableLongStateOf(0L) }
    var info by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var caption by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf("") }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u ->
        error = ""; uri = null; info = ""
        if (u != null) {
            val size = sizeOf(ctx, u); val dur = durationMs(ctx, u)
            when {
                size > MAX_MB * 1024L * 1024L -> error = "Fail terlalu besar (maks ${MAX_MB}MB)"
                dur > MAX_SECONDS * 1000L -> error = "Video terlalu panjang (maks $MAX_SECONDS saat)"
                else -> { uri = u; sizeBytes = size; info = "${"%.1f".format(size / 1048576.0)}MB · ${dur / 1000} saat" }
            }
        }
    }

    fun publish() {
        error = ""
        if (mode == 0 && uri == null) { error = "Sila pilih video."; return }
        if (mode == 1) { val p = linkProblem(link); if (p.isNotEmpty()) { error = p; return } }
        busy = true; progress = 0f
        scope.launch {
            try {
                val url = if (mode == 0) Api.uploadVideo(ctx, uri!!, sizeBytes) { progress = it } else link.trim()
                Api.insertVideo(url, caption.trim().ifBlank { "Tiada kapsyen" }, vm.me?.username ?: "pengguna")
                vm.message = "✅ Video diterbitkan!"; vm.loadFeed("foryou"); vm.screen = Screen.Feed
            } catch (e: Exception) { error = "❌ " + (e.message ?: "Gagal") } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).imePadding()) {
        Text("🎥 Muat Naik Video", fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(14.dp))
        Row(Modifier.clip(RoundedCornerShape(30.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp)) {
            listOf("📁 Fail video", "🔗 Pautan").forEachIndexed { i, label ->
                val sel = mode == i
                Text(label, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                    color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(30.dp))
                        .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                        .clickable(enabled = !busy) { mode = i; error = "" }.padding(vertical = 12.dp))
            }
        }
        Spacer(Modifier.height(14.dp))
        if (mode == 0) {
            Box(Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(22.dp))
                .drawBehind { drawRoundRect(lineColor, cornerRadius = CornerRadius(22.dp.toPx()), style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(22f, 14f)))) }
                .clickable(enabled = !busy) { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                contentAlignment = Alignment.Center) {
                val u = uri
                if (u != null) {
                    UriThumb(u, Modifier.fillMaxSize())
                    Text("✅ $info\nTekan untuk tukar", color = Color.White, textAlign = TextAlign.Center, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(Color(0x99000000)).padding(12.dp))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("📁", fontSize = 44.sp)
                        Text("Tekan untuk pilih video", fontWeight = FontWeight.SemiBold, color = lineColor)
                        Text("Maks ${MAX_MB}MB · maks $MAX_SECONDS saat", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        } else {
            OutlinedTextField(link, { link = it }, label = { Text("Tampal pautan video") }, modifier = Modifier.fillMaxWidth(), enabled = !busy)
            val problem = if (link.isBlank()) "" else linkProblem(link)
            val em = parseEmbed(link)
            Text(when { link.isBlank() -> "YouTube, TikTok, Facebook, Instagram (awam) atau pautan .mp4 / .webm / .mov. Hanya pautan disimpan."
                problem.isNotEmpty() -> problem; em != null -> "✅ Dikesan: ${em.label}"; else -> "✅ Pautan fail video" },
                fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
                color = when { link.isBlank() -> MaterialTheme.colorScheme.onSurfaceVariant; problem.isNotEmpty() -> MaterialTheme.colorScheme.error; else -> Color(0xFF16A34A) })
        }
        Spacer(Modifier.height(14.dp))
        OutlinedTextField(caption, { if (it.length <= 500) caption = it }, label = { Text("Kapsyen dan #hashtag") }, modifier = Modifier.fillMaxWidth(), minLines = 3, enabled = !busy)
        Text("${caption.length}/500", fontSize = 12.sp, modifier = Modifier.align(Alignment.End))
        if (busy) {
            Spacer(Modifier.height(8.dp))
            if (mode == 0) { LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth()); Text("Memuat naik ${(progress * 100).toInt()}% · jangan tutup app", fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp)) }
            else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(vertical = 8.dp))
        Spacer(Modifier.height(10.dp))
        Button(onClick = { publish() }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(54.dp)) { Text("Terbitkan Video", fontSize = 16.sp) }
    }
}
