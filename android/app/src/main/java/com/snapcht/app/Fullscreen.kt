package com.snapcht.app

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView

/** Skrin penuh: video biasa guna pemain dengan kawalan (jeda, seek); pautan YouTube dll. guna pemain embed. */
@Composable
fun FullscreenViewer(url: String, embed: Embed?, onClose: () -> Unit) {
    val activity = LocalContext.current as? Activity
    var landscape by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED } }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            if (embed != null) EmbedPlayer(embed, url, true, Modifier.fillMaxSize())
            else FullPlayer(url, Modifier.fillMaxSize())
            Row(Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("⟳", color = Color.White, fontSize = 20.sp,
                    modifier = Modifier.clip(CircleShape).background(Color(0x99000000)).clickable {
                        landscape = !landscape
                        activity?.requestedOrientation = if (landscape) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }.padding(horizontal = 14.dp, vertical = 8.dp))
                Text("✕", color = Color.White, fontSize = 20.sp,
                    modifier = Modifier.clip(CircleShape).background(Color(0x99000000)).clickable { onClose() }.padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}

@Composable
fun FullPlayer(url: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val player = remember(url) {
        ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(url)); repeatMode = Player.REPEAT_MODE_ONE; playWhenReady = true; prepare() }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    AndroidView(factory = { c -> PlayerView(c).apply { this.player = player; useController = true } }, modifier = modifier)
}
