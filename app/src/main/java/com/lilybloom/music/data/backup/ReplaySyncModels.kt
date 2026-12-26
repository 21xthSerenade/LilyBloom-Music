package com.lilybloom.music.data.backup

import android.content.Context
import com.lilybloom.music.BuildConfig
import com.lilybloom.music.data.settings.AppSettings
import com.lilybloom.music.data.settings.SearchHistory
import com.lilybloom.music.data.stats.Backup
import com.lilybloom.music.data.stats.BucketMath
import com.lilybloom.music.data.stats.ListeningStats
import com.lilybloom.music.data.stats.PeerListening
import com.lilybloom.music.data.stats.StoredBucket
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Who this install is, as far as sync is concerned. */
data class DeviceIdentity(
    val installId: String,
    val deviceId: String? = null,
    val deviceName: String = "",
    /** The manifest's Drive timestamp when this install adopted [deviceId]. */
    val adoptedManifestAt: String? = null,
)

/** One device's record in Drive, written *after* its months. */
@Serializable
data class DeviceManifest(
    val schema: Int = SCHEMA,
    val deviceId: String,
    val name: String = "",
    val ownerInstall: String = "",
    val updatedAt: Long = 0L,
    val versionName: String = "",
    /** Month → SHA-256 of its canonical bytes. */
    val months: Map<String, String> = emptyMap(),
    /** That device's settings, restored only by restoring as it. */
    val settings: Map<String, Backup.PrefValue> = emptyMap(),
) {
    companion object {
        const val SCHEMA = 1
    }
}

/** A device found in Drive, for the device list and the chooser. */
data class RemoteDevice(
    val deviceId: String,
    val name: String,
    val updatedAt: Long,
    val months: Int,
    val sizeBytes: Long,
    val manifest: DeviceManifest,
)

/** What a sync has to do, worked out from what is here and what is in Drive with no I/O of. */
internal object SyncPlanner {

    data class Push(val upload: List<String>, val delete: List<String>)

    /** This device's months to upload — changed since last uploaded, or missing from Drive. */
    fun push(local: Map<String, String>, synced: Map<String, String>, remote: Set<String>): Push = Push(
        upload = local.filter { (month, hash) -> synced[month] != hash || month !in remote }.keys.sorted(),
        delete = (remote - local.keys).sorted(),
    )

    data class Pull(val download: List<String>, val drop: List<String>)

    /** One other device's months to fetch — listed in its manifest, present in Drive. */
    fun pull(listed: Set<String>, remoteMd5: Map<String, String?>, held: Map<String, String>): Pull {
        val available = listed.filter { it in remoteMd5 }.toSet()
        return Pull(
            download = available.filter { held[it] == null || held[it] != remoteMd5[it] }.sorted(),
            drop = (held.keys - available).sorted(),
        )
    }

    /** Whether another install has restored as this device since this one took it. */
    fun supersededBy(identity: DeviceIdentity, manifest: DeviceManifest?, manifestAt: String?): Boolean =
        manifest != null &&
            manifest.ownerInstall.isNotEmpty() &&
            manifest.ownerInstall != identity.installId &&
            manifestAt != identity.adoptedManifestAt
}
