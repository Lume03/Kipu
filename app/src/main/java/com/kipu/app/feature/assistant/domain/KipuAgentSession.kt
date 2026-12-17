package com.kipu.app.feature.assistant.domain

import android.os.SystemClock
import androidx.annotation.StringRes
import com.kipu.app.R
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.di.LIMA_BUSINESS_ZONE
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.assistant.data.*
import com.kipu.app.feature.auth.data.AuthSessionVerifier
import com.kipu.app.feature.movements.data.MovementAiConsent
import com.kipu.app.feature.movements.domain.LocalRuleParser
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.network.sockets.ConnectTimeoutException
import java.net.ConnectException
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.ZoneId
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject

enum class AssistantError(@StringRes val messageRes: Int) {
    CONSENT(R.string.text_movement_ai_consent_off),
    QUOTA(R.string.assistant_quota_exhausted),
    DAILY_LIMIT(R.string.assistant_daily_limit),
    OFFLINE(R.string.assistant_offline),
    DISABLED(R.string.assistant_disabled),
    TIMEOUT(R.string.assistant_timeout),
    TOKEN_EXPIRED(R.string.assistant_token_expired),
    TURN_ALREADY_USED(R.string.assistant_turn_already_used),
    SIGN_IN(R.string.assistant_sign_in),
    INVALID_MESSAGE(R.string.assistant_invalid_message),
    UNAVAILABLE(R.string.assistant_unavailable),
}

enum class AssistantProgress { IDLE, SENDING, QUERYING, CONTINUING }

internal sealed interface AssistantTurn {
    data class Answer(val blocks: List<JsonObject>, val results: List<ToolSnapshot>, val quota: AssistantQuota) : AssistantTurn
    data class Failed(
        val error: AssistantError,
        val quota: AssistantQuota?,
        val continuation: PendingContinuation?,
        val failedBeforeRequest: Boolean = false,
    ) : AssistantTurn
}

/** Never persist this object. It contains the server token and the exact request bound to it. */
internal data class PendingContinuation(
    val request: AgentRequest,
    val results: List<ToolSnapshot>,
    val rounds: Int,
    val expiresAt: Long,
) {
    fun expired() = SystemClock.elapsedRealtime() >= expiresAt
}

internal data class QuotaCheck(val quota: AssistantQuota? = null, val error: AssistantError? = null)

class KipuAgentSession internal constructor(
    private val api: KipuAgentApi,
    private val catalogs: AssistantCatalogs,
    private val tools: AssistantToolExecutor,
    private val consent: MovementAiConsent,
    private val session: SessionCoordinator,
    private val network: AuthSessionVerifier,
    private val parser: LocalRuleParser,
    private val clock: Clock,
) {
    @Inject
    constructor(
        api: KipuAgentApi,
        catalogs: AssistantCatalogs,
        tools: AssistantToolExecutor,
        consent: MovementAiConsent,
        session: SessionCoordinator,
        network: AuthSessionVerifier,
        parser: LocalRuleParser,
    ) : this(api, catalogs, tools, consent, session, network, parser, Clock.system(LIMA_BUSINESS_ZONE))

    fun observeConsent(owner: String) = consent.observe(owner)

    internal suspend fun quota(owner: String): QuotaCheck = try {
        checkAccess(owner)
        val quota = api.quota(owner)
        checkAccess(owner, requireInternet = false)
        QuotaCheck(quota, quota.code?.let(::mapCode))
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        QuotaCheck((error as? AgentFailure)?.quota, mapError(error))
    }

    internal suspend fun turn(
        owner: String,
        origin: AssistantOrigin,
        messages: List<AgentMessage>,
        continuation: PendingContinuation?,
        attachments: List<AgentReceiptImage>? = null,
        onProgress: (AssistantProgress) -> Unit,
    ): AssistantTurn {
        var pending = continuation
        var requestStarted = false
        return try {
            checkAccess(owner)
            val request = if (pending != null) {
                if (pending.expired()) throw AgentFailure("INVALID_TURN_TOKEN")
                pending.request
            } else {
                val zone = LIMA_BUSINESS_ZONE
                val latest = messages.last().texto
                if (!validAgentText(latest, 1200)) throw AgentFailure("INVALID_REQUEST")
                AgentRequest(
                    messages.dropLast(1).filter { validAgentText(it.texto, 1200) }.takeLast(11) + messages.last(),
                    origin.wireName, LocalDate.now(clock.withZone(LIMA_BUSINESS_ZONE)).toString(), zone.id,
                    catalogs.load(owner, (parser.explicitCurrency(latest) ?: Currency.PEN).name, latest),
                    adjuntos = attachments,
                )
            }
            var current = request
            var rounds = pending?.rounds ?: 0
            val results = pending?.results.orEmpty().toMutableList()
            val usedTokens = mutableSetOf<String>()
            request.ronda?.turn_token?.let(usedTokens::add)
            while (true) {
                checkAccess(owner)
                if (pending?.expired() == true) throw AgentFailure("INVALID_TURN_TOKEN")
                onProgress(if (current.ronda == null) AssistantProgress.SENDING else AssistantProgress.CONTINUING)
                val reply = api.turn(owner, current) { requestStarted = true }
                pending = null
                checkAccess(owner, requireInternet = false)
                when (reply) {
                    is AgentReply.Answer -> return AssistantTurn.Answer(reply.bloques, results, reply.cuota)
                    is AgentReply.Tools -> {
                        if (attachments != null) throw AgentFailure("INVALID_MODEL_OUTPUT")
                        val receivedAt = SystemClock.elapsedRealtime()
                        rounds++
                        if (rounds > 3 || !usedTokens.add(reply.turn_token) || reply.llamadas.size !in 1..4) {
                            throw AgentFailure("INVALID_MODEL_OUTPUT")
                        }
                        onProgress(AssistantProgress.QUERYING)
                        val batch = coroutineScope {
                            reply.llamadas.map { call -> async {
                                tools.execute(owner, call, LocalDate.parse(request.fecha_local), ZoneId.of(request.zona_horaria))
                            } }.awaitAll()
                        }
                        results += batch
                        current = request.copy(ronda = AgentRound(reply.turn_token, batch.map(ToolSnapshot::wireResult)))
                        pending = PendingContinuation(current, results.toList(), rounds, receivedAt + 120_000)
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("Unexpected end of agent turn")
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            val failure = error as? AgentFailure
            val status = mapError(error)
            val recoverable = status == AssistantError.OFFLINE || status == AssistantError.TIMEOUT || failure?.retryable == true
            val failedToConnect = error is UnknownHostException || error is ConnectException || error is ConnectTimeoutException
            AssistantTurn.Failed(
                status, failure?.quota, pending?.takeIf { recoverable && !it.expired() },
                failedBeforeRequest = attachments != null && (!requestStarted || failedToConnect),
            )
        }
    }

    private fun checkAccess(owner: String, requireInternet: Boolean = true) {
        if ((session.localAccess.value as? LocalAccess.Available)?.userId != owner ||
            session.currentOwner?.verifiedUserId != owner) throw AgentFailure("UNAUTHENTICATED")
        if (!consent.enabled(owner)) throw AgentFailure("CONSENT_REQUIRED")
        if (requireInternet && !network.isOnline()) throw AgentFailure("OFFLINE")
    }

    private fun mapError(error: Exception): AssistantError = when {
        error is AgentFailure -> mapCode(error.code)
        error is HttpRequestTimeoutException -> AssistantError.TIMEOUT
        !network.isOnline() -> AssistantError.OFFLINE
        else -> AssistantError.UNAVAILABLE
    }

    private fun mapCode(code: String): AssistantError = when (code) {
        "CONSENT_REQUIRED" -> AssistantError.CONSENT
        "QUOTA_EXHAUSTED" -> AssistantError.QUOTA
        "DAILY_LIMIT" -> AssistantError.DAILY_LIMIT
        "OFFLINE" -> AssistantError.OFFLINE
        "AI_DISABLED" -> AssistantError.DISABLED
        "TIMEOUT" -> AssistantError.TIMEOUT
        "INVALID_TURN_TOKEN" -> AssistantError.TOKEN_EXPIRED
        "TURN_ALREADY_USED" -> AssistantError.TURN_ALREADY_USED
        "UNAUTHENTICATED" -> AssistantError.SIGN_IN
        "INVALID_REQUEST" -> AssistantError.INVALID_MESSAGE
        else -> AssistantError.UNAVAILABLE
    }
}
