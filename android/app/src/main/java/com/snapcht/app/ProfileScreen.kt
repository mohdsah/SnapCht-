package com.snapcht.app

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(vm: AppVm, userId: String) {
    val isMe = userId == Api.uid()
    var profile by remember(userId) { mutableStateOf<Profile?>(null) }
    var videos by remember(userId) { mutableStateOf<List<Video>>(emptyList()) }
    var likedVideos by remember(userId) { mutableStateOf<List<Video>>(emptyList()) }
    var savedVideos by remember(userId) { mutableStateOf<List<Video>>(emptyList()) }
    var loaded by remember(userId) { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var tick by remember { mutableIntStateOf(0) }
    var tab by remember(userId) { mutableIntStateOf(0) }

    LaunchedEffect(userId, tick) {
        profile = runCatching { Api.profile(userId) }.getOrNull()
        videos = runCatching { Api.userVideos(userId) }.getOrDefault(emptyList())
        loaded = true
    }
    LaunchedEffect(tab, isMe) {
        if (isMe && tab == 1) likedVideos = runCatching { Api.videosByIds(vm.liked.toList()) }.getOrDefault(emptyList())
        if (isMe && tab == 2) savedVideos = runCatching { Api.videosByIds(vm.saved.toList()) }.getOrDefault(emptyList())
    }
    val p = profile
    if (p == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { if (!loaded) CircularProgressIndicator() else Text("Profil tidak dijumpai") }
        return
    }
    val following = userId in vm.following
    val followers = vm.profiles[userId]?.follower_count ?: p.follower_count
    val totalLikes = videos.sumOf { it.likes }
    val shown = when (tab) { 0 -> videos; 1 -> likedVideos; else -> savedVideos }

    LazyVerticalGrid(columns = GridCells.Fixed(3), modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp, start = 6.dp, end = 6.dp)) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
                    .background(Brush.linearGradient(listOf(Violet, Lilac, Color(0xFFFFB020))))) {
                    Box(Modifier.align(Alignment.BottomCenter).offset(y = 46.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background).padding(4.dp)) {
                        Avatar(p.avatar_url, p.shownName, 92.dp)
                    }
                }
                Spacer(Modifier.height(54.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.shownName, fontSize = 21.sp, fontWeight = FontWeight.Bold); BadgeIcon(followers)
                    if (p.role == "admin") Text(" 🛡️")
                }
                Text("@${p.username}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                Spacer(Modifier.height(4.dp)); TierPill(followers)
                if (!p.bio.isNullOrBlank()) Text(p.bio, textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
                if (!p.location.isNullOrBlank()) Text("📍 ${p.location}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatCard(videos.size.toString(), "Video", Modifier.weight(1f))
                    StatCard(formatNum(followers), "Pengikut", Modifier.weight(1f))
                    StatCard(formatNum(totalLikes), "Suka", Modifier.weight(1f))
                }
                Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                    if (isMe) {
                        Button(onClick = { editing = true }, modifier = Modifier.fillMaxWidth()) { Text("✏️ Edit Profil") }
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { vm.checkUpdate(manual = true) }, modifier = Modifier.weight(1f)) { Text("🔄 Kemas kini", fontSize = 13.sp) }
                            OutlinedButton(onClick = { vm.signOut() }, modifier = Modifier.weight(1f)) { Text("Log Keluar", fontSize = 13.sp) }
                        }
                        Text("SnapCht v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 6.dp))
                    } else {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (following) OutlinedButton(onClick = { vm.toggleFollow(userId) }, modifier = Modifier.weight(1f)) { Text("Mengikuti") }
                            else Button(onClick = { vm.toggleFollow(userId) }, modifier = Modifier.weight(1f)) { Text("Ikuti") }
                            OutlinedButton(onClick = { if (vm.requireLogin()) vm.screen = Screen.ChatWith(userId) }, modifier = Modifier.weight(1f)) { Text("💬 Mesej") }
                        }
                    }
                }
                if (isMe) Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("🎞️ Video", "❤️ Disukai", "🔖 Disimpan").forEachIndexed { i, label ->
                        val sel = tab == i
                        Text(label, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                            color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                                .background(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                .clickable { tab = i }.padding(vertical = 10.dp))
                    }
                } else Spacer(Modifier.height(12.dp))
            }
        }
        if (shown.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
            Text(when { tab == 1 -> "Belum ada video disukai."; tab == 2 -> "Belum ada video disimpan."; isMe -> "Anda belum ada video. Tekan ➕ untuk muat naik!"; else -> "Belum ada video." },
                modifier = Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center)
        }
        itemsIndexed(shown) { i, v ->
            Box(Modifier.padding(2.dp).aspectRatio(0.75f).clip(RoundedCornerShape(14.dp)).clickable { vm.openList(shown, i) }) {
                Thumb(v.video_url, Modifier.fillMaxSize())
                platformOf(v.video_url)?.let { Text(it, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x99000000)).padding(horizontal = 6.dp, vertical = 2.dp)) }
                Text("▶ ${formatNum(v.views)}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
            }
        }
    }
    if (editing) EditProfileDialog(vm, p, onClose = { editing = false }, onSaved = { editing = false; vm.reloadMe(); tick++ })
}

@Composable
fun StatCard(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface).padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(label, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun EditProfileDialog(vm: AppVm, p: Profile, onClose: () -> Unit, onSaved: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(p.display_name.orEmpty()) }
    var bio by remember { mutableStateOf(p.bio.orEmpty()) }
    var loc by remember { mutableStateOf(p.location.orEmpty()) }
    var picked by remember { mutableStateOf<Uri?>(null) }
    var busy by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { picked = it }

    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Edit Profil") },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Avatar(picked?.toString() ?: p.avatar_url, name.ifBlank { p.username }, 80.dp)
                TextButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text("📷 Tukar gambar") }
                OutlinedTextField(name, { if (it.length <= 30) name = it }, label = { Text("Nama paparan") }, singleLine = true)
                OutlinedTextField(bio, { if (it.length <= 160) bio = it }, label = { Text("Bio") }, modifier = Modifier.padding(top = 6.dp))
                OutlinedTextField(loc, { if (it.length <= 80) loc = it }, label = { Text("Alamat / Lokasi") }, singleLine = true, modifier = Modifier.padding(top = 6.dp))
            }
        },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                busy = true
                scope.launch {
                    try {
                        var avatar = p.avatar_url
                        picked?.let { avatar = Api.uploadAvatar(ctx, it) }
                        Api.updateProfile(name.trim(), bio.trim(), loc.trim(), avatar)
                        vm.message = "✅ Profil disimpan"; onSaved()
                    } catch (e: Exception) { vm.message = e.message } finally { busy = false }
                }
            }) { Text(if (busy) "Menyimpan..." else "Simpan") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onClose) { Text("Batal") } }
    )
}
