package com.snapcht.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Kemas kini sendiri (untuk APK yang diedar di luar Play Store).
 * App menyemak `${WEB_URL}/app/version.json`. Android sendiri menolak APK yang tidak ditandatangani
 * dengan kunci yang sama, dan SHA-256 (jika diisi dalam version.json) disemak sebelum pemasangan.
 */
object Updater {
    data class Info(val code: Int, val name: String, val url: String, val notes: String, val force: Boolean, val sha256: String?)

    private val http = OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    suspend fun check(): Info? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("${BuildConfig.WEB_URL}/app/version.json?t=${System.currentTimeMillis()}")
                .header("Cache-Control", "no-cache").build()
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val o = Json.parseToJsonElement(r.body?.string().orEmpty()).jsonObject
                val code = o["versionCode"]?.jsonPrimitive?.intOrNull ?: return@use null
                val url = o["apkUrl"]?.jsonPrimitive?.contentOrNull ?: return@use null
                if (code <= BuildConfig.VERSION_CODE || !url.startsWith("https://")) return@use null
                Info(code, o["versionName"]?.jsonPrimitive?.contentOrNull ?: code.toString(), url,
                    o["notes"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    o["force"]?.jsonPrimitive?.booleanOrNull ?: false,
                    o["sha256"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() })
            }
        }.getOrNull()
    }

    suspend fun download(ctx: Context, info: Info, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val out = File(dir, "snapcht-${info.code}.apk")
        http.newCall(Request.Builder().url(info.url).build()).execute().use { r ->
            if (!r.isSuccessful) throw ApiException("Muat turun gagal (${r.code})")
            val body = r.body ?: throw ApiException("Muat turun gagal")
            val total = body.contentLength(); var read = 0L
            val md = MessageDigest.getInstance("SHA-256")
            body.byteStream().use { ins ->
                out.outputStream().use { os ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val n = ins.read(buf); if (n < 0) break
                        os.write(buf, 0, n); md.update(buf, 0, n); read += n
                        if (total > 0) onProgress(read.toFloat() / total)
                    }
                }
            }
            val hex = md.digest().joinToString("") { "%02x".format(it) }
            if (info.sha256 != null && !hex.equals(info.sha256, ignoreCase = true)) {
                out.delete(); throw ApiException("Fail kemas kini rosak (semakan SHA-256 gagal)")
            }
        }
        out
    }

    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()

    fun openInstallSettings(ctx: Context) {
        ctx.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", apk)
        ctx.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

@Composable
fun UpdateDialog(vm: AppVm, info: Updater.Info) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableStateOf<Float?>(null) }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!info.force && progress == null) vm.update = null },
        title = { Text("🚀 Kemas kini ${info.name}") },
        text = {
            Column {
                Text(info.notes.ifBlank { "Versi baharu SnapCht tersedia." })
                progress?.let { p ->
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth())
                    Text("${(p * 100).toInt()}%", modifier = Modifier.padding(top = 4.dp))
                }
                if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 8.dp))
            }
        },
        confirmButton = {
            Button(enabled = progress == null, onClick = {
                error = ""
                if (!Updater.canInstall(ctx)) {
                    error = "Benarkan 'Pasang app tidak dikenali' untuk SnapCht di tetapan yang dibuka, kemudian tekan butang ini semula."
                    Updater.openInstallSettings(ctx)
                } else scope.launch {
                    try {
                        progress = 0f
                        val f = Updater.download(ctx, info) { progress = it }
                        Updater.install(ctx, f)
                    } catch (e: Exception) { error = e.message ?: "Gagal" } finally { progress = null }
                }
            }) { Text("Kemas kini sekarang") }
        },
        dismissButton = { if (!info.force) TextButton(enabled = progress == null, onClick = { vm.update = null }) { Text("Kemudian") } }
    )
}
