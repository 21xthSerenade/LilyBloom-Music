package com.lilybloom.music.data.remoteconfig

import android.content.Context
import android.content.SharedPreferences
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.data.DebugLog
import com.lilybloom.music.data.Http
import java.time.LocalDate
import java.util.UUID
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class RemoteNotice(val id: String, val title: String, val body: String, val url: String)

data class RemoteInboxNotice(
    val notice: RemoteNotice,
    val receivedAtMs: Long,
    val read: Boolean = false,
)

data class RemoteConfigState(
    val announcement: RemoteNotice? = null,
    val banner: RemoteNotice? = null,
    val newYearMode: String = "auto",
    val newYearTitle: String = "",
    val newYearBody: String = "",
    val totalUsers: Int = 0,
    val totalDownloads: Int = 0,
    val online: Int = 0,
    val statsOptOut: Boolean = false,
    val dismissed: Set<String> = emptySet(),
    val inbox: List<RemoteInboxNotice> = emptyList(),
) {
    val unreadInboxCount: Int get() = inbox.count { !it.read }

    val newYearActive: Boolean
        get() = when (newYearMode) {
            "on" -> true
            "off" -> false
            else -> LocalDate.now().let {
                (it.monthValue == 12 && it.dayOfMonth == 31) ||
                    (it.monthValue == 1 && it.dayOfMonth == 1)
            }
        }

    val notices: List<RemoteNotice>
        get() = listOfNotNull(
            announcement,
            banner,
            if (newYearActive) RemoteNotice(
                id = "new-year-${LocalDate.now().year}",
                title = newYearTitle.ifBlank { "Happy New Year" },
                body = newYearBody,
                url = "",
            ) else null,
        ).filter { it.title.isNotBlank() || it.body.isNotBlank() }

    /** The one notice to show: announcement, then banner, then the event. */
    val visibleNotice: RemoteNotice?
        get() = listOfNotNull(
            announcement,
            banner,
            if (newYearActive) RemoteNotice(
                id = "new-year-${LocalDate.now().year}",
                title = newYearTitle.ifBlank { "Happy New Year" },
                body = newYearBody,
                url = "",
            ) else null,
        ).firstOrNull { it.id !in dismissed && (it.title.isNotBlank() || it.body.isNotBlank()) }
}

/** Server-driven announcement, banner and event toggles; cached for offline. */
object RemoteConfig {
    private const val ENDPOINT =
        "https://lilybloom-party.21xthserenade.workers.dev/api/config"
    private const val PREFS = "remote_config"
    private const val KEY_CACHE = "cache_json"
    private const val KEY_INSTALL_ID = "install_id"
    private const val KEY_OPT_OUT = "stats_opt_out"
    private const val KEY_DISMISSED = "dismissed_ids"
    private const val KEY_INBOX = "inbox_json"
    private const val POLL_INTERVAL_MS = 180_000L
    private const val INBOX_LIMIT = 50

    private val _state = MutableStateFlow(RemoteConfigState())
    val state: StateFlow<RemoteConfigState> = _state
    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pollJob: Job? = null
    private var refreshJob: Job? = null
    private var lifecycleInstalled = false

    fun install(context: Context) {
        val store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        if (store.getString(KEY_INSTALL_ID, null).isNullOrBlank()) {
            store.edit().putString(KEY_INSTALL_ID, UUID.randomUUID().toString()).apply()
        }
        val cached = parse(store.getString(KEY_CACHE, null)).copy(
            statsOptOut = store.getBoolean(KEY_OPT_OUT, false),
            dismissed = store.getStringSet(KEY_DISMISSED, emptySet()) ?: emptySet(),
            inbox = parseInbox(store.getString(KEY_INBOX, null)),
        )
        _state.value = cached.copy(inbox = mergeInbox(cached.inbox, cached.notices))
        saveInbox()
        installLifecycle()
        refresh()
    }

    fun refresh() {
        val store = prefs ?: return
        if (refreshJob?.isActive == true) return
        refreshJob = scope.launch {
            runCatching {
                val optOut = store.getBoolean(KEY_OPT_OUT, false)
                val body = buildJsonObject {
                    if (!optOut) put("installId", store.getString(KEY_INSTALL_ID, ""))
                    put("platform", "android")
                    put("version", BuildConfig.VERSION_NAME)
                    put("statsOptOut", optOut)
                }.toString().toRequestBody("application/json".toMediaType())
                val request = Request.Builder().url(ENDPOINT).post(body).build()
                Http.client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val text = response.body?.string().orEmpty()
                    if (text.isBlank()) return@use
                    store.edit().putString(KEY_CACHE, text).apply()
                    val parsed = parse(text).copy(
                        statsOptOut = _state.value.statsOptOut,
                        dismissed = _state.value.dismissed,
                    )
                    _state.value = parsed.copy(
                        inbox = mergeInbox(_state.value.inbox, parsed.notices),
                    )
                    saveInbox()
                }
            }.onFailure { DebugLog.d("RemoteConfig", "fetch failed: ${it.message}") }
        }
    }

    private fun installLifecycle() {
        if (lifecycleInstalled) return
        lifecycleInstalled = true
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                refresh()
                pollJob?.cancel()
                pollJob = scope.launch {
                    while (isActive) {
                        delay(POLL_INTERVAL_MS)
                        refresh()
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                pollJob?.cancel()
                pollJob = null
            }
        })
    }

    fun markInboxRead() {
        if (_state.value.inbox.none { !it.read }) return
        _state.value = _state.value.copy(
            inbox = _state.value.inbox.map { it.copy(read = true) },
        )
        saveInbox()
    }

    private fun mergeInbox(
        current: List<RemoteInboxNotice>,
        notices: List<RemoteNotice>,
    ): List<RemoteInboxNotice> {
        val byId = current.associateBy { it.notice.id }.toMutableMap()
        val now = System.currentTimeMillis()
        notices.forEach { notice ->
            val existing = byId[notice.id]
            byId[notice.id] = if (existing == null) {
                RemoteInboxNotice(notice, now, read = false)
            } else {
                existing.copy(notice = notice)
            }
        }
        return byId.values.sortedByDescending { it.receivedAtMs }.take(INBOX_LIMIT)
    }

    private fun parseInbox(text: String?): List<RemoteInboxNotice> {
        if (text.isNullOrBlank()) return emptyList()
        return runCatching {
            (Json.parseToJsonElement(text) as? JsonArray).orEmpty().mapNotNull { element ->
                val obj = element as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (id.isBlank()) return@mapNotNull null
                RemoteInboxNotice(
                    notice = RemoteNotice(
                        id = id,
                        title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                        url = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    ),
                    receivedAtMs = obj["receivedAtMs"]?.jsonPrimitive?.longOrNull ?: 0L,
                    read = obj["read"]?.jsonPrimitive?.booleanOrNull ?: false,
                )
            }.sortedByDescending { it.receivedAtMs }.take(INBOX_LIMIT)
        }.getOrDefault(emptyList())
    }

    private fun saveInbox() {
        val store = prefs ?: return
        val text = buildJsonArray {
            _state.value.inbox.forEach { item ->
                add(buildJsonObject {
                    put("id", item.notice.id)
                    put("title", item.notice.title)
                    put("body", item.notice.body)
                    put("url", item.notice.url)
                    put("receivedAtMs", item.receivedAtMs)
                    put("read", item.read)
                })
            }
        }.toString()
        store.edit().putString(KEY_INBOX, text).apply()
    }

    fun dismiss(id: String) {
        val next = _state.value.dismissed + id
        _state.value = _state.value.copy(dismissed = next)
        prefs?.edit()?.putStringSet(KEY_DISMISSED, next)?.apply()
    }

    fun setStatsOptOut(optOut: Boolean) {
        _state.value = _state.value.copy(statsOptOut = optOut)
        prefs?.edit()?.putBoolean(KEY_OPT_OUT, optOut)?.apply()
        refresh()
    }

    /** New random install ID; the old one is forgotten on this phone. */
    fun resetInstallId() {
        prefs?.edit()?.putString(KEY_INSTALL_ID, UUID.randomUUID().toString())?.apply()
        refresh()
    }

    private fun parse(text: String?): RemoteConfigState {
        if (text.isNullOrBlank()) return RemoteConfigState()
        return runCatching {
            val root = Json.parseToJsonElement(text).jsonObject
            fun notice(key: String): RemoteNotice? {
                val obj = runCatching { root[key]?.jsonObject }.getOrNull() ?: return null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (id.isBlank()) return null
                return RemoteNotice(
                    id = id,
                    title = obj["title"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    body = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                    url = obj["url"]?.jsonPrimitive?.contentOrNull.orEmpty(),
                )
            }
            val event = runCatching {
                root["event"]?.jsonObject?.get("newYear")?.jsonObject
            }.getOrNull()
            val stats = runCatching { root["stats"]?.jsonObject }.getOrNull()
            RemoteConfigState(
                announcement = notice("announcement"),
                banner = notice("banner"),
                newYearMode = event?.get("mode")?.jsonPrimitive?.contentOrNull ?: "auto",
                newYearTitle = event?.get("title")?.jsonPrimitive?.contentOrNull.orEmpty(),
                newYearBody = event?.get("body")?.jsonPrimitive?.contentOrNull.orEmpty(),
                totalUsers = stats?.get("totalUsers")?.jsonPrimitive?.intOrNull ?: 0,
                totalDownloads = stats?.get("totalDownloads")?.jsonPrimitive?.intOrNull ?: 0,
                online = stats?.get("online")?.jsonPrimitive?.intOrNull ?: 0,
            )
        }.getOrDefault(RemoteConfigState())
    }
}
