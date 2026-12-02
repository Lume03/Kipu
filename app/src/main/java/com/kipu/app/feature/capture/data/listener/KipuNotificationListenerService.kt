package com.kipu.app.feature.capture.data.listener

import com.kipu.app.core.logging.SecureLog
import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.kipu.app.feature.capture.domain.CaptureAccessGate
import com.kipu.app.feature.capture.domain.CaptureSignal
import com.kipu.app.feature.capture.domain.CaptureSourceCatalog
import com.kipu.app.feature.capture.domain.NotificationCaptureIngress
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@AndroidEntryPoint
class KipuNotificationListenerService : NotificationListenerService() {
    @Inject lateinit var catalog: CaptureSourceCatalog
    @Inject lateinit var gate: CaptureAccessGate
    @Inject lateinit var ingress: NotificationCaptureIngress

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val serial = Mutex()

    private var catchUp: Job? = null

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        sbn ?: return
        val ownerId = gate.currentOwnerId() ?: return
        capture(sbn, ownerId)
    }

    /**
     * While the session is locked or not yet restored (e.g. after Android restarts Kipu) posts are dropped.
     * Each time an owner becomes available, the supported notifications still in the shade are read once;
     * the source fingerprint (key + post time) keeps already captured ones from repeating.
     */
    override fun onListenerConnected() {
        catchUp?.cancel()
        catchUp = scope.launch {
            gate.observeOwnerId().filterNotNull().collect { ownerId ->
                val since = System.currentTimeMillis() - CATCH_UP_WINDOW_MILLIS
                val active = runCatching { activeNotifications }.getOrNull().orEmpty()
                active.filter { it.postTime >= since }.sortedBy { it.postTime }.forEach { capture(it, ownerId) }
            }
        }
    }

    override fun onListenerDisconnected() {
        catchUp?.cancel()
        catchUp = null
    }

    private fun capture(sbn: StatusBarNotification, ownerId: String) {
        val sourcePackage = sbn.packageName
        if (sourcePackage == packageName || !catalog.supportsPackage(sourcePackage)) return
        scope.launch {
            repeat(3) { attempt ->
                try {
                    serial.withLock {
                        ingress.receive(sourcePackage, ownerId) {
                            val notification = sbn.notification
                            val excludedFlags = Notification.FLAG_GROUP_SUMMARY or Notification.FLAG_ONGOING_EVENT
                            if (notification.flags and excludedFlags != 0) return@receive null
                            // Extras are accessed exclusively inside the authorized lazy reader.
                            val extras = notification.extras
                            val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
                            val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
                            val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
                            val content = bigText.ifBlank { text }
                            val provider = catalog.provider(sourcePackage, title, content) ?: return@receive null
                            CaptureSignal(provider, sourcePackage, sbn.key, sbn.postTime, title, content)
                        }
                    }
                    return@launch
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    // Retry transient pre-persistence failures without logging notification contents.
                    if (attempt < 2) delay(1_000L * (attempt + 1))
                    else SecureLog.w("CaptureListener", "Capture ingress retry limit reached")
                }
            }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CATCH_UP_WINDOW_MILLIS = 24 * 60 * 60_000L
    }
}
