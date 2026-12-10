package com.snapcht.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ChatListScreen(vm: AppVm) {
    var convos by remember { mutableStateOf<List<Convo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var picking by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        while (true) {
            val r = runCatching { Api.conversations() }.getOrNull()
            if (r != null) { convos = r; vm.ensureProfiles(r.map { it.partner }) }
            loading = false
            delay(5000)
        }
    }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("💬 Mesej", fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Button(onClick = { picking = true }) { Text("➕ Baharu") }
        }
        when {
            loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
            convos.isEmpty() -> Box(Modifier.fillMaxSize(), Alignment.Center) {
                Text("Belum ada mesej. Tekan ➕ Baharu untuk mulakan perbualan.", modifier = Modifier.padding(24.dp))
            }
            else -> LazyColumn(Modifier.fillMaxSize()) {
                items(convos, key = { it.partner }) { c ->
                    val p = vm.profiles[c.partner]
                    Row(Modifier.fillMaxWidth().clickable { vm.screen = Screen.ChatWith(c.partner) }.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Avatar(p?.avatar_url, p?.shownName ?: "?", 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(p?.shownName ?: "Pengguna", fontWeight = FontWeight.Bold)
                            Text((if (c.mine) "Anda: " else "") + c.last, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
    if (picking) NewChatDialog(vm) { picking = false }
}

@Composable
fun NewChatDialog(vm: AppVm, onClose: () -> Unit) {
    var users by remember { mutableStateOf<List<Profile>>(emptyList()) }
    var q by remember { mutableStateOf("") }
    LaunchedEffect(Unit) { users = runCatching { Api.allProfiles() }.getOrDefault(emptyList()) }
    val shown = users.filter { q.isBlank() || it.shownName.contains(q, true) || it.username.contains(q, true) }
    AlertDialog(
        onDismissRequest = onClose, confirmButton = {}, dismissButton = { TextButton(onClick = onClose) { Text("Batal") } },
        title = { Text("Mesej baharu") },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Cari pengguna...") }, modifier = Modifier.fillMaxWidth())
                LazyColumn(Modifier.heightIn(max = 340.dp).padding(top = 8.dp)) {
                    items(shown, key = { it.id }) { u ->
                        Row(Modifier.fillMaxWidth().clickable { onClose(); vm.screen = Screen.ChatWith(u.id) }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Avatar(u.avatar_url, u.shownName, 38.dp)
                            Spacer(Modifier.width(10.dp))
                            Column { Text(u.shownName, fontWeight = FontWeight.SemiBold); Text("@${u.username}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                }
            }
        }
    )
}

@Composable
fun ChatThreadScreen(vm: AppVm, otherId: String) {
    val scope = rememberCoroutineScope()
    val me = Api.uid()
    val other = vm.profiles[otherId]
    var msgs by remember { mutableStateOf<List<Msg>>(emptyList()) }
    var text by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    LaunchedEffect(otherId) { vm.ensureProfiles(listOf(otherId)) }
    LaunchedEffect(otherId) {
        while (true) {
            val n = runCatching { Api.thread(otherId) }.getOrNull()
            if (n != null && n.size != msgs.size) msgs = n
            delay(3000)
        }
    }
    LaunchedEffect(msgs.size) { if (msgs.isNotEmpty()) listState.animateScrollToItem(msgs.lastIndex) }

    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("←", fontSize = 24.sp, modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable { vm.screen = Screen.Chat }.padding(horizontal = 12.dp, vertical = 6.dp))
            Avatar(other?.avatar_url, other?.shownName ?: "?", 40.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(other?.shownName ?: "Pengguna", fontWeight = FontWeight.Bold)
                if (other != null) Text("@${other.username}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp), state = listState, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (msgs.isEmpty()) item { Text("Tiada mesej. Mulakan perbualan!", modifier = Modifier.padding(24.dp)) }
            items(msgs, key = { it.id }) { m ->
                val mine = m.from_user == me
                Row(Modifier.fillMaxWidth(), horizontalArrangement = if (mine) Arrangement.End else Arrangement.Start) {
                    Text(m.message, color = if (mine) Color.White else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.widthIn(max = 280.dp).clip(RoundedCornerShape(18.dp))
                            .background(if (mine) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                            .padding(horizontal = 14.dp, vertical = 9.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(text, { if (it.length <= 1000) text = it }, modifier = Modifier.weight(1f), placeholder = { Text("Tulis mesej...") }, maxLines = 4)
            Spacer(Modifier.width(8.dp))
            Button(enabled = !busy && text.isNotBlank(), onClick = {
                val t = text.trim(); busy = true
                scope.launch {
                    try { Api.sendMessage(otherId, t); text = ""; msgs = Api.thread(otherId) }
                    catch (e: Exception) { vm.message = e.message } finally { busy = false }
                }
            }) { Text("Hantar") }
        }
    }
}
