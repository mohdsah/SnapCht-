-- ============================================================
-- SnapCht LIVE - kiraan penonton, Like LIVE (diperlukan oleh app Android v3.4)
-- Jalankan SELEPAS 202611090001_live_hardening.sql. Selamat dijalankan berulang kali.
-- Fungsi yang dipanggil app: fn_live_heartbeat, fn_live_leave, fn_toggle_live_like, fn_live_stats
-- Pelanggan TIDAK boleh membaca/menulis jadual ini terus; semuanya melalui fungsi di bawah.
-- ============================================================
create table if not exists public.live_viewers (
  live_id uuid not null references public.live_sessions(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  last_seen timestamptz not null default now(),
  primary key (live_id, user_id)
);
create table if not exists public.live_likes (
  live_id uuid not null references public.live_sessions(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (live_id, user_id)
);
alter table public.live_viewers enable row level security;
alter table public.live_likes enable row level security;
revoke all on public.live_viewers from anon, authenticated;
revoke all on public.live_likes from anon, authenticated;
create index if not exists idx_live_viewers_seen on public.live_viewers(live_id, last_seen desc);

create or replace function public.fn_live_heartbeat(p_live_id uuid) returns void as $$
begin
  if auth.uid() is null then raise exception 'Log masuk diperlukan'; end if;
  if public.is_banned() then raise exception 'Akaun anda disekat'; end if;
  if not exists (select 1 from public.live_sessions where id = p_live_id and status = 'live') then return; end if;
  insert into public.live_viewers (live_id, user_id, last_seen) values (p_live_id, auth.uid(), now())
  on conflict (live_id, user_id) do update set last_seen = now();
end; $$ language plpgsql security definer set search_path = public;

create or replace function public.fn_live_leave(p_live_id uuid) returns void as $$
begin
  if auth.uid() is null then return; end if;
  delete from public.live_viewers where live_id = p_live_id and user_id = auth.uid();
end; $$ language plpgsql security definer set search_path = public;

-- true = baru Like, false = baru Unlike
create or replace function public.fn_toggle_live_like(p_live_id uuid) returns boolean as $$
declare removed int;
begin
  if auth.uid() is null then raise exception 'Log masuk diperlukan'; end if;
  if public.is_banned() then raise exception 'Akaun anda disekat'; end if;
  if not exists (select 1 from public.live_sessions where id = p_live_id and status = 'live') then
    raise exception 'Siaran sudah tamat';
  end if;
  delete from public.live_likes where live_id = p_live_id and user_id = auth.uid();
  get diagnostics removed = row_count;
  if removed > 0 then return false; end if;
  insert into public.live_likes (live_id, user_id) values (p_live_id, auth.uid()) on conflict do nothing;
  return true;
end; $$ language plpgsql security definer set search_path = public;

-- Penonton dikira aktif jika ada degupan dalam 45 saat terakhir
create or replace function public.fn_live_stats(p_live_id uuid)
returns table (viewer_count bigint, like_count bigint, liked_by_me boolean) as $$
  select
    (select count(*) from public.live_viewers v where v.live_id = p_live_id and v.last_seen > now() - interval '45 seconds'),
    (select count(*) from public.live_likes l where l.live_id = p_live_id),
    exists (select 1 from public.live_likes l where l.live_id = p_live_id and l.user_id = auth.uid())
  where auth.uid() is not null;
$$ language sql security definer stable set search_path = public;

revoke all on function public.fn_live_heartbeat(uuid), public.fn_live_leave(uuid),
  public.fn_toggle_live_like(uuid), public.fn_live_stats(uuid) from public;
grant execute on function public.fn_live_heartbeat(uuid), public.fn_live_leave(uuid),
  public.fn_toggle_live_like(uuid), public.fn_live_stats(uuid) to authenticated;
