# Admin V15 - nota (jujur)
Fail baharu: supabase-upgrade-v9-admin-roles.sql. Fail diubah: admin.html (cache v=15), js/admin.js. Laman awam TIDAK disentuh. Sandaran: _backup_v14/.
Urutan: 1) jalankan v9 di Supabase SQL Editor  2) jalankan baris UPDATE super_admin (komen di hujung fail) dengan email anda  3) deploy web.
PENTING: admin.js v15 mesti dipakai bersama v9 (sekat/peranan kini melalui fungsi server; admin.js lama tidak akan dapat sekat/tukar peranan).
Dibuat: peranan moderator/admin/super_admin disemak di server; laporan pending/resolved/rejected + nota; audit log ditulis server; padam video dilog trigger.
Belum dibuat: notifikasi, analitik/graf, lencana verified, butang lapor komen/pengguna (perlu ubah laman awam).
Belum diuji: SQL tidak dijalankan, UI tidak dibuka dalam pelayar. Hanya semakan sintaks JS.
Had: log untuk edit_user/pengumuman/tamat_live masih dicetuskan klien (pelaku & peranan dicop server, tetapi admin boleh memanggil tanpa melakukan tindakan sebenar).
