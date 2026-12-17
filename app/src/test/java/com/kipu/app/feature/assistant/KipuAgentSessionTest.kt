package com.kipu.app.feature.assistant

import android.os.SystemClock
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.LocalOwner
import com.kipu.app.core.session.RemoteSession
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.assistant.data.*
import com.kipu.app.feature.assistant.domain.*
import com.kipu.app.feature.auth.data.AuthSessionVerifier
import com.kipu.app.feature.movements.data.MovementAiConsent
import com.kipu.app.feature.movements.domain.LocalRuleParser
import io.mockk.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class KipuAgentSessionTest {
    private val api = mockk<KipuAgentApi>()
    private val catalogs = mockk<AssistantCatalogs>()
    private val tools = mockk<AssistantToolExecutor>()
    private val consent = mockk<MovementAiConsent>()
    private val coordinator = mockk<SessionCoordinator>()
    private val network = mockk<AuthSessionVerifier>()
    private val parser = mockk<LocalRuleParser>()
    private val session = KipuAgentSession(api, catalogs, tools, consent, coordinator, network, parser)
    private val requests = mutableListOf<AgentRequest>()
    private val owner = "owner"
    private val quota = AssistantQuota(4, 10)
    private val catalog = AgentCatalogs(emptyList(), emptyList(), emptyList(), listOf("PEN", "USD"), "USD")
    private val call = AgentCall("call", "metas", ToolArguments())
    private val snapshot = ToolSnapshot(call.id_llamada, call.herramienta, AssistantToolData.Goals(emptyList()))
    private val progress = mutableListOf<AssistantProgress>()
    private var clock = 100L

    @Before fun setup() {
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { clock }
        every { coordinator.localAccess } returns MutableStateFlow(LocalAccess.Available(owner, RemoteSession.Absent))
        every { coordinator.currentOwner } returns LocalOwner(owner)
        every { consent.enabled(owner) } returns true
        every { network.isOnline() } returns true
        every { parser.explicitCurrency(any()) } returns Currency.USD
        coEvery { catalogs.load(owner, "USD", any()) } returns catalog
        coEvery { tools.execute(owner, call, any(), any()) } returns snapshot
    }

    @After fun teardown() = unmockkStatic(SystemClock::class)

    @Test fun sendsLastTwelveValidMessagesAndPreservesSummariesAcrossThreeRounds() = runTest {
        val history = (1..14).map { AgentMessage("asistente", "Mensaje $it", listOf("Resumen $it")) }
        val latest = AgentMessage("usuario", "Cuánto en dólares")
        val replies = ArrayDeque(listOf(tool("1"), tool("2"), tool("3"), AgentReply.Answer(emptyList(), quota)))
        coEvery { api.turn(owner, capture(requests), any()) } answers { replies.removeFirst() }
        val turn = session.turn(owner, AssistantOrigin.ANALISIS,
            history + AgentMessage("asistente", "private@example.test") + latest, null, onProgress = progress::add)
        assertEquals(AssistantTurn.Answer(emptyList(), List(3) { snapshot }, quota), turn)
        val first = requests.first()
        assertEquals(history.takeLast(11) + latest, first.conversacion)
        assertEquals("analisis", first.pantalla)
        assertEquals(catalog, first.catalogos)
        assertEquals(listOf(null, "1", "2", "3"), requests.map { it.ronda?.turn_token })
        for (request in requests.drop(1)) {
            assertEquals(first, request.copy(ronda = null))
            assertEquals(listOf(snapshot.wireResult()), request.ronda?.resultados)
        }
        assertEquals(listOf(AssistantProgress.SENDING) +
            List(3) { listOf(AssistantProgress.QUERYING, AssistantProgress.CONTINUING) }.flatten(), progress)
    }

    @Test fun usesLimaBusinessDateAndZoneWhenUtcClockHasCrossedMidnight() = runTest {
        val fixedSession = KipuAgentSession(api, catalogs, tools, consent, coordinator, network, parser,
            Clock.fixed(Instant.parse("2026-12-17T00:30:00Z"), ZoneId.of("UTC")))
        val requests = mutableListOf<AgentRequest>()
        coEvery { api.turn(owner, capture(requests), any()) } returnsMany listOf(tool("token"), AgentReply.Answer(emptyList(), quota))

        fixedSession.turn(owner, AssistantOrigin.OTHER, listOf(AgentMessage("usuario", "Ver mis metas")), null,
            onProgress = {})

        assertEquals("2026-12-16", requests.first().fecha_local)
        assertEquals("America/Lima", requests.first().zona_horaria)
        coVerify(exactly = 1) { tools.execute(owner, call, LocalDate.parse("2026-12-16"), ZoneId.of("America/Lima")) }
    }

    @Test fun rejectsFourthRoundWithoutExecutingIt() = runTest {
        val replies = ArrayDeque((1..4).map { tool(it.toString()) })
        coEvery { api.turn(owner, capture(requests), any()) } answers { replies.removeFirst() }
        assertEquals(AssistantTurn.Failed(AssistantError.UNAVAILABLE, null, null), turn())
        coVerify(exactly = 3) { tools.execute(owner, call, any(), any()) }
    }

    @Test fun retryReusesTokenAndExactRequestUntilExpiryThenCanStartFresh() = runTest {
        coEvery { api.turn(owner, capture(requests), any()) } returnsMany listOf(
            tool("token"), AgentReply.Answer(emptyList(), quota)
        )
        var failContinuation = true
        coEvery { api.turn(owner, match { it.ronda != null }, any()) } answers {
            requests.add(secondArg())
            if (failContinuation) throw AgentFailure("TIMEOUT", quota, true)
            AgentReply.Answer(emptyList(), quota)
        }
        val failure = turn() as AssistantTurn.Failed
        assertEquals(AssistantError.TIMEOUT, failure.error)
        assertEquals(quota, failure.quota)
        val pending = requireNotNull(failure.continuation)
        failContinuation = false
        assertEquals(AssistantTurn.Answer(emptyList(), listOf(snapshot), quota), turn(pending))
        assertEquals(requests[1], requests[2])
        clock += 120_000
        assertEquals(AssistantTurn.Failed(AssistantError.TOKEN_EXPIRED, null, null), turn(pending))
        assertEquals(3, requests.size)
        assertEquals(AssistantTurn.Answer(emptyList(), emptyList(), quota), turn())
        assertNull(requests.last().ronda)
        coVerify(exactly = 1) { tools.execute(owner, call, any(), any()) }
    }

    @Test fun mapsQuotaAndStopsWhenConsentOrOwnerChanges() = runTest {
        coEvery { api.quota(owner) } returns quota
        assertEquals(QuotaCheck(quota), session.quota(owner))
        coEvery { api.turn(owner, any(), any()) } throws AgentFailure("QUOTA_EXHAUSTED", quota)
        assertEquals(AssistantTurn.Failed(AssistantError.QUOTA, quota, null), turn())
        coEvery { api.turn(owner, any(), any()) } answers {
            every { consent.enabled(owner) } returns false
            tool("token")
        }
        assertEquals(AssistantTurn.Failed(AssistantError.CONSENT, null, null), turn())
        coVerify(exactly = 0) { tools.execute(any(), any(), any(), any()) }
        every { coordinator.currentOwner } returns LocalOwner("another-owner")
        assertEquals(QuotaCheck(error = AssistantError.SIGN_IN), session.quota(owner))
    }

    @Test fun acceptsAResponseWhenConnectivityDropsAndKeepsAnUnsentContinuation() = runTest {
        coEvery { api.turn(owner, any(), any()) } answers {
            every { network.isOnline() } returns false
            AgentReply.Answer(emptyList(), quota)
        }
        assertEquals(AssistantTurn.Answer(emptyList(), emptyList(), quota), turn())

        every { network.isOnline() } returns true
        coEvery { api.turn(owner, any(), any()) } answers {
            every { network.isOnline() } returns false
            tool("token")
        }
        val failure = turn() as AssistantTurn.Failed
        assertEquals(AssistantError.OFFLINE, failure.error)
        assertEquals("token", failure.continuation?.request?.ronda?.turn_token)
        every { network.isOnline() } returns true
        coEvery { api.turn(owner, any(), any()) } throws AgentFailure("TURN_ALREADY_USED")
        assertEquals(AssistantTurn.Failed(AssistantError.TURN_ALREADY_USED, null, null), turn(failure.continuation))
    }

    @Test fun receiptFailureCanRestoreDraftOnlyBeforeTheRequestStarts() = runTest {
        val attachments = listOf(AgentReceiptImage("image/jpeg", "image", null))
        suspend fun sendReceipt() = session.turn(
            owner, AssistantOrigin.OTHER, listOf(AgentMessage("usuario", "Boleta adjunta")),
            null, attachments, progress::add,
        ) as AssistantTurn.Failed

        coEvery { api.turn(owner, any(), any()) } throws AgentFailure("UNAUTHENTICATED")
        assertTrue(sendReceipt().failedBeforeRequest)

        coEvery { api.turn(owner, any(), any()) } answers {
            thirdArg<() -> Unit>().invoke()
            throw AgentFailure("QUOTA_EXHAUSTED", quota)
        }
        assertFalse(sendReceipt().failedBeforeRequest)
    }

    private fun tool(token: String) = AgentReply.Tools(token, listOf(call))
    private suspend fun turn(pending: PendingContinuation? = null) =
        session.turn(owner, AssistantOrigin.OTHER, listOf(AgentMessage("usuario", "Ver mis metas")),
            pending, onProgress = progress::add)
}
