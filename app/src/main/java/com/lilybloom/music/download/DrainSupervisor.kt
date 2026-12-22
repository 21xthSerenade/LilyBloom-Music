package com.lilybloom.music.download

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Decides how long [DownloadService] lives: when the drain starts. */
internal class DrainSupervisor(
    private val scope: CoroutineScope,
    /** Whether the queue still holds a track that was not fetched. */
    private val hasWork: () -> Boolean,
    /** One full pass of the workers over the queue; returns when it is empty. */
    private val drainPass: suspend () -> Unit,
    /** Keeps the notification current; cancelled with the pass it belongs to. */
    private val reporter: suspend () -> Unit,
    /** `stopSelfResult(startId)` in production; true when it is really stopping. */
    private val stopService: (startId: Int) -> Boolean,
    /** Remove the foreground notification — never stop the service. */
    private val clearNotification: () -> Unit,
) {

    private var drainJob: Job? = null
    private var reporterJob: Job? = null

    /** The newest start request seen. */
    private var latestStartId = 0

    /** Whether a drain pass is in flight. */
    val running: Boolean get() = drainJob?.isActive == true

    /** Whether progress is being reflected into the notification. */
    val reporting: Boolean get() = reporterJob?.isActive == true

    /** The newest start id the service was started with. */
    val startId: Int get() = latestStartId

    /** A start request arrived. */
    fun onStartCommand(startId: Int, drain: Boolean = true) {
        latestStartId = startId
        if (!drain || running) return
        begin()
    }

    /** Start a pass and its reporter together, so neither can exist alone. */
    private fun begin() {
        reporterJob?.cancel()
        reporterJob = scope.launch { reporter() }
        drainJob = scope.launch {
            drainPass()
            finish()
        }
    }

    /** The pass has returned: stop, or carry on. */
    private fun finish() {
        drainJob = null
        if (hasWork()) {
            begin()
            return
        }
        reporterJob?.cancel()
        reporterJob = null
        clearNotification()
        if (!stopService(latestStartId)) begin()
    }

    /** Stop now, whatever the queue says: the user asked for it. */
    fun cancelAll() {
        drainJob?.cancel()
        drainJob = null
        reporterJob?.cancel()
        reporterJob = null
        clearNotification()
        stopService(latestStartId)
    }
}
