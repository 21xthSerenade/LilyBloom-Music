package com.lilybloom.music.data.remoteconfig

import android.content.Context
import android.content.SharedPreferences
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.data.DebugLog
import com.lilybloom.music.data.Http
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class RemoteNotice(val id: String, val title: String, val body: String, val url: String)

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
) {
    val newYearActive: Boolean
        get() = when (newYearMode) {
            "on" -> true
            "off" -> false
            else -> LocalDate.now().let {
                (it.monthValue == 12 && it.dayOfMonth == 31) ||
                    (it.monthValue == 1 && it.dayOfMonth == 1)
            }
        }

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

    private val _state = MutableStateFlow(RemoteConfigState())
    val state: StateFlow<RemoteConfigState> = _state
    private var prefs: SharedPreferences? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun install(context: Context) {
        val store = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = store
        if (store.getString(KEY_INSTALL_ID, null).isNullOrBlank()) {
            store.edit().putString(KEY_INSTALL_ID, UUID.randomUUID().toString()).apply()
        }
        _state.value = parse(store.getString(KEY_CACHE, null)).copy(
            statsOptOut = store.getBoolean(KEY_OPT_OUT, false),
            dismissed = store.getStringSet(KEY_DISMISSED, emptySet()) ?: emptySet(),
        )
        refresh()
    }

    fun refresh() {
        val store = prefs ?: return
        scope.launch {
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
                    _state.value = parse(text).copy(
                        statsOptOut = _state.value.statsOptOut,
                        dismissed = _state.value.dismissed,
                    )
                }
            }.onFailure { DebugLog.d("RemoteConfig", "fetch failed: ${it.message}") }
        }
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
