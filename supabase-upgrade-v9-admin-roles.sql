-- ============================================================
-- SnapCht V9 - Peranan (super_admin / admin / moderator), laporan berstatus,
-- audit log di server. Jalankan SELEPAS v8. Tiada DROP TABLE / DELETE data.
-- Selamat dijalankan berulang kali. Jalankan fail ini SEBELUM menggunakan admin.js v15.
-- ============================================================

-- 1) Peranan baharu (hanya melonggarkan CHECK; data sedia ada tidak disentuh)
DO $$
DECLARE c TEXT;
BEGIN
    FOR c IN SELECT conname FROM pg_constraint
             WHERE conrelid = 'public.profiles'::regclass AND contype = 'c'
               AND pg_get_constraintdef(oid) ILIKE '%role%' LOOP
        EXECUTE format('ALTER TABLE public.profiles DROP CONSTRAINT %I', c);
    END LOOP;
    ALTER TABLE public.profiles ADD CONSTRAINT profiles_role_chk
        CHECK (role IN ('user','moderator','admin','super_admin'));
END $$;

-- is_admin() = admin atau super_admin (polisi RLS sedia ada terus berfungsi)
CREATE OR REPLACE FUNCTION is_admin() RETURNS BOOLEAN AS $$
    SELECT EXISTS (SELECT 1 FROM public.profiles WHERE id = auth.uid() AND role IN ('admin','super_admin') AND NOT banned);
$$ LANGUAGE sql SECURITY DEFINER STABLE SET search_path = public;
CREATE OR REPLACE FUNCTION is_super_admin() RETURNS BOOLEAN AS $$
    SELECT EXISTS (SELECT 1 FROM public.profiles WHERE id = auth.uid() AND role = 'super_admin' AND NOT banned);
$$ LANGUAGE sql SECURITY DEFINER STABLE SET search_path = public;
CREATE OR REPLACE FUNCTION is_staff() RETURNS BOOLEAN AS $$
    SELECT EXISTS (SELECT 1 FROM public.profiles WHERE id = auth.uid() AND role IN ('moderator','admin','super_admin') AND NOT banned);
$$ LANGUAGE sql SECURITY DEFINER STABLE SET search_path = public;
CREATE OR REPLACE FUNCTION my_role() RETURNS TEXT AS $$
    SELECT role FROM public.profiles WHERE id = auth.uid() AND NOT banned;
$$ LANGUAGE sql SECURITY DEFINER STABLE SET search_path = public;
REVOKE ALL ON FUNCTION is_super_admin(), is_staff(), my_role() FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION is_super_admin(), is_staff(), my_role() TO authenticated;

-- 2) Lindungi role / banned / ban_reason: TIADA siapa (termasuk admin) boleh ubah terus
--    daripada klien. Hanya fungsi SECURITY DEFINER di bawah (atau SQL Editor).
CREATE OR REPLACE FUNCTION fn_protect_profile() RETURNS TRIGGER AS $$
BEGIN
    IF current_user IN ('authenticated','anon') THEN
        NEW.follower_count := OLD.follower_count;
        NEW.role := OLD.role; NEW.banned := OLD.banned; NEW.ban_reason := OLD.ban_reason;
        IF NOT is_admin() THEN NEW.username := OLD.username; END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

-- 3) Audit log: ditulis oleh fungsi; klien tidak boleh INSERT/UPDATE/DELETE terus
ALTER TABLE admin_logs ADD COLUMN IF NOT EXISTS actor_role TEXT;
DROP POLICY IF EXISTS "logs_admin_insert" ON admin_logs;
DROP POLICY IF EXISTS "logs_admin_read" ON admin_logs;
CREATE POLICY "logs_staff_read" ON admin_logs FOR SELECT USING (is_admin());
REVOKE INSERT, UPDATE, DELETE ON admin_logs FROM anon, authenticated;

CREATE OR REPLACE FUNCTION fn_audit(p_action TEXT, p_target TEXT, p_detail TEXT) RETURNS VOID AS $$
BEGIN
    INSERT INTO public.admin_logs(admin_id, action, target, detail, actor_role)
    VALUES (auth.uid(), left(p_action, 60), left(p_target, 200), left(p_detail, 1000), my_role());
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;
REVOKE ALL ON FUNCTION fn_audit(TEXT, TEXT, TEXT) FROM PUBLIC, anon, authenticated;

-- Untuk tindakan yang masih dibuat terus (edit profil, pengumuman, tamat live).
-- Pelaku & peranan dicop oleh server; senarai tindakan dihadkan.
CREATE OR REPLACE FUNCTION admin_log(p_action TEXT, p_target TEXT, p_detail TEXT) RETURNS VOID AS $$
BEGIN
    IF NOT is_admin() THEN RAISE EXCEPTION 'Bukan admin'; END IF;
    IF p_action NOT IN ('edit_user','pengumuman','tamat_live','edit_kapsyen') THEN
        RAISE EXCEPTION 'Tindakan tidak dibenarkan';
    END IF;
    PERFORM fn_audit(p_action, p_target, p_detail);
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;
REVOKE ALL ON FUNCTION admin_log(TEXT, TEXT, TEXT) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION admin_log(TEXT, TEXT, TEXT) TO authenticated;

-- Padam video oleh staf dilog automatik (tidak bergantung pada klien)
CREATE OR REPLACE FUNCTION fn_audit_video_delete() RETURNS TRIGGER AS $$
BEGIN
    IF pg_trigger_depth() = 1 AND auth.uid() IS NOT NULL AND is_staff() AND auth.uid() <> OLD.user_id THEN
        PERFORM fn_audit('padam_video', OLD.id::text, '@' || coalesce(OLD.username, '?'));
    END IF;
    RETURN OLD;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;
DROP TRIGGER IF EXISTS trg_audit_video_delete ON videos;
CREATE TRIGGER trg_audit_video_delete AFTER DELETE ON videos FOR EACH ROW EXECUTE FUNCTION fn_audit_video_delete();

-- 4) Moderator boleh melihat video tersembunyi
DROP POLICY IF EXISTS "videos_staff_select" ON videos;
CREATE POLICY "videos_staff_select" ON videos FOR SELECT USING (is_staff());

-- 5) Laporan berstatus
ALTER TABLE reports ADD COLUMN IF NOT EXISTS status TEXT NOT NULL DEFAULT 'pending';
ALTER TABLE reports ADD COLUMN IF NOT EXISTS admin_note TEXT;
ALTER TABLE reports ADD COLUMN IF NOT EXISTS handled_by UUID REFERENCES auth.users(id) ON DELETE SET NULL;
ALTER TABLE reports ADD COLUMN IF NOT EXISTS handled_at TIMESTAMPTZ;
DO $$ BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'reports_status_chk') THEN
        ALTER TABLE reports ADD CONSTRAINT reports_status_chk CHECK (status IN ('pending','resolved','rejected'));
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_reports_status ON reports(status, created_at DESC);
DROP POLICY IF EXISTS "reports_staff_select" ON reports;
CREATE POLICY "reports_staff_select" ON reports FOR SELECT USING (is_staff());
-- Pengadu tidak boleh mengubah status laporannya sendiri; padam terus oleh admin ditutup (guna status)
DROP POLICY IF EXISTS "reports_admin_delete" ON reports;

CREATE OR REPLACE FUNCTION staff_handle_report(p_id UUID, p_status TEXT, p_note TEXT) RETURNS VOID AS $$
BEGIN
    IF NOT is_staff() THEN RAISE EXCEPTION 'Tiada kebenaran'; END IF;
    IF p_status NOT IN ('pending','resolved','rejected') THEN RAISE EXCEPTION 'Status tidak sah'; END IF;
    UPDATE public.reports SET status = p_status, admin_note = left(p_note, 500),
        handled_by = auth.uid(), handled_at = now() WHERE id = p_id;
    IF NOT FOUND THEN RAISE EXCEPTION 'Laporan tidak ditemui'; END IF;
    PERFORM fn_audit('laporan_' || p_status, p_id::text, p_note);
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;

-- 6) Tindakan moderasi melalui fungsi (semak peranan di server + audit serentak)
CREATE OR REPLACE FUNCTION staff_set_video_hidden(p_id UUID, p_hidden BOOLEAN) RETURNS VOID AS $$
BEGIN
    IF NOT is_staff() THEN RAISE EXCEPTION 'Tiada kebenaran'; END IF;
    UPDATE public.videos SET hidden = p_hidden WHERE id = p_id;
    IF NOT FOUND THEN RAISE EXCEPTION 'Video tidak ditemui'; END IF;
    PERFORM fn_audit(CASE WHEN p_hidden THEN 'sembunyi_video' ELSE 'paparkan_video' END, p_id::text, NULL);
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;

CREATE OR REPLACE FUNCTION staff_delete_comment(p_id UUID) RETURNS VOID AS $$
BEGIN
    IF NOT is_staff() THEN RAISE EXCEPTION 'Tiada kebenaran'; END IF;
    DELETE FROM public.comments WHERE id = p_id;
    IF NOT FOUND THEN RAISE EXCEPTION 'Komen tidak ditemui'; END IF;
    PERFORM fn_audit('padam_komen', p_id::text, NULL);
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;

-- Sekat: moderator hanya boleh sekat pengguna biasa; admin boleh sekat user & moderator;
-- super_admin boleh sekat sesiapa kecuali diri sendiri.
CREATE OR REPLACE FUNCTION staff_set_ban(p_uid UUID, p_banned BOOLEAN, p_reason TEXT) RETURNS VOID AS $$
DECLARE me TEXT := my_role(); tgt TEXT;
BEGIN
    IF me IS NULL OR me = 'user' THEN RAISE EXCEPTION 'Tiada kebenaran'; END IF;
    IF p_uid = auth.uid() THEN RAISE EXCEPTION 'Tidak boleh sekat diri sendiri'; END IF;
    SELECT role INTO tgt FROM public.profiles WHERE id = p_uid;
    IF tgt IS NULL THEN RAISE EXCEPTION 'Pengguna tidak ditemui'; END IF;
    IF NOT (me = 'super_admin'
            OR (me = 'admin' AND tgt IN ('user','moderator'))
            OR (me = 'moderator' AND tgt = 'user')) THEN
        RAISE EXCEPTION 'Peranan anda tidak boleh bertindak ke atas % ', tgt;
    END IF;
    UPDATE public.profiles SET banned = p_banned,
        ban_reason = CASE WHEN p_banned THEN left(p_reason, 200) ELSE NULL END WHERE id = p_uid;
    PERFORM fn_audit(CASE WHEN p_banned THEN 'sekat' ELSE 'nyahsekat' END, p_uid::text, p_reason);
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;

-- Tukar peranan: hanya super_admin. Tidak boleh ubah diri sendiri; sentiasa tinggal sekurang-kurangnya 1 super_admin.
CREATE OR REPLACE FUNCTION super_set_role(p_uid UUID, p_role TEXT) RETURNS VOID AS $$
DECLARE old_role TEXT;
BEGIN
    IF NOT is_super_admin() THEN RAISE EXCEPTION 'Hanya Super Admin'; END IF;
    IF p_role NOT IN ('user','moderator','admin','super_admin') THEN RAISE EXCEPTION 'Peranan tidak sah'; END IF;
    IF p_uid = auth.uid() THEN RAISE EXCEPTION 'Tidak boleh ubah peranan sendiri'; END IF;
    SELECT role INTO old_role FROM public.profiles WHERE id = p_uid;
    IF old_role IS NULL THEN RAISE EXCEPTION 'Pengguna tidak ditemui'; END IF;
    UPDATE public.profiles SET role = p_role WHERE id = p_uid;
    PERFORM fn_audit('tukar_peranan', p_uid::text, old_role || ' -> ' || p_role);
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;

-- Padam akaun: admin boleh padam user/moderator; hanya super_admin boleh padam admin; super_admin tidak boleh dipadam.
CREATE OR REPLACE FUNCTION admin_delete_user(p_uid UUID) RETURNS VOID AS $$
DECLARE tgt TEXT;
BEGIN
    IF NOT is_admin() THEN RAISE EXCEPTION 'Bukan admin'; END IF;
    IF p_uid = auth.uid() THEN RAISE EXCEPTION 'Tidak boleh padam akaun sendiri'; END IF;
    SELECT role INTO tgt FROM public.profiles WHERE id = p_uid;
    IF tgt = 'super_admin' THEN RAISE EXCEPTION 'Super Admin tidak boleh dipadam'; END IF;
    IF tgt = 'admin' AND NOT is_super_admin() THEN RAISE EXCEPTION 'Hanya Super Admin boleh padam admin'; END IF;
    PERFORM fn_audit('padam_akaun', p_uid::text, tgt);
    DELETE FROM auth.users WHERE id = p_uid;
END;
$$ LANGUAGE plpgsql SECURITY DEFINER SET search_path = public;

REVOKE ALL ON FUNCTION staff_handle_report(UUID,TEXT,TEXT), staff_set_video_hidden(UUID,BOOLEAN), staff_delete_comment(UUID),
    staff_set_ban(UUID,BOOLEAN,TEXT), super_set_role(UUID,TEXT), admin_delete_user(UUID) FROM PUBLIC, anon;
GRANT EXECUTE ON FUNCTION staff_handle_report(UUID,TEXT,TEXT), staff_set_video_hidden(UUID,BOOLEAN), staff_delete_comment(UUID),
    staff_set_ban(UUID,BOOLEAN,TEXT), super_set_role(UUID,TEXT), admin_delete_user(UUID) TO authenticated;

-- 7) LANGKAH MANUAL (jalankan sendiri, SEKALI, selepas fail ini berjaya) — jadikan akaun anda Super Admin:
-- UPDATE profiles SET role = 'super_admin' WHERE id = (SELECT id FROM auth.users WHERE email = 'EMAIL_ANDA');
-- Dijalankan dari SQL Editor (peranan postgres) jadi trigger perlindungan tidak menghalang.
