═══════════════════════════════════
SNAPCHT V3.1 — Setup Guide
═══════════════════════════════════

STEP 1 — Setup Database (Supabase)
1. Open supabase.com → your project
2. Go to SQL Editor
3. Run ALL content in database.sql
4. Done!

STEP 2 — Enable Auth
1. Supabase → Authentication → Settings
2. Enable "Anonymous sign-ins" (ON)

STEP 3 — Deploy to Cloudflare Workers (static assets)
1. Cloudflare dashboard → Workers & Pages → Create → Import a repository → mohdsah/SnapCht-
2. Build command: (kosong)  Deploy command: npx wrangler deploy
3. Selepas siap, tambah URL baharu di Supabase → Authentication → URL Configuration

═══════════════════════════════════
NEW FEATURES in V3.1
═══════════════════════════════════

✓ Double-tap to like (with heart animation)
✓ Video progress bar
✓ Mute/unmute button
✓ Real notification bell (with red dot)
✓ Profile page with stats (videos, likes, followers)
✓ Profile tabs: Videos / Liked / Saved
✓ Comment count on video
✓ Web Share API (native share sheet)
✓ WhatsApp + Telegram share
✓ Row Level Security (RLS) on all tables
✓ Auto comment count trigger
✓ Notification when someone likes/comments/follows
✓ Better search (panel + screen)
✓ Trending hashtag chips
✓ Pull to refresh
✓ Loading spinners
✓ Empty state messages

═══════════════════════════════════
UNTUK CODE ON THE GO
═══════════════════════════════════
Edit index.html sahaja.
Semua code dalam 1 fail.
Tiada build step diperlukan.
═══════════════════════════════════
