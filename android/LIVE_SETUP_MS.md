# Panduan aktifkan LIVE + Voice Room SnapCht v3.4 (termasuk Like LIVE dan kiraan penonton)

Kod Android sudah ada, tetapi LIVE tidak akan menyambung sehingga SQL, fungsi token dan rahsia Agora disediakan.
Jangan hantar App Certificate kepada sesiapa dan jangan letak dalam APK, GitHub atau chat.

## A. SQL (Supabase Dashboard > SQL Editor), ikut turutan
1. Pastikan SQL laman web (`setup`, `upgrade`, `v5`, `v6`, `v7`, `v8`) sudah dijalankan.
2. Jalankan `supabase/migrations/202611080001_live_voice.sql`.
3. Jalankan `supabase/migrations/202611090001_live_hardening.sql` (BARU, wajib): heartbeat, nama pengguna tidak boleh dipalsukan,
   pengguna disekat tidak boleh siaran, admin boleh tamatkan siaran, jadual laporan siaran, paparan siaran aktif.
4. Jalankan `supabase/migrations/202611090002_live_stats_likes.sql` (BARU, wajib): fungsi `fn_live_heartbeat`, `fn_live_leave`,
   `fn_toggle_live_like`, `fn_live_stats`. Tanpa ini app memaparkan ralat berulang kerana Like LIVE dan kiraan penonton memanggilnya.

## B. Agora
1. console.agora.io > cipta projek RTC dengan App Certificate (token authentication).
2. Salin App ID dan App Certificate. Aktifkan Co-host Authentication jika tersedia (menghalang penonton diubah suai daripada menerbitkan video).

## C. Edge Function `agora-token` (DIBETULKAN dalam v3.4)
1. Edge Functions > cipta `agora-token` > tampal `supabase/functions/agora-token/index.ts` > Deploy. Pastikan JWT verification ON.
2. Secrets: `AGORA_APP_ID` dan `AGORA_APP_CERTIFICATE`.
3. Jika anda sudah deploy versi lama, DEPLOY SEMULA: versi lama menetapkan token seolah-olah tidak tamat (ralat tempoh).

## D. Had siapa boleh LIVE (pilihan)
```sql
insert into public.site_settings (key, value) values ('live_min_followers', '1000')
on conflict (key) do update set value = excluded.value;
```
Letak `0` untuk membenarkan semua pengguna.

## E. Web
Muat naik `snapcht-v14.zip` (halaman `live.html`: tonton sahaja; tab "Live" dalam panel admin).

## F. Bina APK
Sync Gradle (AGP 8.2.0 anda dikekalkan). `io.agora.rtc:full-sdk:4.6.4` dimuat turun dari Maven Central. APK lebih kecil kerana hanya ARM.

## G. Ujian (wajib, dua telefon)
Hos mula LIVE > penonton masuk dari tab LIVE dan dari `live.html` > uji chat, lapor, Tamat, dan tutup app hos
(siaran hilang dari senarai dalam ~2 minit). Voice Room: peserta bermula senyap.

## Batasan
Voice Room masih open-mic. Chat guna polling 3.5 saat. Tiada hadiah, rakaman atau kiraan penonton. Web hanya tonton (tiada siaran dari web).
