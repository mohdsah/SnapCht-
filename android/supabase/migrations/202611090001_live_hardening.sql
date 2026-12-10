-- ============================================================
-- SnapCht LIVE - pengukuhan keselamatan (v3.4)
-- Jalankan SELEPAS 202611080001_live_voice.sql dan SQL setup/upgrade/v5/v6/v7/v8 laman web.
-- Selamat dijalankan berulang kali. Tidak memadam data video/profil/mesej.
-- ============================================================

-- Fungsi bantuan (sama seperti SQL laman web; dicipta semula jika belum ada)
create or replace function public.is_admin() returns boolean as $$
  select exists (select 1 from public.profiles where id = auth.uid() and role = 'admin');
$$ language sql security definer stable set search_path = public;
create or replace function public.is_banned() returns boolean as $$
  select coalesce((select banned from public.profiles where id = auth.uid()), false);
$$ language sql security definer stable set search_path = public;

create table if not exists public.site_settings (key text primary key, value text, updated_at timestamptz default now());

-- 1) Degupan (heartbeat) supaya sesi yang terputus tidak kekal "LIVE"
alter table public.live_sessions add column if not exists heartbeat_at timestamptz not null default now();
alter table public.voice_rooms   add column if not exists heartbeat_at timestamptz not null default now();

-- 2) Satu siaran/bilik aktif bagi setiap hos (tamatkan pendua dahulu supaya indeks boleh dicipta)
update public.live_sessions a set status = 'ended', ended_at = now()
 where a.status = 'live' and exists (select 1 from public.live_sessions b
   where b.host_user_id = a.host_user_id and b.status = 'live' and b.created_at > a.created_at);
update public.voice_rooms a set status = 'closed', closed_at = now()
 where a.status = 'open' and exists (select 1 from public.voice_rooms b
   where b.owner_user_id = a.owner_user_id and b.status = 'open' and b.created_at > a.created_at);
create unique index if not exists live_one_active_per_host on public.live_sessions(host_user_id) where status = 'live';
create unique index if not exists voice_one_open_per_owner on public.voice_rooms(owner_user_id) where status = 'open';

-- 3) Triggers: nama pengguna dipaksa daripada profil (tidak boleh menyamar), had pengikut, heartbeat, tiada "buka semula"
create or replace function public.fn_live_before_insert() returns trigger as $$
declare need int := 0; have int := 0;
begin
  if current_user in ('authenticated', 'anon') then
    select username into new.host_username from public.profiles where id = auth.uid();
    select case when value ~ '^[0-9]+$' then value::int else 0 end into need
      from public.site_settings where key = 'live_min_followers';
    need := coalesce(need, 0);
    select coalesce(follower_count, 0) into have from public.profiles where id = auth.uid();
    if have < need and not public.is_admin() then
      raise exception 'Perlu % pengikut untuk memulakan LIVE', need;
    end if;
  end if;
  new.heartbeat_at := now();
  return new;
end; $$ language plpgsql security definer set search_path = public;
drop trigger if exists trg_live_before_insert on public.live_sessions;
create trigger trg_live_before_insert before insert on public.live_sessions
  for each row execute function public.fn_live_before_insert();

create or replace function public.fn_live_before_update() returns trigger as $$
begin
  if current_user in ('authenticated', 'anon') and not public.is_admin() then
    if old.status = 'ended' then new.status := old.status; new.ended_at := old.ended_at; end if;
    new.host_user_id := old.host_user_id; new.channel_name := old.channel_name; new.host_username := old.host_username;
  end if;
  new.heartbeat_at := now();
  return new;
end; $$ language plpgsql security definer set search_path = public;
drop trigger if exists trg_live_before_update on public.live_sessions;
create trigger trg_live_before_update before update on public.live_sessions
  for each row execute function public.fn_live_before_update();

create or replace function public.fn_voice_before_insert() returns trigger as $$
begin
  if current_user in ('authenticated', 'anon') then
    select username into new.owner_username from public.profiles where id = auth.uid();
  end if;
  new.heartbeat_at := now();
  return new;
end; $$ language plpgsql security definer set search_path = public;
drop trigger if exists trg_voice_before_insert on public.voice_rooms;
create trigger trg_voice_before_insert before insert on public.voice_rooms
  for each row execute function public.fn_voice_before_insert();

create or replace function public.fn_voice_before_update() returns trigger as $$
begin
  if current_user in ('authenticated', 'anon') and not public.is_admin() then
    if old.status = 'closed' then new.status := old.status; new.closed_at := old.closed_at; end if;
    new.owner_user_id := old.owner_user_id; new.channel_name := old.channel_name; new.owner_username := old.owner_username;
  end if;
  new.heartbeat_at := now();
  return new;
end; $$ language plpgsql security definer set search_path = public;
drop trigger if exists trg_voice_before_update on public.voice_rooms;
create trigger trg_voice_before_update before update on public.voice_rooms
  for each row execute function public.fn_voice_before_update();

create or replace function public.fn_chat_force_username() returns trigger as $$
begin
  if current_user in ('authenticated', 'anon') then
    select username into new.username from public.profiles where id = auth.uid();
  end if;
  return new;
end; $$ language plpgsql security definer set search_path = public;
drop trigger if exists trg_chat_force_username on public.live_chat_messages;
create trigger trg_chat_force_username before insert on public.live_chat_messages
  for each row execute function public.fn_chat_force_username();

-- 4) Polisi: pengguna disekat tidak boleh siaran/bercakap; admin boleh menamatkan; hos/admin boleh padam chat
drop policy if exists "Users can create own live sessions" on public.live_sessions;
create policy "Users can create own live sessions" on public.live_sessions for insert to authenticated
  with check (auth.uid() = host_user_id and not public.is_banned());
drop policy if exists "Hosts can update own live sessions" on public.live_sessions;
drop policy if exists "Hosts or admins can update live sessions" on public.live_sessions;
create policy "Hosts or admins can update live sessions" on public.live_sessions for update to authenticated
  using (auth.uid() = host_user_id or public.is_admin()) with check (auth.uid() = host_user_id or public.is_admin());

drop policy if exists "Users can create own voice rooms" on public.voice_rooms;
create policy "Users can create own voice rooms" on public.voice_rooms for insert to authenticated
  with check (auth.uid() = owner_user_id and not public.is_banned());
drop policy if exists "Owners can update own voice rooms" on public.voice_rooms;
drop policy if exists "Owners or admins can update voice rooms" on public.voice_rooms;
create policy "Owners or admins can update voice rooms" on public.voice_rooms for update to authenticated
  using (auth.uid() = owner_user_id or public.is_admin()) with check (auth.uid() = owner_user_id or public.is_admin());

drop policy if exists "Users can send own live chat messages" on public.live_chat_messages;
create policy "Users can send own live chat messages" on public.live_chat_messages for insert to authenticated
  with check (auth.uid() = user_id and not public.is_banned()
    and exists (select 1 from public.live_sessions l where l.id = live_id and l.status = 'live'));
drop policy if exists "Hosts or admins can delete live chat" on public.live_chat_messages;
create policy "Hosts or admins can delete live chat" on public.live_chat_messages for delete to authenticated
  using (public.is_admin() or exists (select 1 from public.live_sessions l where l.id = live_id and l.host_user_id = auth.uid()));
grant delete on public.live_chat_messages to authenticated;

-- 5) Laporan siaran
create table if not exists public.live_reports (
  id uuid primary key default gen_random_uuid(),
  live_id uuid not null references public.live_sessions(id) on delete cascade,
  user_id uuid not null default auth.uid() references auth.users(id) on delete cascade,
  reason text not null check (char_length(reason) between 1 and 80),
  created_at timestamptz not null default now(),
  unique (live_id, user_id)
);
alter table public.live_reports enable row level security;
drop policy if exists "Users can report lives" on public.live_reports;
create policy "Users can report lives" on public.live_reports for insert to authenticated
  with check (auth.uid() = user_id and not public.is_banned());
drop policy if exists "Reporter or admin can read live reports" on public.live_reports;
create policy "Reporter or admin can read live reports" on public.live_reports for select to authenticated
  using (auth.uid() = user_id or public.is_admin());
drop policy if exists "Admins can delete live reports" on public.live_reports;
create policy "Admins can delete live reports" on public.live_reports for delete to authenticated using (public.is_admin());
grant select, insert, delete on public.live_reports to authenticated;

-- 6) Paparan siaran aktif (masa pelayan; tersembunyi jika tiada degupan > 2 minit)
create or replace view public.live_sessions_active with (security_invoker = true) as
  select * from public.live_sessions where status = 'live' and heartbeat_at > now() - interval '2 minutes';
create or replace view public.voice_rooms_active with (security_invoker = true) as
  select * from public.voice_rooms where status = 'open' and heartbeat_at > now() - interval '2 minutes';
grant select on public.live_sessions_active, public.voice_rooms_active to authenticated;

-- 7) Pembersihan sesi lapuk (admin sahaja). Pilihan: jadualkan dengan pg_cron jika diaktifkan.
create or replace function public.end_stale_sessions() returns integer as $$
declare n int := 0; c int;
begin
  if current_user in ('authenticated', 'anon') and not public.is_admin() then raise exception 'Bukan admin'; end if;
  update public.live_sessions set status = 'ended', ended_at = now()
    where status = 'live' and heartbeat_at < now() - interval '3 minutes';
  get diagnostics c = row_count; n := c;
  update public.voice_rooms set status = 'closed', closed_at = now()
    where status = 'open' and heartbeat_at < now() - interval '3 minutes';
  get diagnostics c = row_count; n := n + c;
  return n;
end; $$ language plpgsql security definer set search_path = public;
revoke all on function public.end_stale_sessions() from public;
grant execute on function public.end_stale_sessions() to authenticated;

-- Had pengikut untuk siaran langsung (pilihan; 0 = tiada had). Contoh: minimum 1000 pengikut
--   insert into public.site_settings (key, value) values ('live_min_followers', '1000')
--   on conflict (key) do update set value = excluded.value;
