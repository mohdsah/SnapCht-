// Pengeluar token Agora RTC (AccessToken2). App Certificate kekal di pelayan sahaja (secret Supabase).
// Dibetulkan: tempoh tamat token = 3600 SAAT (bukan cap masa mutlak), semakan sekat (banned), versi pustaka tidak lagi "esm.sh tanpa versi".
import { createClient } from "npm:@supabase/supabase-js@2";
import { RtcTokenBuilder, RtcRole } from "npm:agora-token@^2";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};
const TTL_SECONDS = 3600;

Deno.serve(async (req: Request) => {
  const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
    status, headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  try {
    if (req.method !== "POST") return json({ error: "Method not allowed" }, 405);
    const authHeader = req.headers.get("Authorization");
    if (!authHeader?.startsWith("Bearer ")) return json({ error: "Log masuk diperlukan" }, 401);

    const supabaseUrl = Deno.env.get("SUPABASE_URL");
    const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
    const appId = Deno.env.get("AGORA_APP_ID");
    const appCertificate = Deno.env.get("AGORA_APP_CERTIFICATE");
    if (!supabaseUrl || !anonKey) return json({ error: "Konfigurasi Supabase tidak lengkap" }, 500);
    if (!appId || !appCertificate) return json({ error: "Agora secrets belum ditetapkan" }, 503);

    const supabase = createClient(supabaseUrl, anonKey, {
      global: { headers: { Authorization: authHeader } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: authData, error: authError } = await supabase.auth.getUser();
    if (authError || !authData.user) return json({ error: "Sesi tidak sah" }, 401);
    const user = authData.user;

    // Akaun disekat tidak boleh menyertai siaran
    const { data: prof } = await supabase.from("profiles").select("banned").eq("id", user.id).maybeSingle();
    if (prof?.banned) return json({ error: "Akaun anda disekat" }, 403);

    const body = await req.json();
    const type = body.resource_type;
    const id = body.resource_id;
    const uid = Number(body.uid);
    if (!["live", "voice"].includes(type) || typeof id !== "string" ||
        !/^[0-9a-f-]{36}$/i.test(id) || !Number.isInteger(uid) || uid < 1 || uid > 2147483647) {
      return json({ error: "Parameter tidak sah" }, 400);
    }

    let channel = "";
    let canPublish = false;
    if (type === "live") {
      const { data, error } = await supabase.from("live_sessions")
        .select("channel_name,host_user_id,status").eq("id", id).maybeSingle();
      if (error || !data || data.status !== "live") return json({ error: "Siaran tidak tersedia" }, 404);
      channel = data.channel_name;
      canPublish = data.host_user_id === user.id; // hanya hos boleh menerbitkan video
    } else {
      const { data, error } = await supabase.from("voice_rooms")
        .select("channel_name,status").eq("id", id).maybeSingle();
      if (error || !data || data.status !== "open") return json({ error: "Voice Room tidak tersedia" }, 404);
      channel = data.channel_name;
      canPublish = true; // Alpha: open-mic untuk pengguna yang log masuk
    }

    const role = canPublish ? RtcRole.PUBLISHER : RtcRole.SUBSCRIBER;
    // PENTING: parameter ke-6 dan ke-7 ialah TEMPOH dalam saat (rujukan rasmi Agora), bukan cap masa Unix.
    const token = RtcTokenBuilder.buildTokenWithUid(appId, appCertificate, channel, uid, role, TTL_SECONDS, TTL_SECONDS);
    return json({
      app_id: appId, token, uid,
      expire_at: Math.floor(Date.now() / 1000) + TTL_SECONDS,
      can_publish: canPublish,
    });
  } catch (error) {
    console.error("agora-token error", error);
    return json({ error: "Gagal menyediakan token LIVE" }, 500);
  }
});
