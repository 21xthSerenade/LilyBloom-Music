package com.lilybloom.music.data.listentogether

import android.content.Context
import android.content.SharedPreferences
import com.lilybloom.music.LilyBloomApplication
import com.lilybloom.music.auth.EncryptedPrefs
import com.lilybloom.music.data.LocalProfileAvatarPayload
import com.lilybloom.music.data.LocalProfileAvatarStore
import java.util.UUID
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json


internal data class PartyIdentity(
    val userId: String,
    val deviceId: String,
    val name: String,
    val avatar: String?,
    val avatarDataUrl: String? = null,
)

/** Identity, pseudonym secret and kick-block state for [ListenTogether]. */
internal class PartyIdentityStore(
    private val json: Json,
    private val prefsProvider: () -> SharedPreferences,
    private val appContextProvider: () -> Context,
) {
    private val prefs: SharedPreferences get() = prefsProvider()
    private val appContext: Context get() = appContextProvider()

    /** Who this device is jamming as, or null if it cannot. */
    fun identity(nickname: String, serverBase: String): PartyIdentity? {
        val store = LilyBloomApplication.authStore
        if (!store.isSignedIn) return null
        val account = store.activeSession ?: return null
        val profile = account.profiles.firstOrNull { it.profileId == account.activeProfileId }
            ?: account.profiles.firstOrNull()
        val name = nickname.trim().takeIf { it.isNotBlank() }
            ?: profile?.name?.takeIf { it.isNotBlank() }
            ?: account.name.takeIf { it.isNotBlank() }
            ?: account.email.substringBefore('@').takeIf { it.isNotBlank() }
            ?: return null
        val secret = pseudonymSecret() ?: return null
        return PartyIdentity(
            userId = PartyPseudonyms.derive(
                secret,
                serverBase,
                "user:${account.accountId}:${profile?.profileId.orEmpty()}",
            ),
            deviceId = PartyPseudonyms.derive(secret, serverBase, "device:${deviceId()}"),
            name = name,
            avatar = profile?.avatar?.takeIf { it.startsWith("http") },
        )
    }

    /** [identity] plus the compressed custom picture, when one is set. */
    suspend fun identityWithAvatar(nickname: String, serverBase: String): PartyIdentity? {
        val base = identity(nickname, serverBase) ?: return null
        return base.copy(
            avatarDataUrl = LocalProfileAvatarPayload.customDataUrl(appContext),
        )
    }

    /** Custom local picture first, then the Google/YouTube profile picture. */
    fun myAvatarModel(): String? =
        LocalProfileAvatarStore.model(appContext) ?: identity("", "")?.avatar

    /** Parties this device was removed from, and when it may ask again. */
    fun recentKicks(): Map<String, Long> {
        val raw = prefs.getString(KEY_KICKED, null) ?: return emptyMap()
        val stored = runCatching {
            json.decodeFromString(MapSerializer(String.serializer(), Long.serializer()), raw)
        }.getOrNull() ?: return emptyMap()
        val now = System.currentTimeMillis()
        val live = stored.filterValues { it > now }
        if (live.size != stored.size) writeKicks(live)
        return live
    }

    private fun writeKicks(entries: Map<String, Long>) {
        if (entries.isEmpty()) {
            prefs.edit().remove(KEY_KICKED).apply()
            return
        }
        val encoded = json.encodeToString(
            MapSerializer(String.serializer(), Long.serializer()),
            entries,
        )
        prefs.edit().putString(KEY_KICKED, encoded).apply()
    }

    /** @see recentKicks */
    fun recordKick(code: String) {
        val normalised = code.filter { it.isLetterOrDigit() }.uppercase()
        if (normalised.isEmpty()) return
        writeKicks(recentKicks() + (normalised to System.currentTimeMillis() + KICK_BLOCK_MS))
    }

    /** Refuses a party this device was recently removed from. */
    fun refuseIfRecentlyKicked(code: String) {
        if (recentKicks().containsKey(code)) {
            throw ListenTogether.PartyException(
                "recently_kicked",
                "Couldn’t let you in — you’ve recently been kicked out of this party.",
            )
        }
    }

    /** This install's identity to the party, independent of who is signed in. */
    private fun deviceId(): String {
        prefs.getString(KEY_DEVICE, null)?.let { return it }
        return UUID.randomUUID().toString().also {
            prefs.edit().putString(KEY_DEVICE, it).apply()
        }
    }

    /** Local derivation key for [PartyPseudonyms]. */
    private fun pseudonymSecret(): String? {
        cachedPseudonymSecret?.let { return it }
        return synchronized(pseudonymSecretLock) {
            cachedPseudonymSecret ?: run {
                val secure = EncryptedPrefs.openSecure(appContext, SECRET_PREFS) ?: return@run null
                PartySecretStore(
                    readSecure = { secure.getString(KEY_PSEUDONYM_SECRET, null) },
                    writeSecureVerified = { value ->
                        secure.edit().putString(KEY_PSEUDONYM_SECRET, value).commit() &&
                            secure.getString(KEY_PSEUDONYM_SECRET, null) == value
                    },
                    readLegacy = { prefs.getString(KEY_PSEUDONYM_SECRET, null) },
                    removeLegacy = { prefs.edit().remove(KEY_PSEUDONYM_SECRET).apply() },
                ).secretOrNull()
            }?.also { cachedPseudonymSecret = it }
        }
    }

    /** Verified pseudonym key; null until first read, and never cached as a failure. */
    @Volatile private var cachedPseudonymSecret: String? = null
    private val pseudonymSecretLock = Any()
}

private const val KEY_DEVICE = "device_id"
private const val KEY_PSEUDONYM_SECRET = "pseudonym_secret"
private const val SECRET_PREFS = "lilybloom_party_secret"
private const val KEY_KICKED = "party_kicked_until"
/** How long a removal keeps this device out of that party. */
private const val KICK_BLOCK_MS = 24L * 60 * 60 * 1000
