package com.kipu.app.core.navigation

import android.os.SystemClock
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal interface ActionDraft

@Singleton
class ActionDraftHandoff @Inject constructor(private val session: SessionCoordinator) {
    private data class Entry(val draft: ActionDraft, val ownerId: String, val expiresAt: Long)

    private val entries = mutableMapOf<String, Entry>()
    private val scope = CoroutineScope(Dispatchers.Main.immediate)
    private val lifetimeMillis = TimeUnit.MINUTES.toMillis(10)

    init {
        scope.launch {
            session.localAccess.map { access ->
                when (access) {
                    is LocalAccess.Available -> access.userId
                    is LocalAccess.Protected -> access.userId
                    LocalAccess.NoOwner -> null
                }
            }.distinctUntilChanged().collect { ownerId ->
                synchronized(this@ActionDraftHandoff) {
                    entries.values.removeAll { it.ownerId != ownerId }
                }
            }
        }
    }

    @Synchronized
    internal fun put(draft: ActionDraft, ownerId: String): String? {
        if ((session.localAccess.value as? LocalAccess.Available)?.userId != ownerId) return null
        val now = SystemClock.elapsedRealtime()
        removeExpired(now)
        val id = UUID.randomUUID().toString()
        entries[id] = Entry(draft, ownerId, now + lifetimeMillis)
        scope.launch {
            delay(lifetimeMillis)
            synchronized(this@ActionDraftHandoff) { entries.remove(id) }
        }
        return id
    }

    @Synchronized
    internal fun take(id: String, ownerId: String): ActionDraft? {
        removeExpired(SystemClock.elapsedRealtime())
        if ((session.localAccess.value as? LocalAccess.Available)?.userId != ownerId ||
            entries[id]?.ownerId != ownerId) return null
        return entries.remove(id)?.draft
    }

    private fun removeExpired(now: Long) {
        entries.values.removeAll { it.expiresAt <= now }
    }
}
