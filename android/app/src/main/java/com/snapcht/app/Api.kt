
package com.snapcht.app

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

class ApiException(message: String, val code: Int = 0) : Exception(message)

/** Semua panggilan ke Supabase (Auth, PostgREST, Storage) melalui HTTP biasa. Tiada kunci rahsia dalam app. */
object Api {
    private lateinit var prefs: SharedPreferences

    var session by mutableStateOf<Session?>(null)
        private set

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private val http = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val uploadHttp = http.newBuilder()
        .writeTimeout(5, TimeUnit.MINUTES)
        .readTimeout(5, TimeUnit.MINUTES)
        .build()

    private val JSON_MT = "application/json".toMediaType()
    private val ANON get() = BuildConfig.SB_ANON_KEY

    fun init(ctx: Context) {
        prefs = ctx.getSharedPreferences(
            "snapcht_session",
            Context.MODE_PRIVATE
        )

        val at = prefs.getString("at", null)
        val uid = prefs.getString("uid", null)

        if (at != null && uid != null) {
            session = Session(
                at,
                prefs.getString("rt", "") ?: "",
                uid,
                prefs.getLong("exp", 0L)
            )
        }
    }

    fun uid(): String? = session?.userId

    private fun setSession(o: JsonObject) {
        val at = o["access_token"]
            ?.jsonPrimitive?.contentOrNull ?: return

        val rt = o["refresh_token"]
            ?.jsonPrimitive?.contentOrNull ?: ""

        val exp = o["expires_in"]
            ?.jsonPrimitive?.longOrNull ?: 3600L

        val userId = o["user"]
            ?.jsonObject
            ?.get("id")
            ?.jsonPrimitive
            ?.contentOrNull ?: return

        val s = Session(
            at,
            rt,
            userId,
            System.currentTimeMillis() / 1000 + exp
        )

        session = s

        prefs.edit()
            .putString("at", at)
            .putString("rt", rt)
            .putString("uid", userId)
            .putLong("exp", s.expiresAt)
            .apply()
    }

    private fun clear() {
        session = null
        prefs.edit().clear().apply()
    }

    private fun parseError(t: String, code: Int): String {
        val msg = runCatching {
            val o = json.parseToJsonElement(t).jsonObject

            listOf(
                "msg",
                "message",
                "error_description",
                "error"
            ).firstNotNullOfOrNull {
                o[it]?.jsonPrimitive?.contentOrNull
            }
        }.getOrNull()

        return when {
            msg == null -> "Ralat ($code)"
            msg.contains("Invalid login", true) ->
                "Email atau kata laluan salah"

            msg.contains("already", true) &&
                msg.contains("regist", true) ->
                "Email sudah didaftarkan"

            msg.contains("not confirmed", true) ->
                "Sila sahkan email anda dahulu"

            msg.contains("rate limit", true) ->
                "Terlalu banyak percubaan, cuba sebentar lagi"

            else -> msg
        }
    }

    private suspend fun ensureFresh() {
        val s = session ?: return

        if (System.currentTimeMillis() / 1000 < s.expiresAt - 60) {
            return
        }

        try {
            val t = call(
                "/auth/v1/token?grant_type=refresh_token",
                "POST",
                buildJsonObject {
                    put("refresh_token", s.refresh)
                }.toString(),
                auth = false
            )

            setSession(json.parseToJsonElement(t).jsonObject)
        } catch (e: Exception) {
            clear()
        }
    }

    private suspend fun call(
        path: String,
        method: String = "GET",
        body: String? = null,
        extra: Map<String, String> = emptyMap(),
        auth: Boolean = true
    ): String = withContext(Dispatchers.IO) {

        if (auth) ensureFresh()

        val bearer = if (auth) {
            session?.access ?: ANON
        } else {
            ANON
        }

        val rb = Request.Builder()
            .url(BuildConfig.SB_URL + path)
            .header("apikey", ANON)
            .header("Authorization", "Bearer $bearer")

        extra.forEach { (k, v) ->
            rb.header(k, v)
        }

        val rbody = body?.toRequestBody(JSON_MT)

        when (method) {
            "POST" -> rb.post(
                rbody ?: "".toRequestBody(JSON_MT)
            )

            "PATCH" -> rb.patch(
                rbody ?: "{}".toRequestBody(JSON_MT)
            )

            "DELETE" -> rb.delete()

            else -> rb.get()
        }

        http.newCall(rb.build()).execute().use { r ->
            val t = r.body?.string().orEmpty()

            if (!r.isSuccessful) {
                throw ApiException(
                    parseError(t, r.code),
                    r.code
                )
            }

            t
        }
    }

    private fun <T> parseList(
        ser: KSerializer<T>,
        t: String
    ): List<T> {
        return json.decodeFromString(
            ListSerializer(ser),
            t
        )
    }

    // ---------- AUTH ----------

    suspend fun signIn(email: String, pass: String) {
        val t = call(
            "/auth/v1/token?grant_type=password",
            "POST",
            buildJsonObject {
                put("email", email)
                put("password", pass)
            }.toString(),
            auth = false
        )

        setSession(json.parseToJsonElement(t).jsonObject)
    }

    /** true = sudah log masuk; false = perlu sahkan email dahulu */
    suspend fun signUp(
        email: String,
        pass: String,
        username: String
    ): Boolean {
        val body = buildJsonObject {
            put("email", email)
            put("password", pass)

            putJsonObject("data") {
                put("username", username)
            }
        }.toString()

        val o = json.parseToJsonElement(
            call("/auth/v1/signup", "POST", body, auth = false)
        ).jsonObject

        if (o["access_token"] == null) return false

        setSession(o)
        return true
    }

    suspend fun signOut() {
        runCatching {
            call("/auth/v1/logout", "POST", "{}")
        }
        clear()
    }

    suspend fun recover(email: String) {
        call(
            "/auth/v1/recover?redirect_to=" +
                URLEncoder.encode(BuildConfig.RESET_URL, "UTF-8"),
            "POST",
            buildJsonObject {
                put("email", email)
            }.toString(),
            auth = false
        )
    }

    suspend fun usernameTaken(u: String): Boolean {
        return json.parseToJsonElement(
            call(
                "/rest/v1/profiles?select=id&username=eq.$u&limit=1",
                auth = false
            )
        ).jsonArray.isNotEmpty()
    }

    // ---------- VIDEO ----------

    suspend fun feed(
        kind: String,
        offset: Int = 0,
        query: String = ""
    ): List<Video> {
        var path =
            "/rest/v1/videos?select=*&limit=20&offset=$offset"

        path += if (kind == "trending") {
            "&order=views.desc"
        } else {
            "&order=created_at.desc"
        }

        val q = query
            .replace(Regex("[,()*%\\\\\"]"), " ")
            .trim()

        if (q.isNotEmpty()) {
            val enc = URLEncoder.encode(q, "UTF-8")
                .replace("+", "%20")

            path +=
                "&or=(description.ilike.*$enc*,title.ilike.*$enc*)"
        }

        if (kind == "following") {
            val ids = followingIds()

            if (ids.isEmpty()) return emptyList()

            path += "&user_id=in.(${ids.joinToString(",")})"
        }

        val t = try {
            call("$path&hidden=eq.false")
        } catch (e: ApiException) {
            if (e.code == 400) call(path) else throw e
        }

        return parseList(Video.serializer(), t)
    }

    suspend fun userVideos(uid: String): List<Video> {
        return parseList(
            Video.serializer(),
            call(
                "/rest/v1/videos?select=*&user_id=eq.$uid" +
                    "&order=created_at.desc&limit=60"
            )
        )
    }

    suspend fun insertVideo(
        url: String,
        caption: String,
        username: String
    ) {
        call(
            "/rest/v1/videos",
            "POST",
            buildJsonObject {
                put("user_id", uid())
                put("username", username)
                put("title", caption.take(100))
                put("description", caption.take(500))
                put("video_url", url)
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    suspend fun deleteVideo(id: String) {
        call("/rest/v1/videos?id=eq.$id", "DELETE")
    }

    suspend fun trackView(id: String) {
        call(
            "/rest/v1/rpc/fn_track_view",
            "POST",
            buildJsonObject {
                put("p_video_id", id)
                put("p_user_id", uid())
            }.toString()
        )
    }

    // ---------- SUKA / KOMEN / LAPOR ----------

    private suspend fun idSet(
        path: String,
        key: String
    ): Set<String> {
        return json.parseToJsonElement(call(path))
            .jsonArray
            .mapNotNull {
                it.jsonObject[key]?.jsonPrimitive?.contentOrNull
            }
            .toSet()
    }

    suspend fun likedIds(): Set<String> {
        return idSet(
            "/rest/v1/liked_videos?select=video_id&user_id=eq.${uid()}",
            "video_id"
        )
    }

    suspend fun like(id: String) {
        call(
            "/rest/v1/liked_videos",
            "POST",
            buildJsonObject {
                put("user_id", uid())
                put("video_id", id)
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    suspend fun unlike(id: String) {
        call(
            "/rest/v1/liked_videos?user_id=eq.${uid()}&video_id=eq.$id",
            "DELETE"
        )
    }

    suspend fun comments(videoId: String): List<Comment> {
        return parseList(
            Comment.serializer(),
            call(
                "/rest/v1/comments?select=id,username,comment_text,created_at" +
                    "&video_id=eq.$videoId&order=created_at.desc&limit=100"
            )
        )
    }

    suspend fun addComment(
        videoId: String,
        username: String,
        text: String
    ) {
        call(
            "/rest/v1/comments",
            "POST",
            buildJsonObject {
                put("video_id", videoId)
                put("user_id", uid())
                put("username", username)
                put("comment_text", text.take(500))
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    suspend fun report(videoId: String, reason: String) {
        try {
            call(
                "/rest/v1/reports",
                "POST",
                buildJsonObject {
                    put("video_id", videoId)
                    put("user_id", uid())
                    put("reason", reason)
                }.toString(),
                mapOf("Prefer" to "return=minimal")
            )
        } catch (e: ApiException) {
            if (e.code != 409) throw e
        }
    }

    // ---------- PROFIL / IKUT ----------

    suspend fun profile(uid: String): Profile? {
        return parseList(
            Profile.serializer(),
            call("/rest/v1/profiles?select=*&id=eq.$uid")
        ).firstOrNull()
    }

    suspend fun profiles(ids: List<String>): List<Profile> {
        return parseList(
            Profile.serializer(),
            call(
                "/rest/v1/profiles?select=id,username,display_name," +
                    "avatar_url,follower_count&id=in.(${ids.joinToString(",")})"
            )
        )
    }

    suspend fun followingIds(): Set<String> {
        return idSet(
            "/rest/v1/followers?select=following_id&follower_id=eq.${uid()}",
            "following_id"
        )
    }

    suspend fun follow(id: String) {
        call(
            "/rest/v1/followers",
            "POST",
            buildJsonObject {
                put("follower_id", uid())
                put("following_id", id)
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    suspend fun unfollow(id: String) {
        call(
            "/rest/v1/followers?follower_id=eq.${uid()}&following_id=eq.$id",
            "DELETE"
        )
    }

    suspend fun updateProfile(
        name: String,
        bio: String,
        location: String,
        avatar: String?
    ) {
        call(
            "/rest/v1/profiles?id=eq.${uid()}",
            "PATCH",
            buildJsonObject {
                put("display_name", name.ifBlank { null })
                put("bio", bio.ifBlank { null })
                put("location", location.ifBlank { null })
                put("avatar_url", avatar)
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    // ---------- SIMPAN ----------

    suspend fun savedIds(): Set<String> {
        return idSet(
            "/rest/v1/saved_videos?select=video_id&user_id=eq.${uid()}",
            "video_id"
        )
    }

    suspend fun save(id: String) {
        call(
            "/rest/v1/saved_videos",
            "POST",
            buildJsonObject {
                put("user_id", uid())
                put("video_id", id)
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    suspend fun unsave(id: String) {
        call(
            "/rest/v1/saved_videos?user_id=eq.${uid()}&video_id=eq.$id",
            "DELETE"
        )
    }

    // ---------- MESEJ ----------

    suspend fun conversations(): List<Convo> {
        val me = uid() ?: return emptyList()

        val list = parseList(
            Msg.serializer(),
            call(
                "/rest/v1/messages?select=id,from_user,to_user,message,created_at" +
                    "&or=(from_user.eq.$me,to_user.eq.$me)" +
                    "&order=created_at.desc&limit=300"
            )
        )

        val seen = LinkedHashMap<String, Msg>()

        for (m in list) {
            val other =
                if (m.from_user == me) m.to_user else m.from_user

            if (other !in seen) {
                seen[other] = m
            }
        }

        return seen.map { (k, m) ->
            Convo(k, m.message, m.from_user == me)
        }
    }

    suspend fun thread(other: String): List<Msg> {
        val me = uid() ?: return emptyList()

        return parseList(
            Msg.serializer(),
            call(
                "/rest/v1/messages?select=id,from_user,to_user,message,created_at" +
                    "&or=(and(from_user.eq.$me,to_user.eq.$other)," +
                    "and(from_user.eq.$other,to_user.eq.$me))" +
                    "&order=created_at.asc&limit=300"
            )
        )
    }

    suspend fun sendMessage(to: String, text: String) {
        call(
            "/rest/v1/messages",
            "POST",
            buildJsonObject {
                put("from_user", uid())
                put("to_user", to)
                put("message", text.take(1000))
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    suspend fun allProfiles(): List<Profile> {
        return parseList(
            Profile.serializer(),
            call(
                "/rest/v1/profiles?select=id,username,display_name," +
                    "avatar_url,follower_count&id=neq.${uid()}" +
                    "&order=created_at.desc&limit=100"
            )
        )
    }

    // ---------- LIVE STREAMING & VOICE ROOM ----------

    suspend fun activeLives(): List<LiveSession> {
        return parseList(
            LiveSession.serializer(),
            call(
                "/rest/v1/live_sessions_active?select=*&order=created_at.desc&limit=50"
            )
        )
    }

    suspend fun activeVoiceRooms(): List<VoiceRoom> {
        return parseList(
            VoiceRoom.serializer(),
            call(
                "/rest/v1/voice_rooms_active?select=*&order=created_at.desc&limit=50"
            )
        )
    }

    /** Jika hos sudah ada siaran aktif, sambung semula. Sesi lapuk ditamatkan dahulu. */
    suspend fun createLive(title: String, username: String): LiveSession {
        val mine = parseList(LiveSession.serializer(),
            call("/rest/v1/live_sessions_active?select=*&host_user_id=eq.${uid()}&limit=1"))
        if (mine.isNotEmpty()) return mine.first()
        runCatching {
            call("/rest/v1/live_sessions?host_user_id=eq.${uid()}&status=eq.live", "PATCH",
                buildJsonObject { put("status", "ended"); put("ended_at", java.time.Instant.now().toString()) }.toString(),
                mapOf("Prefer" to "return=minimal"))
        }
        val channel = "snap_live_" + java.util.UUID.randomUUID().toString().replace("-", "")
        val raw = call("/rest/v1/live_sessions?select=*", "POST", buildJsonObject {
            put("host_user_id", uid()); put("host_username", username)
            put("title", title.take(80)); put("channel_name", channel); put("status", "live")
        }.toString(), mapOf("Prefer" to "return=representation"))
        return json.parseToJsonElement(raw).jsonArray.first()
            .let { json.decodeFromJsonElement(LiveSession.serializer(), it) }
    }

    suspend fun finishLive(id: String) {
        call(
            "/rest/v1/live_sessions?id=eq.$id",
            "PATCH",
            buildJsonObject {
                put("status", "ended")
                put(
                    "ended_at",
                    java.time.Instant.now().toString()
                )
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    suspend fun createVoiceRoom(title: String, username: String): VoiceRoom {
        val mine = parseList(VoiceRoom.serializer(),
            call("/rest/v1/voice_rooms_active?select=*&owner_user_id=eq.${uid()}&limit=1"))
        if (mine.isNotEmpty()) return mine.first()
        runCatching {
            call("/rest/v1/voice_rooms?owner_user_id=eq.${uid()}&status=eq.open", "PATCH",
                buildJsonObject { put("status", "closed"); put("closed_at", java.time.Instant.now().toString()) }.toString(),
                mapOf("Prefer" to "return=minimal"))
        }
        val channel = "snap_voice_" + java.util.UUID.randomUUID().toString().replace("-", "")
        val raw = call("/rest/v1/voice_rooms?select=*", "POST", buildJsonObject {
            put("owner_user_id", uid()); put("owner_username", username)
            put("title", title.take(80)); put("channel_name", channel); put("status", "open")
        }.toString(), mapOf("Prefer" to "return=representation"))
        return json.parseToJsonElement(raw).jsonArray.first()
            .let { json.decodeFromJsonElement(VoiceRoom.serializer(), it) }
    }

    suspend fun finishVoiceRoom(id: String) {
        call(
            "/rest/v1/voice_rooms?id=eq.$id",
            "PATCH",
            buildJsonObject {
                put("status", "closed")
                put(
                    "closed_at",
                    java.time.Instant.now().toString()
                )
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    /** Degupan hos: sebarang kemas kini menetapkan heartbeat_at di pelayan (trigger SQL). */
    suspend fun touchSession(isVideo: Boolean, id: String) {
        val table = if (isVideo) "live_sessions" else "voice_rooms"
        val status = if (isVideo) "live" else "open"
        call("/rest/v1/$table?id=eq.$id", "PATCH",
            buildJsonObject { put("status", status) }.toString(), mapOf("Prefer" to "return=minimal"))
    }

    suspend fun reportLive(liveId: String, reason: String) {
        try {
            call("/rest/v1/live_reports", "POST",
                buildJsonObject { put("live_id", liveId); put("user_id", uid()); put("reason", reason) }.toString(),
                mapOf("Prefer" to "return=minimal"))
        } catch (e: ApiException) { if (e.code != 409) throw e }
    }

    suspend fun agoraJoinToken(
        resourceType: String,
        resourceId: String,
        uid: Int
    ): AgoraJoinInfo {
        val raw = call(
            "/functions/v1/agora-token",
            "POST",
            buildJsonObject {
                put("resource_type", resourceType)
                put("resource_id", resourceId)
                put("uid", uid)
            }.toString()
        )

        val o = json.parseToJsonElement(raw).jsonObject

        return AgoraJoinInfo(
            o["app_id"]?.jsonPrimitive?.contentOrNull
                ?: throw ApiException("Agora App ID tiada"),

            o["token"]?.jsonPrimitive?.contentOrNull
                ?: throw ApiException("Token Agora tiada"),

            o["uid"]?.jsonPrimitive?.intOrNull ?: uid
        )
    }

    suspend fun liveMessages(
        liveId: String
    ): List<LiveChatMessage> {
        return parseList(
            LiveChatMessage.serializer(),
            call(
                "/rest/v1/live_chat_messages?select=*&live_id=eq.$liveId" +
                    "&order=created_at.desc&limit=60"
            )
        )
    }

    suspend fun sendLiveMessage(
        liveId: String,
        username: String,
        message: String
    ) {
        call(
            "/rest/v1/live_chat_messages",
            "POST",
            buildJsonObject {
                put("live_id", liveId)
                put("user_id", uid())
                put("username", username)
                put("message", message.take(300))
            }.toString(),
            mapOf("Prefer" to "return=minimal")
        )
    }

    // ---------- LIVE LIKE & VIEWER STATISTICS ----------

    @kotlinx.serialization.Serializable
    data class LiveStats(
        val viewer_count: Long = 0,
        val like_count: Long = 0,
        val liked_by_me: Boolean = false
    )

    private fun JsonObject.longValue(key: String): Long {
        return this[key]
            ?.jsonPrimitive
            ?.longOrNull ?: 0L
    }

    private fun JsonObject.booleanValue(key: String): Boolean {
        return this[key]
            ?.jsonPrimitive
            ?.booleanOrNull ?: false
    }

    /**
     * Toggle Like LIVE.
     *
     * SQL fn_toggle_live_like sepatutnya memulangkan boolean:
     * true  = pengguna sudah Like
     * false = pengguna sudah Unlike
     */
    suspend fun toggleLiveLike(liveId: String): Boolean {
        if (uid() == null) {
            throw ApiException("Sila log masuk untuk Like LIVE")
        }

        val raw = call(
            "/rest/v1/rpc/fn_toggle_live_like",
            "POST",
            buildJsonObject {
                put("p_live_id", liveId)
            }.toString()
        )

        val result = json.parseToJsonElement(raw)

        return when (result) {
            is JsonPrimitive -> {
                result.booleanOrNull
                    ?: throw ApiException(
                        "Respons Like LIVE tidak sah"
                    )
            }

            is JsonObject -> {
                result["liked_by_me"]
                    ?.jsonPrimitive
                    ?.booleanOrNull
                    ?: result["liked"]
                        ?.jsonPrimitive
                        ?.booleanOrNull
                    ?: throw ApiException(
                        "Respons Like LIVE tidak mengandungi status Like"
                    )
            }

            is JsonArray -> {
                val row = result.firstOrNull()?.jsonObject
                    ?: throw ApiException(
                        "Respons Like LIVE kosong"
                    )

                row["liked_by_me"]
                    ?.jsonPrimitive
                    ?.booleanOrNull
                    ?: row["liked"]
                        ?.jsonPrimitive
                        ?.booleanOrNull
                    ?: throw ApiException(
                        "Respons Like LIVE tidak sah"
                    )
            }

            else -> throw ApiException(
                "Format respons Like LIVE tidak sah"
            )
        }
    }

    /**
     * Heartbeat penonton.
     * Panggil secara berkala ketika pengguna masih menonton LIVE.
     */
    suspend fun liveHeartbeat(liveId: String) {
        if (uid() == null) return

        call(
            "/rest/v1/rpc/fn_live_heartbeat",
            "POST",
            buildJsonObject {
                put("p_live_id", liveId)
            }.toString()
        )
    }

    /**
     * Buang rekod kehadiran penonton apabila keluar LIVE.
     */
    suspend fun leaveLiveViewer(liveId: String) {
        if (uid() == null) return

        call(
            "/rest/v1/rpc/fn_live_leave",
            "POST",
            buildJsonObject {
                put("p_live_id", liveId)
            }.toString()
        )
    }

    /**
     * Ambil jumlah penonton, Like dan status Like pengguna.
     * Menyokong respons JSON object atau JSON array.
     */
    suspend fun liveStats(liveId: String): LiveStats {
        val raw = call(
            "/rest/v1/rpc/fn_live_stats",
            "POST",
            buildJsonObject {
                put("p_live_id", liveId)
            }.toString()
        )

        val element = json.parseToJsonElement(raw)

        val row = when (element) {
            is JsonArray -> {
                element.firstOrNull()?.jsonObject
            }

            is JsonObject -> element

            else -> null
        } ?: return LiveStats()

        return LiveStats(
            viewer_count = row.longValue("viewer_count"),
            like_count = row.longValue("like_count"),
            liked_by_me = row.booleanValue("liked_by_me")
        )
    }

    // ---------- MUAT NAIK VIDEO ----------

    suspend fun videosByIds(
        ids: List<String>
    ): List<Video> {
        if (ids.isEmpty()) return emptyList()

        return parseList(
            Video.serializer(),
            call(
                "/rest/v1/videos?select=*&id=in.(${ids.joinToString(",")})" +
                    "&order=created_at.desc"
            )
        )
    }

    suspend fun uploadVideo(
        ctx: Context,
        uri: Uri,
        total: Long,
        onProgress: (Float) -> Unit
    ): String = withContext(Dispatchers.IO) {

        if (BuildConfig.CLOUD_NAME.isBlank()) {
            throw ApiException("Cloudinary belum ditetapkan")
        }

        val cr = ctx.contentResolver
        val mime = cr.getType(uri) ?: "video/mp4"

        val fileBody = object : RequestBody() {
            override fun contentType() = mime.toMediaType()

            override fun writeTo(sink: BufferedSink) {
                val ins = cr.openInputStream(uri)
                    ?: throw ApiException("Gagal membaca fail")

                ins.use {
                    val src = it.source()
                    val buf = okio.Buffer()
                    var sent = 0L

                    while (true) {
                        val n = src.read(buf, 65536L)

                        if (n == -1L) break

                        sink.write(buf, n)
                        sent += n

                        if (total > 0) {
                            onProgress(
                                (sent.toFloat() / total)
                                    .coerceIn(0f, 1f)
                            )
                        }
                    }
                }
            }
        }

        val form = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "upload_preset",
                BuildConfig.CLOUD_PRESET
            )
            .addFormDataPart(
                "file",
                "video",
                fileBody
            )
            .build()

        val req = Request.Builder()
            .url(
                "https://api.cloudinary.com/v1_1/" +
                    "${BuildConfig.CLOUD_NAME}/video/upload"
            )
            .post(form)
            .build()

        uploadHttp.newCall(req).execute().use { r ->
            val responseText = r.body?.string().orEmpty()

            val o = runCatching {
                json.parseToJsonElement(responseText).jsonObject
            }.getOrNull()

            if (!r.isSuccessful) {
                throw ApiException(
                    o?.get("error")
                        ?.jsonObject
                        ?.get("message")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?: "Muat naik gagal (${r.code})",
                    r.code
                )
            }

            val url = o
                ?.get("secure_url")
                ?.jsonPrimitive
                ?.contentOrNull
                ?: throw ApiException(
                    o?.get("error")
                        ?.jsonObject
                        ?.get("message")
                        ?.jsonPrimitive
                        ?.contentOrNull
                        ?: "Muat naik gagal"
                )

            if (
                Regex(
                    "\\.(mp4|webm)$",
                    RegexOption.IGNORE_CASE
                ).containsMatchIn(url.substringBefore('?'))
            ) {
                url
            } else {
                url.replace(Regex("\\.\\w+$"), ".mp4")
            }
        }
    }

    // ---------- MUAT NAIK AVATAR ----------

    suspend fun uploadAvatar(
        ctx: Context,
        uri: Uri
    ): String = withContext(Dispatchers.IO) {

        val cr = ctx.contentResolver
        val mime = cr.getType(uri) ?: "image/jpeg"

        if (
            mime !in listOf(
                "image/jpeg",
                "image/png",
                "image/webp"
            )
        ) {
            throw ApiException(
                "Gambar mesti JPG, PNG atau WebP"
            )
        }

        val bytes = cr.openInputStream(uri)
            ?.use { it.readBytes() }
            ?: throw ApiException("Gagal membaca gambar")

        if (bytes.size > 2 * 1024 * 1024) {
            throw ApiException("Gambar maksimum 2MB")
        }

        ensureFresh()

        val userId = uid()
            ?: throw ApiException("Sila log masuk dahulu")

        val accessToken = session?.access
            ?: throw ApiException("Session tidak sah")

        val extension = when (mime) {
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            else -> "jpg"
        }

        val path =
            "${userId}/avatar_${System.currentTimeMillis()}.$extension"

        val req = Request.Builder()
            .url(
                "${BuildConfig.SB_URL}/storage/v1/object/avatars/$path"
            )
            .header("apikey", ANON)
            .header("Authorization", "Bearer $accessToken")
            .header("x-upsert", "false")
            .post(
                bytes.toRequestBody(mime.toMediaType())
            )
            .build()

        http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) {
                throw ApiException(
                    parseError(
                        r.body?.string().orEmpty(),
                        r.code
                    ),
                    r.code
                )
            }
        }

        "${BuildConfig.SB_URL}/storage/v1/object/public/avatars/$path"
    }
}
