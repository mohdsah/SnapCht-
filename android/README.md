# SnapCht untuk Android (natif: Kotlin + Jetpack Compose) - v3.3

Pangkalan data Supabase dikongsi dengan laman web. Fail Gradle di sini ialah versi yang sudah anda betulkan untuk Code on the Go
(AGP 8.2.0, Java 1.8, customview dikunci); jangan ditimpa.


## Baharu dalam v3.4 — LIVE dikukuhkan + tonton di web
- Dibaiki (keselamatan): fungsi token Agora menetapkan tempoh sebagai cap masa (token hampir tak tamat). Kini 3600 saat. DEPLOY SEMULA fungsi.
- Dibaiki: SQL untuk Like LIVE, kiraan penonton dan degupan penonton tidak wujud (app memanggil fungsi yang tiada). Kini disediakan.
- Dibaiki: nama hos/chat tidak boleh dipalsukan; pengguna disekat tidak boleh siaran/chat/dapat token; admin boleh tamatkan siaran.
- Siaran terputus hilang sendiri (degupan hos 30 saat; disembunyikan selepas 2 minit). Satu siaran aktif bagi setiap hos.
- Lapor siaran (🚩). Had pengikut untuk LIVE boleh ditetapkan admin (lihat LIVE_SETUP_MS.md).
- Ranap dibetulkan: SurfaceView digunakan semula; Voice Room tidak lagi menerbitkan mikrofon sebelum anda tekan.
- Web: `live.html` (tonton sahaja) + tab Live dalam panel admin.
- Wajib: jalankan dua migrasi SQL baharu dan deploy semula `agora-token`. Lihat LIVE_SETUP_MS.md.

## Dalam v3.3 — LIVE + Voice Room (Alpha)
- Tab LIVE ditambah pada navigasi bawah tanpa membuang Feed, Muat Naik, Mesej atau Profil.
- Senarai siaran LIVE dan Voice Room aktif.
- Host boleh cipta/tamatkan LIVE; penonton boleh menyertai siaran.
- Voice Room audio open-mic; mikrofon peserta bermula dalam keadaan mute.
- Live chat asas disimpan dalam Supabase dan dimuat semula setiap 3.5 saat.
- Agora RTC 4.6.4 digunakan untuk audio/video. App Certificate hanya disimpan sebagai Supabase Edge Function secret.

### WAJIB sebelum LIVE boleh digunakan
1. Buka Supabase Dashboard > SQL Editor dan jalankan fail `supabase/migrations/202611080001_live_voice.sql`.
2. Dalam Agora Console, cipta projek RTC dan salin **App ID** serta **App Certificate**.
3. Pasang Supabase CLI, login dan link projek yang sama:
   `supabase login`
   `supabase link --project-ref nsoxxhygaklqofrghzwr`
4. Tetapkan rahsia Edge Function (jangan letak Certificate dalam APK atau chat):
   `supabase secrets set AGORA_APP_ID=YOUR_APP_ID AGORA_APP_CERTIFICATE=YOUR_APP_CERTIFICATE`
5. Deploy token function:
   `supabase functions deploy agora-token`
6. Di Agora Console, aktifkan token authentication / App Certificate. Untuk menguatkuasakan peranan host berbanding penonton, aktifkan **Co-host Authentication** jika tersedia pada projek anda.
7. Buka projek Android dalam Code on the Go dan sync Gradle. Pastikan telefon memberi kebenaran kamera dan mikrofon apabila diminta.

**Batasan Alpha 0.1:** Voice Room sekarang ialah open-mic (semua peserta yang log masuk boleh bercakap; tiada permintaan naik pentas/moderator individu). Live chat ialah polling asas, bukan Supabase Realtime. Penonton live video belum mempunyai sistem gifts, moderation, rakaman atau adaptive CDN. Sesi yang terputus secara paksa mungkin kekal berstatus aktif sehingga ditamatkan oleh host atau dibersihkan melalui SQL.

### Ujian penting
- Uji dengan sekurang-kurangnya dua telefon Android: satu host dan satu penonton.
- Uji LIVE melalui Wi-Fi dan data mudah alih.
- Uji Voice Room dengan dua akaun dan pastikan peserta bermula mute.
- Jangan umumkan App Certificate atau service-role key.

## Baharu dalam v3.2
- YouTube: jika pemain pertama gagal (ralat 152/153 atau tiada respons 15 saat), app cuba kaedah kedua secara automatik
  (halaman embed dengan Referer laman anda). Jika kedua-duanya gagal, sebab dipaparkan + butang buka di YouTube.

## Dalam v3.1
- Pemain YouTube ditulis semula (IFrame API rasmi). Jika video tak boleh dimainkan, app memaparkan SEBAB sebenar
  (contoh: "pemilik tak benarkan di luar YouTube", "video peribadi", ralat 153) dan butang "Tonton di YouTube",
  bukan lagi skrin hitam senyap. Sudut bulat dibuang pada pemain embed (punca video hitam pada sesetengah peranti).
- Butang skrin penuh dalaman YouTube kini berfungsi dalam kad.

## Dalam v3.0
- Tekan video untuk **skrin penuh** (kawalan jeda/seek; butang ⟳ untuk putar mendatar). Pautan YouTube dll. juga ada butang ⛶.
- **Mesej** (chat) dalam app: senarai perbualan, mesej baharu, dan benang mesej (dikemas kini setiap 3 saat).
- **Simpan video** (🔖) dan tab **Disimpan** di profil. **Cari** video atau #hashtag (🔍).
- Pemain YouTube dalam app dibaiki (parameter origin + rujukan laman anda).

## Dalam v2.0
- Video YouTube, TikTok, Facebook, Instagram dimainkan dalam suapan (pemain embed rasmi). Gambar kecil sebenar di profil.
- UI baharu: tab suapan, kad bulat, dwi-ketuk untuk suka, getaran, banner profil, tab Video/Disukai, statistik kad.
- Muat naik: kotak pilih video dengan pratonton, bar kemajuan sebenar, pengesan pautan.
- Ikon app. Kemas kini automatik.

## Kemas kini automatik (cara keluarkan versi baharu)
App menyemak `https://snapcht.geminifmr.workers.dev/app/version.json` setiap kali dibuka (dan butang "Kemas kini" di profil).
1. Naikkan `versionCode` dan `versionName` dalam `app/build.gradle.kts` (mesti lebih tinggi daripada versi terpasang).
2. Bina APK dengan **kunci tandatangan yang sama** setiap kali. Android menolak kemas kini jika kunci berbeza.
   Jika guna Code on the Go, bina sentiasa dari peranti dan keystore yang sama.
3. Muat naik APK ke tempat awam HTTPS (contoh: GitHub Releases). Dapatkan SHA-256:  `sha256sum snapcht-2.1.apk`
4. Edit `app/version.json` dalam laman web (versionCode, versionName, apkUrl, sha256, notes), kemudian deploy ke Netlify.
Pengguna akan nampak dialog "Kemas kini". Kali pertama, Android minta kebenaran "Pasang app tidak dikenali" untuk SnapCht.
Nota: kaedah ini untuk APK di luar Play Store. Jika kemudian diterbitkan di Play Store, buang kebenaran REQUEST_INSTALL_PACKAGES dan Updater.

## Belum ada
Simpan video, sekat pengguna, padam akaun dalam app (wajib untuk Play Store), mesej, notifikasi push, panel admin (guna laman web).
