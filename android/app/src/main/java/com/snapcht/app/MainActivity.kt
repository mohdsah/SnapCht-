package com.snapcht.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { SnapChtTheme { App() } }
    }
}

@Composable
fun SnapChtTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme())
        darkColorScheme(primary = Violet, secondary = Color(0xFFFFB020), background = Color(0xFF0F0D24), surface = Color(0xFF1A1740))
    else lightColorScheme(primary = Violet, secondary = Color(0xFFFFB020), background = Color(0xFFF5F3FF), surface = Color.White)
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun App(vm: AppVm = viewModel()) {
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(vm.message) { vm.message?.let { snack.showSnackbar(it); vm.message = null } }
    BackHandler(enabled = vm.screen != Screen.Feed) { vm.screen = when (vm.screen) { is Screen.ChatWith -> Screen.Chat; is Screen.LiveRoom -> Screen.LiveHub; else -> Screen.Feed } }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snack) },
        bottomBar = { if (vm.screen != Screen.Auth && vm.screen !is Screen.ChatWith && vm.screen !is Screen.LiveRoom) NavBar(vm) }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (val s = vm.screen) {
                Screen.Feed -> FeedScreen(vm)
                Screen.Auth -> AuthScreen(vm)
                Screen.Upload -> UploadScreen(vm)
                Screen.LiveHub -> LiveHubScreen(vm)
                is Screen.LiveRoom -> LiveRoomScreen(vm, s)
                Screen.Chat -> ChatListScreen(vm)
                is Screen.ChatWith -> ChatThreadScreen(vm, s.id)
                is Screen.ProfileOf -> ProfileScreen(vm, s.id)
            }
        }
    }
    vm.update?.let { UpdateDialog(vm, it) }
}

@Composable
fun NavBar(vm: AppVm) {
    val s = vm.screen
    NavigationBar {
        NavigationBarItem(selected = s == Screen.Feed, onClick = { vm.screen = Screen.Feed }, icon = { Text("🏠") }, label = { Text("Utama") })
        NavigationBarItem(selected = s == Screen.Upload, onClick = { if (vm.requireLogin()) vm.screen = Screen.Upload }, icon = { Text("➕") }, label = { Text("Muat Naik") })
        NavigationBarItem(selected = s == Screen.LiveHub || s is Screen.LiveRoom, onClick = { if (vm.requireLogin()) vm.screen = Screen.LiveHub }, icon = { Text("🔴") }, label = { Text("LIVE") })
        NavigationBarItem(selected = s == Screen.Chat, onClick = { if (vm.requireLogin()) vm.screen = Screen.Chat }, icon = { Text("💬") }, label = { Text("Mesej") })
        NavigationBarItem(selected = s is Screen.ProfileOf, onClick = { Api.uid()?.let { if (vm.requireLogin()) vm.screen = Screen.ProfileOf(it) } ?: vm.requireLogin() }, icon = { Text("👤") }, label = { Text("Profil") })
    }
}
