package com.snapcht.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Feed : Screen
    data object Auth : Screen
    data object Upload : Screen
    data object LiveHub : Screen
    data class LiveRoom(val id: String, val title: String, val channel: String, val type: String, val isHost: Boolean) : Screen
    data object Chat : Screen
    data class ChatWith(val id: String) : Screen
    data class ProfileOf(val id: String) : Screen
}

class AppVm(app: Application) : AndroidViewModel(app) {
    var screen by mutableStateOf<Screen>(Screen.Feed)
    var loggedIn by mutableStateOf(false); private set
    var me by mutableStateOf<Profile?>(null); private set
    var videos by mutableStateOf<List<Video>>(emptyList()); private set
    var feedKind by mutableStateOf("foryou"); private set
    var feedQuery by mutableStateOf(""); private set
    var loading by mutableStateOf(true); private set
    var startIndex by mutableIntStateOf(0); private set
    var feedVersion by mutableIntStateOf(0); private set
    var liked by mutableStateOf<Set<String>>(emptySet()); private set
    var saved by mutableStateOf<Set<String>>(emptySet()); private set
    var following by mutableStateOf<Set<String>>(emptySet()); private set
    var muted by mutableStateOf(true)
    var update by mutableStateOf<Updater.Info?>(null)
    var message by mutableStateOf<String?>(null)
    val profiles = mutableStateMapOf<String, Profile>()
    private var loadingMore = false
    private var endReached = false

    init { viewModelScope.launch { Api.init(getApplication()); refreshSession(); checkUpdate() } }

    private suspend fun refreshSession() {
        loggedIn = Api.session != null
        val uid = Api.uid()
        if (uid != null) runCatching {
            me = Api.profile(uid)?.also { profiles[uid] = it }
            liked = Api.likedIds(); saved = Api.savedIds(); following = Api.followingIds()
        }
        loadFeedInternal(feedKind.takeIf { it != "custom" } ?: "foryou")
    }

    fun afterAuth() { viewModelScope.launch { refreshSession(); screen = Screen.Feed } }

    fun signOut() {
        viewModelScope.launch {
            Api.signOut(); loggedIn = false; me = null; liked = emptySet(); saved = emptySet(); following = emptySet()
            feedQuery = ""; loadFeedInternal("foryou"); screen = Screen.Feed
        }
    }

    fun reloadMe() {
        viewModelScope.launch { Api.uid()?.let { u -> runCatching { me = Api.profile(u)?.also { profiles[u] = it } } } }
    }

    fun loadFeed(kind: String) { viewModelScope.launch { loadFeedInternal(kind) } }

    fun search(q: String) { feedQuery = q.trim(); viewModelScope.launch { loadFeedInternal(feedKind.takeIf { it != "custom" } ?: "foryou") } }

    private suspend fun loadFeedInternal(kind: String) {
        feedKind = kind; loading = true; endReached = false
        try {
            videos = Api.feed(kind, 0, feedQuery); startIndex = 0; feedVersion++
            ensureProfiles(videos.map { it.user_id })
        } catch (e: Exception) { message = e.message } finally { loading = false }
    }

    fun loadMore() {
        if (loadingMore || endReached || feedKind == "custom") return
        loadingMore = true
        viewModelScope.launch {
            try {
                val more = Api.feed(feedKind, videos.size, feedQuery).filter { n -> videos.none { it.id == n.id } }
                if (more.isEmpty()) endReached = true else { videos = videos + more; ensureProfiles(more.map { it.user_id }) }
            } catch (_: Exception) { } finally { loadingMore = false }
        }
    }

    suspend fun ensureProfiles(ids: List<String>) {
        val need = ids.distinct().filter { it !in profiles }
        if (need.isEmpty()) return
        runCatching { Api.profiles(need).forEach { profiles[it.id] = it } }
    }

    fun openList(list: List<Video>, index: Int) {
        viewModelScope.launch {
            videos = list; startIndex = index; feedKind = "custom"; feedVersion++
            ensureProfiles(list.map { it.user_id }); screen = Screen.Feed
        }
    }

    fun requireLogin(): Boolean {
        if (loggedIn) return true
        message = "Sila log masuk atau daftar dahulu"; screen = Screen.Auth
        return false
    }

    private fun applyLike(id: String, on: Boolean) {
        liked = if (on) liked + id else liked - id
        videos = videos.map { if (it.id == id) it.copy(likes = (it.likes + if (on) 1 else -1).coerceAtLeast(0)) else it }
    }

    fun toggleLike(v: Video) {
        if (!requireLogin()) return
        val on = v.id !in liked
        applyLike(v.id, on)
        viewModelScope.launch {
            try { if (on) Api.like(v.id) else Api.unlike(v.id) }
            catch (e: Exception) { applyLike(v.id, !on); message = e.message }
        }
    }

    fun toggleSave(v: Video) {
        if (!requireLogin()) return
        val on = v.id !in saved
        saved = if (on) saved + v.id else saved - v.id
        if (on) message = "🔖 Disimpan"
        viewModelScope.launch {
            try { if (on) Api.save(v.id) else Api.unsave(v.id) }
            catch (e: Exception) { saved = if (on) saved - v.id else saved + v.id; message = e.message }
        }
    }

    fun toggleFollow(userId: String) {
        if (!requireLogin()) return
        val on = userId !in following
        fun apply(f: Boolean) {
            following = if (f) following + userId else following - userId
            profiles[userId]?.let { profiles[userId] = it.copy(follower_count = (it.follower_count + if (f) 1 else -1).coerceAtLeast(0)) }
        }
        apply(on)
        viewModelScope.launch {
            try { if (on) Api.follow(userId) else Api.unfollow(userId) }
            catch (e: Exception) { apply(!on); message = e.message }
        }
    }

    fun deleteVideo(v: Video) {
        viewModelScope.launch {
            try { Api.deleteVideo(v.id); videos = videos.filter { it.id != v.id }; message = "🗑️ Video dipadam" }
            catch (e: Exception) { message = e.message }
        }
    }

    fun checkUpdate(manual: Boolean = false) {
        viewModelScope.launch {
            val i = Updater.check()
            if (i != null) update = i else if (manual) message = "✅ Anda sudah guna versi terkini (${BuildConfig.VERSION_NAME})"
        }
    }

    fun trackView(id: String) { viewModelScope.launch { runCatching { Api.trackView(id) } } }
}
