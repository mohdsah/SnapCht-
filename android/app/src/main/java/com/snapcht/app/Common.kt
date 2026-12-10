package com.snapcht.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import kotlinx.coroutines.delay

val Violet = Color(0xFF6C4CFF)
val Lilac = Color(0xFFA78BFA)

@Composable
fun Avatar(url: String?, name: String, size: Dp, modifier: Modifier = Modifier) {
    val base = modifier.size(size).clip(CircleShape)
    if (!url.isNullOrBlank()) {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = base)
    } else {
        Box(base.background(Brush.linearGradient(listOf(Violet, Color(0xFFFFB020)))), contentAlignment = Alignment.Center) {
            Text(name.take(1).uppercase().ifEmpty { "?" }, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value / 2.2f).sp)
        }
    }
}

@Composable
fun BadgeIcon(followers: Int) {
    val b = badgeFor(followers) ?: return
    Text(" ${b.icon}", fontSize = 15.sp)
}

@Composable
fun TierPill(followers: Int) {
    val b = badgeFor(followers) ?: return
    Text("${b.icon} ${b.name} · ${b.label}+ pengikut", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
}

private var sharedLoader: ImageLoader? = null
fun videoLoader(ctx: Context): ImageLoader = sharedLoader
    ?: ImageLoader.Builder(ctx.applicationContext).components { add(VideoFrameDecoder.Factory()) }.crossfade(true).build().also { sharedLoader = it }

/** Gambar kecil video: YouTube/Cloudinary guna imej terus; fail video lain guna bingkai video. */
@Composable
fun Thumb(url: String, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val model: Any? = remember(url) {
        val t = thumbOf(url)
        when {
            t != null -> t
            parseEmbed(url) != null -> null
            else -> ImageRequest.Builder(ctx).data(url).videoFrameMillis(1000).build()
        }
    }
    Box(modifier.background(Brush.linearGradient(listOf(Violet, Lilac)))) {
        if (model != null) AsyncImage(model = model, contentDescription = null, imageLoader = videoLoader(ctx), contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
    }
}

@Composable
fun UriThumb(uri: Uri, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val req = remember(uri) { ImageRequest.Builder(ctx).data(uri).videoFrameMillis(1000).build() }
    AsyncImage(model = req, contentDescription = null, imageLoader = videoLoader(ctx), contentScale = ContentScale.Crop, modifier = modifier)
}

/** Jambatan JS -> Kotlin (dipanggil pada thread WebView, jadi dihantar ke thread utama). */
class EmbedBridge(private val onReady: () -> Unit, private val onError: (String) -> Unit) {
    private val h = Handler(Looper.getMainLooper())
    @JavascriptInterface fun ready() { h.post { onReady() } }
    @JavascriptInterface fun error(code: String) { h.post { onError(code) } }
}

private fun ytErrorText(code: String): String = when (code) {
    "2" -> "Pautan video YouTube tidak sah."
    "5" -> "Ralat pemain HTML5 YouTube."
    "100" -> "Video tidak dijumpai atau bersifat peribadi."
    "101", "150" -> "Pemilik video tidak membenarkan ia dimainkan di luar YouTube."
    "152", "153" -> "YouTube menyekat pemain dalam app ini (ralat $code)."
    else -> "Ralat YouTube ($code)."
}

private fun ytHtml(id: String, origin: String): String = """
<!DOCTYPE html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}#p{position:fixed;left:0;top:0;width:100%;height:100%}</style></head>
<body><div id="p"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>
function onYouTubeIframeAPIReady(){
  new YT.Player('p',{width:'100%',height:'100%',videoId:'$id',
    playerVars:{autoplay:1,mute:1,playsinline:1,rel:0,loop:1,playlist:'$id',modestbranding:1,origin:'$origin'},
    events:{onReady:function(e){e.target.mute();e.target.playVideo();Android.ready();},
            onError:function(e){Android.error(String(e.data));}}});
}
</script></body></html>"""

private fun frameHtml(src: String): String =
    "<!DOCTYPE html><html><head><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">" +
    "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}iframe{position:fixed;left:0;top:0;width:100%;height:100%;border:0}</style></head>" +
    "<body><iframe src=\"${src.replace("&", "&amp;")}\" allow=\"autoplay; encrypted-media; picture-in-picture; fullscreen\" allowfullscreen onload=\"Android.ready()\"></iframe></body></html>"

@SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
private fun buildEmbedHost(c: Context, embed: Embed, mode: Int, onReady: () -> Unit, onProblem: (String, Boolean) -> Unit): FrameLayout {
    val host = FrameLayout(c)
    val web = WebView(c)
    host.addView(web, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    var custom: View? = null
    var customCb: WebChromeClient.CustomViewCallback? = null

    web.settings.javaScriptEnabled = true
    web.settings.domStorageEnabled = true
    web.settings.mediaPlaybackRequiresUserGesture = false
    web.settings.allowFileAccess = false
    web.settings.allowContentAccess = false
    web.setBackgroundColor(android.graphics.Color.BLACK)
    web.addJavascriptInterface(EmbedBridge(onReady) { code ->
        onProblem(if (embed.ytId != null) ytErrorText(code) else "Pemain tidak dapat dimuatkan ($code).",
            embed.ytId != null && (code == "152" || code == "153"))
    }, "Android")

    web.webChromeClient = object : WebChromeClient() {
        override fun onShowCustomView(view: View?, callback: WebChromeClient.CustomViewCallback?) {
            if (view == null) return
            custom = view; customCb = callback
            web.visibility = View.GONE
            host.addView(view, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        override fun onHideCustomView() {
            custom?.let { host.removeView(it) }
            custom = null
            customCb?.onCustomViewHidden(); customCb = null
            web.visibility = View.VISIBLE
        }
    }
    web.webViewClient = object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            val r = request ?: return false
            if (r.isForMainFrame) {
                runCatching { c.startActivity(Intent(Intent.ACTION_VIEW, r.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                return true
            }
            return false
        }
        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
            if (request?.isForMainFrame == true)
                Handler(Looper.getMainLooper()).post { onProblem("Rangkaian gagal (${error?.description ?: "ralat"}).", false) }
        }
        override fun onPageFinished(view: WebView?, url: String?) {
            if (mode == 1) Handler(Looper.getMainLooper()).post { onReady() }
        }
    }
    val id = embed.ytId
    if (mode == 1) {
        // Laluan 2: muat halaman embed terus dengan Referer laman anda (membetulkan ralat 152/153 pada sesetengah peranti)
        web.loadUrl(embed.src, mapOf("Referer" to BuildConfig.WEB_URL + "/"))
    } else {
        val html = if (id != null) ytHtml(id, BuildConfig.WEB_URL) else frameHtml(embed.src)
        web.loadDataWithBaseURL(BuildConfig.WEB_URL + "/", html, "text/html", "utf-8", null)
    }
    return host
}

private fun destroyEmbedHost(host: FrameLayout) {
    for (i in 0 until host.childCount) {
        (host.getChildAt(i) as? WebView)?.let { it.stopLoading(); it.loadUrl("about:blank"); it.destroy() }
    }
    host.removeAllViews()
}

/**
 * Memainkan YouTube/TikTok/Facebook/Instagram dalam suapan.
 * YouTube: laluan 1 = IFrame API; jika ralat 152/153 atau tiada respons, automatik cuba laluan 2 (halaman embed + Referer).
 * Jika kedua-duanya gagal, sebab dipaparkan dan pengguna boleh buka di platform asal.
 */
@Composable
fun EmbedPlayer(embed: Embed, url: String, active: Boolean, modifier: Modifier) {
    val ctx = LocalContext.current
    var ready by remember(url) { mutableStateOf(false) }
    var problem by remember(url) { mutableStateOf<String?>(null) }
    var attempt by remember(url) { mutableIntStateOf(0) }
    LaunchedEffect(active, url, attempt) {
        if (active) {
            delay(15000)
            if (!ready && problem == null) {
                if (attempt == 0 && embed.ytId != null) { attempt = 1 } else problem = "Pemain tidak bertindak balas."
            }
        }
    }
    Box(modifier.background(Color.Black)) {
        if (!active) {
            Thumb(url, Modifier.fillMaxSize())
            Text("▶", color = Color.White, fontSize = 48.sp, modifier = Modifier.align(Alignment.Center))
        } else {
            key(attempt) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        buildEmbedHost(c, embed, attempt, onReady = { ready = true }, onProblem = { msg, retry ->
                            if (retry && attempt == 0) { ready = false; problem = null; attempt = 1 } else problem = msg
                        })
                    },
                    onRelease = { host -> destroyEmbedHost(host) }
                )
            }
            if (!ready && problem == null) {
                Thumb(url, Modifier.fillMaxSize())
                CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
                if (attempt == 1) Text("Mencuba kaedah alternatif...", color = Color.White, fontSize = 11.sp, modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp))
            }
            problem?.let { msg ->
                Column(Modifier.fillMaxSize().background(Color(0xEE000000)).padding(20.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("⚠️ $msg", color = Color.White, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }) { Text("Tonton di ${embed.label}") }
                }
            }
        }
    }
}
