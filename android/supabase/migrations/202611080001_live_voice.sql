-- SnapCht LIVE + Voice Room schema. Run once in Supabase SQL Editor.
create table if not exists public.live_sessions (
  id uuid primary key default gen_random_uuid(),
  host_user_id uuid not null references auth.users(id) on delete cascade,
  host_username text not null default '',
  title text not null default 'LIVE',
  channel_name text not null unique,
  status text not null default 'live' check (status in ('live','ended')),
  created_at timestamptz not null default now(),
  ended_at timestamptz
);
create index if not exists live_sessions_status_created_idx on public.live_sessions(status, created_at desc);

create table if not exists public.voice_rooms (
  id uuid primary key default gen_random_uuid(),
  owner_user_id uuid not null references auth.users(id) on delete cascade,
  owner_username text not null default '',
  title text not null default 'Voice Room',
  channel_name text not null unique,
  status text not null default 'open' check (status in ('open','closed')),
  created_at timestamptz not null default now(),
  closed_at timestamptz
);
create index if not exists voice_rooms_status_created_idx on public.voice_rooms(status, created_at desc);

create table if not exists public.live_chat_messages (
  id uuid primary key default gen_random_uuid(),
  live_id uuid not null references public.live_sessions(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  username text not null default '',
  message text not null check (char_length(message) between 1 and 300),
  created_at timestamptz not null default now()
);
create index if not exists live_chat_messages_live_created_idx on public.live_chat_messages(live_id, created_at desc);

alter table public.live_sessions enable row level security;
alter table public.voice_rooms enable row level security;
alter table public.live_chat_messages enable row level security;

drop policy if exists "Signed-in users can view live sessions" on public.live_sessions;
create policy "Signed-in users can view live sessions" on public.live_sessions for select to authenticated using (true);
drop policy if exists "Users can create own live sessions" on public.live_sessions;
create policy "Users can create own live sessions" on public.live_sessions for insert to authenticated with check (auth.uid() = host_user_id);
drop policy if exists "Hosts can update own live sessions" on public.live_sessions;
create policy "Hosts can update own live sessions" on public.live_sessions for update to authenticated using (auth.uid() = host_user_id) with check (auth.uid() = host_user_id);

drop policy if exists "Signed-in users can view voice rooms" on public.voice_rooms;
create policy "Signed-in users can view voice rooms" on public.voice_rooms for select to authenticated using (true);
drop policy if exists "Users can create own voice rooms" on public.voice_rooms;
create policy "Users can create own voice rooms" on public.voice_rooms for insert to authenticated with check (auth.uid() = owner_user_id);
drop policy if exists "Owners can update own voice rooms" on public.voice_rooms;
create policy "Owners can update own voice rooms" on public.voice_rooms for update to authenticated using (auth.uid() = owner_user_id) with check (auth.uid() = owner_user_id);

drop policy if exists "Signed-in users can read live chat" on public.live_chat_messages;
create policy "Signed-in users can read live chat" on public.live_chat_messages for select to authenticated using (true);
drop policy if exists "Users can send own live chat messages" on public.live_chat_messages;
create policy "Users can send own live chat messages" on public.live_chat_messages for insert to authenticated with check (
  auth.uid() = user_id and exists (select 1 from public.live_sessions l where l.id = live_id and l.status = 'live')
);

grant select, insert, update on public.live_sessions to authenticated;
grant select, insert, update on public.voice_rooms to authenticated;
grant select, insert on public.live_chat_messages to authenticated;
