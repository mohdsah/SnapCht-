package com.snapcht.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.view.SurfaceView
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import io.agora.rtc2.ChannelMediaOptions
import io.agora.rtc2.Constants
import io.agora.rtc2.IRtcEngineEventHandler
import io.agora.rtc2.RtcEngine
import io.agora.rtc2.RtcEngineConfig
import io.agora.rtc2.video.VideoCanvas
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.SecureRandom


// ---------------------------------------------------------
// SHARE LIVE
// ---------------------------------------------------------

private fun shareLive(
    context: Context,
    title: String,
    liveId: String
) {
    val text = """
        🔴 Saya sedang LIVE di SnapCht!

        Tajuk: $title
        LIVE ID: $liveId

        Buka SnapCht dan cari LIVE ini.
    """.trimIndent()

    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
    }

    context.startActivity(
        Intent.createChooser(intent, "Kongsi LIVE SnapCht")
    )
}

// ---------------------------------------------------------
// LIVE HUB
// ---------------------------------------------------------

@Composable
fun LiveHubScreen(vm: AppVm) {
    val scope = rememberCoroutineScope()

    var tab by remember { mutableStateOf("live") }
    var lives by remember { mutableStateOf<List<LiveSession>>(emptyList()) }
    var rooms by remember { mutableStateOf<List<VoiceRoom>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var creating by remember { mutableStateOf(false) }
    var showCreate by remember { mutableStateOf(false) }
    var createType by remember { mutableStateOf("live") }
    var title by remember { mutableStateOf("") }

    suspend fun refresh() {
        loading = true
        try {
            lives = Api.activeLives()
            rooms = Api.activeVoiceRooms()
        } catch (e: Exception) {
            vm.message = e.message
        } finally {
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        refresh()
    }

    Column(
        Modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    "SnapCht LIVE",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Siaran langsung dan bilik suara",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            TextButton(
                onClick = { scope.launch { refresh() } }
            ) {
                Text("↻ Segar")
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = tab == "live",
                onClick = { tab = "live" },
                label = { Text("🔴 LIVE") }
            )

            FilterChip(
                selected = tab == "voice",
                onClick = { tab = "voice" },
                label = { Text("🎙 Voice Room") }
            )

            Spacer(Modifier.weight(1f))

            Button(
                onClick = {
                    if (vm.requireLogin()) {
                        createType = tab
                        title = ""
                        showCreate = true
                    }
                }
            ) {
                Text("＋ Cipta")
            }
        }

        if (loading) {
            Box(
                Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (tab == "live") {
            if (lives.isEmpty()) {
                EmptyLiveState(
                    "Belum ada siaran LIVE",
                    "Jadilah orang pertama yang bersiaran."
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(lives, key = { it.id }) { item ->
                        LiveListCard(
                            title = item.title,
                            owner = "@${item.host_username}",
                            tag = "LIVE"
                        ) {
                            vm.screen = Screen.LiveRoom(
                                item.id,
                                item.title,
                                item.channel_name,
                                "live",
                                item.host_user_id == Api.uid()
                            )
                        }
                    }
                }
            }
        } else {
            if (rooms.isEmpty()) {
                EmptyLiveState(
                    "Belum ada Voice Room",
                    "Cipta bilik dan mula berbual."
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(rooms, key = { it.id }) { item ->
                        LiveListCard(
                            title = item.title,
                            owner = "Host @${item.owner_username}",
                            tag = "VOICE"
                        ) {
                            vm.screen = Screen.LiveRoom(
                                item.id,
                                item.title,
                                item.channel_name,
                                "voice",
                                item.owner_user_id == Api.uid()
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = {
                if (!creating) showCreate = false
            },
            title = {
                Text(
                    if (createType == "live") "Mulakan LIVE"
                    else "Cipta Voice Room"
                )
            },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it.take(80) },
                    placeholder = { Text("Apa cerita hari ini?") },
                    singleLine = true,
                    enabled = !creating
                )
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank() && !creating,
                    onClick = {
                        if (creating) return@Button

                        creating = true

                        scope.launch {
                            try {
                                val username =
                                    vm.me?.username?.ifBlank { "Pengguna" }
                                        ?: "Pengguna"

                                if (createType == "live") {
                                    val v = Api.createLive(
                                        title.trim(),
                                        username
                                    )

                                    vm.screen = Screen.LiveRoom(
                                        v.id,
                                        v.title,
                                        v.channel_name,
                                        "live",
                                        true
                                    )
                                } else {
                                    val v = Api.createVoiceRoom(
                                        title.trim(),
                                        username
                                    )

                                    vm.screen = Screen.LiveRoom(
                                        v.id,
                                        v.title,
                                        v.channel_name,
                                        "voice",
                                        true
                                    )
                                }

                                showCreate = false
                            } catch (e: Exception) {
                                vm.message = e.message
                            } finally {
                                creating = false
                            }
                        }
                    }
                ) {
                    if (creating) {
                        CircularProgressIndicator(
                            Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Text("Teruskan")
                    }
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !creating,
                    onClick = { showCreate = false }
                ) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun EmptyLiveState(
    title: String,
    detail: String
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 56.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text("📡", style = MaterialTheme.typography.displayMedium)
        Text(title, fontWeight = FontWeight.Bold)
        Text(
            detail,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LiveListCard(
    title: String,
    owner: String,
    tag: String,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp)
    ) {
        Row(
            Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .background(
                        if (tag == "LIVE") Color(0xFFE53935) else Violet,
                        RoundedCornerShape(14.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    if (tag == "LIVE") "▶" else "🎙",
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )
            }

            Column(Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.Bold)
                Text(
                    owner,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            AssistChip(
                onClick = onClick,
                label = { Text(tag) }
            )
        }
    }
}

// ---------------------------------------------------------
// LIVE ROOM
// ---------------------------------------------------------

@Composable
fun LiveRoomScreen(
    vm: AppVm,
    room: Screen.LiveRoom
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isVideo = room.type == "live"

    val permissions = remember(room.id) {
        if (isVideo && room.isHost) {
            arrayOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.CAMERA
            )
        } else if (!isVideo) {
            arrayOf(Manifest.permission.RECORD_AUDIO)
        } else {
            emptyArray()
        }
    }

    var permissionOk by remember(room.id) {
        mutableStateOf(
            permissions.all {
                ContextCompat.checkSelfPermission(
                    context,
                    it
                ) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    var permissionRequested by remember(room.id) {
        mutableStateOf(false)
    }

    val permissionLauncher =
        rememberLauncherForActivityResult(
            ActivityResultContracts.RequestMultiplePermissions()
        ) { result ->
            permissionOk = permissions.all {
                result[it] == true ||
                    ContextCompat.checkSelfPermission(
                        context,
                        it
                    ) == PackageManager.PERMISSION_GRANTED
            }

            if (!permissionOk) {
                vm.message =
                    "Kebenaran kamera/mikrofon diperlukan untuk fungsi ini"
            }
        }

    LaunchedEffect(room.id) {
        if (
            permissions.isNotEmpty() &&
            !permissionOk &&
            !permissionRequested
        ) {
            permissionRequested = true
            permissionLauncher.launch(permissions)
        }
    }

    var joining by remember(room.id) { mutableStateOf(true) }
    var joined by remember(room.id) { mutableStateOf(false) }
    var error by remember(room.id) { mutableStateOf<String?>(null) }

    var muted by remember(room.id) {
        mutableStateOf(room.type == "voice")
    }

    var cameraOn by remember(room.id) {
        mutableStateOf(true)
    }

    var remoteUid by remember(room.id) {
        mutableIntStateOf(0)
    }

    var messages by remember(room.id) {
        mutableStateOf<List<LiveChatMessage>>(emptyList())
    }

    var chatText by remember(room.id) {
        mutableStateOf("")
    }

    // LIVE STATS
    var viewerCount by remember(room.id) {
        mutableLongStateOf(0L)
    }

    var likeCount by remember(room.id) {
        mutableLongStateOf(0L)
    }

    var likedByMe by remember(room.id) {
        mutableStateOf(false)
    }

    var liking by remember(room.id) {
        mutableStateOf(false)
    }

    var showReport by remember(room.id) {
        mutableStateOf(false)
    }

    val localSurface = remember(room.id) {
        SurfaceView(context).apply { setZOrderMediaOverlay(true) }
    }

    val remoteSurface = remember(room.id) {
        SurfaceView(context)
    }

    var engine by remember(room.id) {
        mutableStateOf<RtcEngine?>(null)
    }

    val engineForDispose by rememberUpdatedState(engine)

    // Elak dua kali proses keluar
    var leaving by remember(room.id) {
        mutableStateOf(false)
    }

    fun cleanupRtc() {
        val rtc = engine
        engine = null

        if (rtc != null) {
            runCatching {
                rtc.leaveChannel()
            }

            runCatching {
                RtcEngine.destroy()
            }
        }
    }

    suspend fun leaveRoom() {
        if (leaving) return
        leaving = true

        cleanupRtc()

        try {
            if (isVideo && !room.isHost) {
                runCatching {
                    Api.leaveLiveViewer(room.id)
                }
            }

            if (room.isHost) {
                if (isVideo) {
                    runCatching {
                        Api.finishLive(room.id)
                    }
                } else {
                    runCatching {
                        Api.finishVoiceRoom(room.id)
                    }
                }
            }
        } finally {
            vm.screen = Screen.LiveHub
        }
    }

    BackHandler {
    
        scope.launch {
            leaveRoom()
        }
    }

    // -----------------------------------------------------
    // AGORA CONNECTION
    // -----------------------------------------------------

    LaunchedEffect(
        room.id,
        permissionOk,
        permissionRequested
    ) {
        if (permissions.isNotEmpty() && !permissionOk) {
            joining = false
            error = "Benarkan kamera dan mikrofon untuk meneruskan."
            return@LaunchedEffect
        }

        if (joined || engine != null) {
            return@LaunchedEffect
        }

        joining = true
        error = null

        try {
            val uid = SecureRandom().nextInt(Int.MAX_VALUE - 1) + 1

           val info = Api.agoraJoinToken(
    if (isVideo) "live" else "voice",
    room.id,
    uid
)

            val handler = object : IRtcEngineEventHandler() {

                override fun onJoinChannelSuccess(
                    channel: String?,
                    uid: Int,
                    elapsed: Int
                ) {
                    joined = true
                    joining = false
                    error = null
                }

                override fun onUserJoined(
                    uid: Int,
                    elapsed: Int
                ) {
                    remoteUid = uid
                }

                override fun onUserOffline(
                    uid: Int,
                    reason: Int
                ) {
                    if (remoteUid == uid) {
                        remoteUid = 0
                    }
                }

                override fun onTokenPrivilegeWillExpire(
                    token: String?
                ) {
                    scope.launch {
                        runCatching {
                            val renewed = Api.agoraJoinToken(
                                if (isVideo) "live" else "voice",
                                room.id,
                                uid
                            )

                            engine?.renewToken(renewed.token)
                        }.onFailure {
                            error =
                                "Token LIVE gagal diperbaharui: ${it.message}"
                        }
                    }
                }

                override fun onError(err: Int) {
                    error = "Agora error: $err"
                    joining = false
                    joined = false
                }
            }

            val config = RtcEngineConfig().apply {
                mContext = context.applicationContext
                mAppId = info.appId
                mEventHandler = handler
            }

            val rtc = RtcEngine.create(config)
            engine = rtc

            rtc.setChannelProfile(
                Constants.CHANNEL_PROFILE_LIVE_BROADCASTING
            )

            val role =
                if (room.isHost || !isVideo) {
                    Constants.CLIENT_ROLE_BROADCASTER
                } else {
                    Constants.CLIENT_ROLE_AUDIENCE
                }

            rtc.setClientRole(role)
            rtc.enableAudio()

            if (isVideo) {
                rtc.enableVideo()

                if (room.isHost) {
                    rtc.setupLocalVideo(
                        VideoCanvas(
                            localSurface,
                            Constants.RENDER_MODE_HIDDEN,
                            uid
                        )
                    )

                    rtc.startPreview()
                }
            }

            val options = ChannelMediaOptions().apply {
                channelProfile =
                    Constants.CHANNEL_PROFILE_LIVE_BROADCASTING

                clientRoleType = role

                publishMicrophoneTrack =
                    room.isHost && isVideo

                publishCameraTrack =
                    isVideo && room.isHost

                autoSubscribeAudio = true
                autoSubscribeVideo = isVideo && !room.isHost
            }

            rtc.setEnableSpeakerphone(true)

            rtc.joinChannel(
                info.token,
                room.channel,
                uid,
                options
            )

            if (!isVideo) {
                rtc.muteLocalAudioStream(true)
            }

        } catch (e: Exception) {
            cleanupRtc()
            error = e.message ?: "Tidak dapat menyertai bilik"
            joining = false
            joined = false
        }
    }

    // -----------------------------------------------------
    // REMOTE VIDEO
    // -----------------------------------------------------

    LaunchedEffect(room.id, remoteUid) {
        if (
            isVideo &&
            !room.isHost &&
            remoteUid != 0
        ) {
            delay(200)

            runCatching {
                engine?.setupRemoteVideo(
                    VideoCanvas(
                        remoteSurface,
                        Constants.RENDER_MODE_HIDDEN,
                        remoteUid
                    )
                )
            }
        }
    }

    // -----------------------------------------------------
    // LIVE STATS + VIEWER HEARTBEAT
    // -----------------------------------------------------

    LaunchedEffect(room.id, joined, isVideo) {
        if (!isVideo || !joined) {
            return@LaunchedEffect
        }

        var heartbeatCounter = 0

        while (true) {
            try {
                // Penonton sahaja masuk rekod viewer.
                // Hos tidak dikira sebagai penonton.
                if (!room.isHost && heartbeatCounter % 3 == 0) {
                    Api.liveHeartbeat(room.id)
                }

                val stats = Api.liveStats(room.id)

                viewerCount = stats.viewer_count
                likeCount = stats.like_count
                likedByMe = stats.liked_by_me

            } catch (e: Exception) {
                // Jangan hentikan LIVE jika statistik gagal dimuat.
                error = e.message
            }

            heartbeatCounter++
            delay(5000)
        }
    }

    // -----------------------------------------------------
    // LIVE CHAT
    // -----------------------------------------------------

    LaunchedEffect(room.id, joined) {
        if (joined && isVideo) {
            while (true) {
                try {
                    messages = Api.liveMessages(room.id).reversed()
                        .takeLast(200)
                } catch (_: Exception) {
                    // Chat akan cuba semula pada pusingan seterusnya.
                }

                delay(3500)
            }
        }
    }

    // -----------------------------------------------------
    // DEGUPAN HOS: server menyembunyikan sesi yang senyap > 2 minit
    // -----------------------------------------------------

    LaunchedEffect(room.id, joined) {
        if (joined && room.isHost) {
            while (true) {
                delay(30000)
                runCatching { Api.touchSession(isVideo, room.id) }
            }
        }
    }

    // -----------------------------------------------------
    // CLEANUP WHEN SCREEN DISPOSED
    // -----------------------------------------------------

    DisposableEffect(room.id) {
        onDispose {
            val rtc = engineForDispose

            if (rtc != null) {
                runCatching {
                    rtc.leaveChannel()
                }

                runCatching {
                    RtcEngine.destroy()
                }
            }

            // Jika penonton keluar melalui navigasi lain,
            // rekod akan tamat sendiri selepas 45 saat.
        }
    }

    // -----------------------------------------------------
    // UI
    // -----------------------------------------------------

    Column(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF100E18))
    ) {

        // HEADER
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    room.title,
                    color = Color.White,
                    fontWeight = FontWeight.Bold
                )

                Text(
                    if (isVideo) {
                        "🔴 LIVE · ${if (room.isHost) "Anda hos" else "Penonton"}"
                    } else {
                        "🎙 VOICE ROOM · ${if (room.isHost) "Host" else "Peserta"}"
                    },
                    color = Color.LightGray,
                    style = MaterialTheme.typography.labelSmall
                )
            }

            if (isVideo) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                   Text(
    "👁",
    color = Color.White
)

                    Text(
                        viewerCount.toString(),
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(Modifier.width(8.dp))

                IconButton(
                    onClick = {
                        shareLive(
                            context,
                            room.title,
                            room.id
                        )
                    }
                ) {
                   Text(
    "↗",
    color = Color.White
)
                }
            }

            if (isVideo && !room.isHost) {
                TextButton(onClick = { showReport = true }) {
                    Text("🚩", color = Color.White)
                }
            }

            TextButton(
                onClick = {
                    scope.launch {
                        leaveRoom()
                    }
                },
                enabled = !leaving
            ) {
                Text(
                    if (room.isHost) "Tamat" else "Keluar",
                    color = Color.White
                )
            }
        }

        // -------------------------------------------------
        // VIDEO LIVE
        // -------------------------------------------------

        if (isVideo) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.Black)
            ) {
                if (room.isHost) {
                    AndroidView(
                        factory = { (localSurface.parent as? ViewGroup)?.removeView(localSurface); localSurface },
                        modifier = Modifier.fillMaxSize()
                    )

                    if (!cameraOn) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                .background(Color(0xFF171717)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Kamera dimatikan",
                                color = Color.White
                            )
                        }
                    }

                } else if (remoteUid != 0) {
                    AndroidView(
                        factory = { (remoteSurface.parent as? ViewGroup)?.removeView(remoteSurface); remoteSurface },
                        modifier = Modifier.fillMaxSize()
                    )

                } else {
                    Box(
                        Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "Menunggu hos memulakan video…",
                            color = Color.White
                        )
                    }
                }

                if (joining) {
                    CircularProgressIndicator(
                        Modifier.align(Alignment.Center),
                        color = Color.White
                    )
                }

                // Status LIVE
                Row(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = Color(0xFFE53935),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            "● LIVE",
                            color = Color.White,
                            modifier = Modifier.padding(
                                horizontal = 10.dp,
                                vertical = 5.dp
                            ),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Surface(
                        color = Color(0x99000000),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            "👁 $viewerCount",
                            color = Color.White,
                            modifier = Modifier.padding(
                                horizontal = 10.dp,
                                vertical = 5.dp
                            )
                        )
                    }
                }
            }

            // LIKE + SHARE BAR
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF191622))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        if (!liking) {
                            scope.launch {
                                liking = true

                                try {
                                    likedByMe =
                                        Api.toggleLiveLike(room.id)

                                    val stats =
                                        Api.liveStats(room.id)

                                    likeCount = stats.like_count
                                    viewerCount = stats.viewer_count
                                    likedByMe = stats.liked_by_me

                                } catch (e: Exception) {
                                    vm.message = e.message
                                } finally {
                                    liking = false
                                }
                            }
                        }
                    },
                    enabled = joined && !liking,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor =
                            if (likedByMe) Color(0xFFB71C1C)
                            else Color(0xFF34283D)
                    )
                ) {
                    Text(
                        "${if (likedByMe) "❤️" else "🤍"} $likeCount"
                    )
                }

                OutlinedButton(
                    onClick = {
                        shareLive(
                            context,
                            room.title,
                            room.id
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text("↗ Kongsi")
                }
            }

            // HOST CAMERA CONTROLS
            if (room.isHost) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF191622))
                        .padding(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            cameraOn = !cameraOn
                            engine?.muteLocalVideoStream(!cameraOn)
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            if (cameraOn) "📷 Kamera ON"
                            else "🚫 Kamera OFF"
                        )
                    }

                    Button(
                        onClick = {
                            engine?.switchCamera()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("⇄ Tukar Kamera")
                    }
                }
            }

        } else {

            // VOICE ROOM
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color(0xFF211B3D)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "🎙",
                        style = MaterialTheme.typography.displayLarge
                    )

                    Text(
                        if (joined) {
                            "Anda sudah berada dalam Voice Room"
                        } else {
                            "Menyambung ke Voice Room…"
                        },
                        color = Color.White
                    )

                    Text(
                        "Pastikan mikrofon anda dibenarkan",
                        color = Color.LightGray,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Button(
                    onClick = {
                        muted = !muted
                        engine?.muteLocalAudioStream(muted)
                        engine?.updateChannelMediaOptions(
                            ChannelMediaOptions().apply { publishMicrophoneTrack = !muted }
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = joined
                ) {
                    Text(
                        if (muted) "🔇 Mikrofon OFF"
                        else "🎙 Mikrofon ON"
                    )
                }
            }
        }

        // ERROR
        error?.let {
            Text(
                it,
                color = Color(0xFFFF8A80),
                modifier = Modifier.padding(12.dp)
            )
        }

        // -------------------------------------------------
        // LIVE CHAT
        // -------------------------------------------------

        if (isVideo) {
            Text(
                "Live chat",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(
                    horizontal = 14.dp,
                    vertical = 8.dp
                )
            )

            LazyColumn(
                Modifier
                    .weight(0.55f)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
            ) {
                items(
                    messages,
                    key = { it.id }
                ) { m ->
                    Text(
                        "${m.username}: ${m.message}",
                        color = Color.White,
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = chatText,
                    onValueChange = {
                        chatText = it.take(300)
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = {
                        Text("Tulis komen…")
                    },
                    singleLine = true,
                    enabled = joined
                )

                TextButton(
                    enabled = joined && chatText.isNotBlank(),
                    onClick = {
                        val text = chatText.trim()

                        if (text.isNotEmpty()) {
                            scope.launch {
                                try {
                                    Api.sendLiveMessage(
                                        room.id,
                                        vm.me?.username?.ifBlank {
                                            "Pengguna"
                                        } ?: "Pengguna",
                                        text
                                    )

                                    chatText = ""

                                    messages =
                                        Api.liveMessages(room.id)
                                            .reversed()
                                            .takeLast(200)

                                } catch (e: Exception) {
                                    vm.message = e.message
                                }
                            }
                        }
                    }
                ) {
                    Text("Hantar")
                }
            }
        }
    }

    if (showReport) LiveReportDialog(room.id, vm) { showReport = false }
}

@Composable
private fun LiveReportDialog(liveId: String, vm: AppVm, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = {},
        dismissButton = { TextButton(onClick = onClose) { Text("Batal") } },
        title = { Text("🚩 Laporkan siaran") },
        text = {
            Column {
                listOf("Kandungan tidak sesuai", "Keganasan", "Penipuan", "Spam", "Lain-lain").forEach { reason ->
                    TextButton(
                        onClick = {
                            scope.launch {
                                try {
                                    Api.reportLive(liveId, reason)
                                    vm.message = "✅ Laporan dihantar"
                                } catch (e: Exception) {
                                    vm.message = e.message
                                }
                            }
                            onClose()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(reason) }
                }
            }
        }
    )
}
