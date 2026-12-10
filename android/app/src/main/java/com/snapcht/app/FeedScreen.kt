package com.snapcht.app

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun FeedScreen(vm: AppVm) {
    var searching by remember { mutableStateOf(vm.feedQuery.isNotEmpty()) }
    var q by remember { mutableStateOf(vm.feedQuery) }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Row {
                Text("Snap", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                Text("Cht", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.weight(1f))
            Text("🔍", fontSize = 20.sp, modifier = Modifier.clip(CircleShape).clickable {
                searching = !searching
                if (!searching && vm.feedQuery.isNotEmpty()) { q = ""; vm.search("") }
            }.padding(8.dp))
            Spacer(Modifier.width(4.dp))
            FeedTabs(vm)
        }
        if (searching) OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true, placeholder = { Text("Cari video atau #hashtag") },
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { vm.search(q) }),
            trailingIcon = { if (q.isNotEmpty()) Text("✕", modifier = Modifier.clickable { q = ""; vm.search("") }.padding(12.dp)) }
        )
        key(vm.feedVersion) {
            when {
                vm.loading && vm.videos.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
                vm.videos.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                    Text(when {
                        vm.feedQuery.isNotEmpty() -> "🔍 Tiada hasil untuk \"${vm.feedQuery}\"."
                        vm.feedKind == "following" -> "👥 Ikuti kreator untuk lihat video mereka di sini."
                        else -> "🎞️ Tiada video lagi."
                    }, modifier = Modifier.padding(24.dp))
                }
                else -> FeedPager(vm)
            }
        }
    }
}

@Composable
fun FeedTabs(vm: AppVm) {
    val tabs = listOf("foryou" to "Untuk Anda", "trending" to "Hangat", "following" to "Ikutan")
    Row(Modifier.clip(RoundedCornerShape(30.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(3.dp)) {
        tabs.forEach { (k, label) ->
            val sel = vm.feedKind == k
            Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clip(RoundedCornerShape(30.dp))
                    .background(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent)
                    .clickable { if (k != "following" || vm.requireLogin()) vm.loadFeed(k) }
                    .padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FeedPager(vm: AppVm) {
    val pager = rememberPagerState(initialPage = vm.startIndex.coerceIn(0, vm.videos.lastIndex)) { vm.videos.size }
    LaunchedEffect(pager.currentPage) { if (pager.currentPage >= vm.videos.size - 3) vm.loadMore() }
    VerticalPager(state = pager, modifier = Modifier.fillMaxSize()) { page ->
        val v = vm.videos.getOrNull(page)
        if (v != null) VideoCard(vm, v, active = pager.currentPage == page)
    }
}

@Composable
fun VideoCard(vm: AppVm, v: Video, active: Boolean) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val p = vm.profiles[v.user_id]
    val isMe = v.user_id == Api.uid()
    val embed = remember(v.video_url) { parseEmbed(v.video_url) }
    var showComments by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    var fullscreen by remember { mutableStateOf(false) }
    var burst by remember { mutableStateOf(false) }
    var burstTick by remember { mutableIntStateOf(0) }
    val playing = active && !fullscreen

    LaunchedEffect(active, v.id) { if (active && vm.loggedIn) { delay(3000); vm.trackView(v.id) } }
    LaunchedEffect(burstTick) { if (burstTick > 0) { burst = true; delay(700); burst = false } }

    Card(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp), shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(4.dp)) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f).clickable { vm.screen = Screen.ProfileOf(v.user_id) }, verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p?.avatar_url, p?.shownName ?: v.username, 42.dp)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p?.shownName ?: v.username, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            BadgeIcon(p?.follower_count ?: 0)
                        }
                        Text("@${p?.username ?: v.username}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (!isMe) {
                    val f = v.user_id in vm.following
                    if (f) OutlinedButton(onClick = { vm.toggleFollow(v.user_id) }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Mengikuti", fontSize = 12.sp) }
                    else Button(onClick = { vm.toggleFollow(v.user_id) }, contentPadding = PaddingValues(horizontal = 14.dp)) { Text("Ikuti", fontSize = 12.sp) }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp).then(if (embed == null) Modifier.clip(RoundedCornerShape(22.dp)) else Modifier).background(Color.Black)) {
                if (embed != null) {
                    EmbedPlayer(embed, v.video_url, playing, Modifier.fillMaxSize())
                    Text("↗ ${embed.label}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(20.dp)).background(Color(0x99000000))
                            .clickable { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(v.video_url))) }.padding(horizontal = 10.dp, vertical = 6.dp))
                    Text("⛶", color = Color.White, fontSize = 18.sp,
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).clip(CircleShape).background(Color(0x99000000)).clickable { fullscreen = true }.padding(horizontal = 12.dp, vertical = 6.dp))
                } else {
                    VideoPlayer(v.video_url, playing, vm.muted, Modifier.fillMaxSize(),
                        onTap = { fullscreen = true },
                        onDoubleTap = {
                            if (v.id !in vm.liked) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.toggleLike(v) }
                            burstTick++
                        })
                    Text(if (vm.muted) "🔇" else "🔊",
                        modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).clip(CircleShape).background(Color(0x99000000)).clickable { vm.muted = !vm.muted }.padding(10.dp),
                        color = Color.White)
                    Text("⛶ Tekan untuk skrin penuh", color = Color.White, fontSize = 11.sp,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x66000000)).padding(horizontal = 10.dp, vertical = 4.dp))
                }
                if (burst) Text("❤️", fontSize = 96.sp, modifier = Modifier.align(Alignment.Center))
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                ActionBtn(if (v.id in vm.liked) "❤️" else "🤍", formatNum(v.likes), highlight = v.id in vm.liked) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress); vm.toggleLike(v)
                }
                ActionBtn("💬", "") { showComments = true }
                ActionBtn("↗️", "") {
                    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, "${BuildConfig.WEB_URL}/index.html?video=${v.id}") }
                    ctx.startActivity(Intent.createChooser(send, "Kongsi video"))
                }
                ActionBtn("🔖", "", highlight = v.id in vm.saved) { vm.toggleSave(v) }
                Box {
                    ActionBtn("⋯", "") { showMenu = true }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(text = { Text("🚩 Laporkan") }, onClick = { showMenu = false; if (vm.requireLogin()) showReport = true })
                        if (!isMe) DropdownMenuItem(text = { Text("💬 Mesej") }, onClick = { showMenu = false; if (vm.requireLogin()) vm.screen = Screen.ChatWith(v.user_id) })
                        if (isMe || vm.me?.role == "admin")
                            DropdownMenuItem(text = { Text("🗑️ Padam") }, onClick = { showMenu = false; vm.deleteVideo(v) })
                    }
                }
            }
            Text(v.description.orEmpty(), modifier = Modifier.padding(horizontal = 16.dp), maxLines = 3, overflow = TextOverflow.Ellipsis)
            Text("👁️ ${formatNum(v.views)} tontonan", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 4.dp, bottom = 12.dp))
        }
    }
    if (fullscreen) FullscreenViewer(v.video_url, embed) { fullscreen = false }
    if (showComments) CommentsSheet(vm, v.id) { showComments = false }
    if (showReport) ReportDialog(vm, v.id) { showReport = false }
}

@Composable
fun ActionBtn(icon: String, label: String, highlight: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.clip(RoundedCornerShape(22.dp))
        .background(if (highlight) Color(0x22FF3B5C) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
        .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(icon, fontSize = 20.sp)
        if (label.isNotEmpty()) { Spacer(Modifier.width(6.dp)); Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
    }
}

@Composable
fun VideoPlayer(url: String, play: Boolean, muted: Boolean, modifier: Modifier, onTap: () -> Unit = {}, onDoubleTap: () -> Unit = {}) {
    val ctx = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(url)); repeatMode = Player.REPEAT_MODE_ONE; prepare() }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(play, muted) { player.volume = if (muted) 0f else 1f; player.playWhenReady = play }
    AndroidView(
        factory = { c -> PlayerView(c).apply { this.player = player; useController = false } },
        modifier = modifier.pointerInput(Unit) { detectTapGestures(onTap = { onTap() }, onDoubleTap = { onDoubleTap() }) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(vm: AppVm, videoId: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<Comment>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(videoId) { list = runCatching { Api.comments(videoId) }.getOrDefault(emptyList()) }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(16.dp).navigationBarsPadding().imePadding()) {
            Text("💬 Komen", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            if (list.isEmpty()) Text("Tiada komen lagi. Jadilah yang pertama!", modifier = Modifier.padding(vertical = 16.dp))
            LazyColumn(Modifier.heightIn(max = 320.dp).padding(vertical = 8.dp)) {
                items(list, key = { it.id }) { c ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text("@${c.username}", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                        Text(c.comment_text)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(value = text, onValueChange = { if (it.length <= 500) text = it }, modifier = Modifier.weight(1f), placeholder = { Text("Tulis komen...") })
                Spacer(Modifier.width(8.dp))
                Button(enabled = !busy && text.isNotBlank(), onClick = {
                    if (!vm.requireLogin()) { onDismiss() } else {
                        busy = true
                        scope.launch {
                            try { Api.addComment(videoId, vm.me?.username ?: "pengguna", text.trim()); text = ""; list = Api.comments(videoId) }
                            catch (e: Exception) { vm.message = e.message } finally { busy = false }
                        }
                    }
                }) { Text("Hantar") }
            }
        }
    }
}

@Composable
fun ReportDialog(vm: AppVm, videoId: String, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onClose, confirmButton = {}, dismissButton = { TextButton(onClick = onClose) { Text("Batal") } },
        title = { Text("🚩 Laporkan video") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                listOf("Spam", "Kandungan Tidak Sesuai", "Keganasan", "Penipuan", "Hak Cipta").forEach { reason ->
                    TextButton(onClick = {
                        scope.launch { try { Api.report(videoId, reason); vm.message = "✅ Laporan dihantar" } catch (e: Exception) { vm.message = e.message } }
                        onClose()
                    }, modifier = Modifier.fillMaxWidth()) { Text(reason) }
                }
            }
        }
    )
}
