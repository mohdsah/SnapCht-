package com.snapcht.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun AuthScreen(vm: AppVm) {
    var mode by remember { mutableIntStateOf(0) } // 0 masuk, 1 daftar, 2 lupa
    var email by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var pass2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf("") }
    var ok by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun fail(m: String) { msg = m; ok = false }

    fun submit() {
        val e = email.trim()
        if (!Regex("^\\S+@\\S+\\.\\S+$").matches(e)) return fail("Masukkan email yang sah")
        if (mode != 2 && pass.isEmpty()) return fail("Masukkan kata laluan")
        val u = username.trim().lowercase()
        if (mode == 1) {
            if (!Regex("^[a-z0-9_]{3,20}$").matches(u)) return fail("Nama pengguna: 3-20 aksara (a-z, 0-9, _)")
            if (pass.length < 8) return fail("Kata laluan minimum 8 aksara")
            if (pass != pass2) return fail("Kata laluan tidak sepadan")
        }
        busy = true; msg = ""
        scope.launch {
            try {
                when (mode) {
                    0 -> { Api.signIn(e, pass); vm.afterAuth() }
                    1 -> {
                        if (Api.usernameTaken(u)) fail("Nama pengguna sudah digunakan")
                        else if (Api.signUp(e, pass, u)) vm.afterAuth()
                        else { msg = "✅ Berjaya! Semak email anda untuk pengesahan, kemudian log masuk."; ok = true }
                    }
                    else -> { Api.recover(e); msg = "✅ Jika email itu berdaftar, pautan reset telah dihantar."; ok = true }
                }
            } catch (ex: Exception) { fail(ex.message ?: "Ralat") } finally { busy = false }
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp).imePadding(),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Row { Text("Snap", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold); Text("Cht", fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.height(8.dp))
        Text(listOf("Log Masuk", "Daftar Akaun", "Lupa Kata Laluan")[mode], fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(16.dp))
        if (mode == 1) { OutlinedTextField(username, { if (it.length <= 20) username = it }, label = { Text("Nama pengguna") }, singleLine = true, modifier = Modifier.fillMaxWidth()); Spacer(Modifier.height(8.dp)) }
        OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
        if (mode != 2) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pass, { pass = it }, label = { Text("Kata laluan") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        }
        if (mode == 1) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pass2, { pass2 = it }, label = { Text("Sahkan kata laluan") }, singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = { submit() }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
            else Text(listOf("Log Masuk", "Daftar", "Hantar Pautan Reset")[mode])
        }
        if (msg.isNotEmpty()) Text(msg, color = if (ok) Color(0xFF16A34A) else MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 12.dp))
        Spacer(Modifier.height(8.dp))
        if (mode == 0) { TextButton(onClick = { mode = 2; msg = "" }) { Text("Lupa kata laluan?") }; TextButton(onClick = { mode = 1; msg = "" }) { Text("Belum ada akaun? Daftar") } }
        else TextButton(onClick = { mode = 0; msg = "" }) { Text("← Kembali ke Log Masuk") }
        TextButton(onClick = { vm.screen = Screen.Feed }) { Text("Terus menonton tanpa akaun") }
    }
}
