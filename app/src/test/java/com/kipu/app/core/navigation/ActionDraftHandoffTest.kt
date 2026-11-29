package com.kipu.app.core.navigation

import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import io.mockk.every
import io.mockk.mockk
import java.time.Duration
import java.util.concurrent.CyclicBarrier
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class ActionDraftHandoffTest {
    private val dispatcher = StandardTestDispatcher()
    private val access = MutableStateFlow<LocalAccess>(LocalAccess.Available("owner", RemoteSession.Absent))
    private val session = mockk<SessionCoordinator> { every { localAccess } returns access }
    private val draft = object : ActionDraft {}
    private lateinit var handoff: ActionDraftHandoff

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        handoff = ActionDraftHandoff(session)
    }

    @After fun tearDown() = Dispatchers.resetMain()

    @Test fun `every put issues a distinct ID and each ID is consumed once`() = runTest {
        val first = put()
        val second = put()
        assertNotEquals(first, second)
        assertSame(draft, handoff.take(first, "owner"))
        assertNull(handoff.take(first, "owner"))
        assertSame(draft, handoff.take(second, "owner"))
    }

    @Test fun `two concurrent consumers of one ID receive the draft once`() = runTest {
        val id = put()
        val ready = CyclicBarrier(2)
        val results = List(2) {
            async(Dispatchers.IO) {
                ready.await(5, java.util.concurrent.TimeUnit.SECONDS)
                handoff.take(id, "owner")
            }
        }.awaitAll()
        assertEquals(listOf(draft), results.filterNotNull())
    }

    @Test fun `a different owner cannot consume the entry`() = runTest {
        val id = put()
        assertNull(handoff.take(id, "other"))
        assertSame(draft, handoff.take(id, "owner"))
    }

    @Test fun `expires at exactly ten minutes`() = runTest {
        val justBefore = put()
        val expires = put()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10).minusMillis(1))
        assertSame(draft, handoff.take(justBefore, "owner"))
        ShadowSystemClock.advanceBy(Duration.ofMillis(1))
        assertNull(handoff.take(expires, "owner"))
    }

    @Test fun `switching accounts clears the previous owner's drafts`() = runTest {
        runCurrent()
        val id = put()
        access.value = LocalAccess.Available("other", RemoteSession.Absent)
        assertNull(handoff.put(draft, "owner"))
        runCurrent()
        val other = put("other")
        assertNull(handoff.take(id, "other"))
        assertSame(draft, handoff.take(other, "other"))
        access.value = LocalAccess.Available("owner", RemoteSession.Absent)
        runCurrent()
        assertNull(handoff.take(id, "owner"))
    }

    private fun put(owner: String = "owner") = requireNotNull(handoff.put(draft, owner))
}
