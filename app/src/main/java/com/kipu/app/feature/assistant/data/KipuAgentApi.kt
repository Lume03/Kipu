package com.kipu.app.feature.assistant.data

import com.kipu.app.core.network.AuthenticatedSessionProvider
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.movements.data.MovementAiConsent
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import javax.inject.Inject
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

class KipuAgentApi @Inject constructor(
    private val http: HttpClient,
    private val sessions: AuthenticatedSessionProvider,
    private val consent: MovementAiConsent,
    private val coordinator: SessionCoordinator,
) {
    internal suspend fun quota(owner: String): AssistantQuota = exchange(owner, null).let {
        agentJson.decodeFromJsonElement<AgentStatus>(it).quota ?: throw AgentFailure("AI_UNAVAILABLE")
    }

    internal suspend fun turn(owner: String, request: AgentRequest, onRequestStarted: () -> Unit = {}): AgentReply {
        val payload = exchange(owner, request, onRequestStarted)
        return when (payload.string("tipo")) {
            "herramientas" -> agentJson.decodeFromJsonElement<AgentReply.Tools>(payload)
            "respuesta" -> agentJson.decodeFromJsonElement<AgentReply.Answer>(payload)
            else -> throw AgentFailure("INVALID_MODEL_OUTPUT")
        }
    }

    private suspend fun exchange(owner: String, request: AgentRequest?, onRequestStarted: () -> Unit = {}): JsonObject =
        withTimeoutOrNull(if (request?.adjuntos == null) 20_000 else 60_000) {
            val session = (sessions.currentSession() ?: sessions.refreshSession())
                ?.takeIf { it.userId.toString() == owner }
                ?: throw AgentFailure("UNAUTHENTICATED")
            if ((coordinator.localAccess.value as? LocalAccess.Available)?.userId != owner ||
                coordinator.currentOwner?.verifiedUserId != owner) throw AgentFailure("UNAUTHENTICATED")
            if (!consent.enabled(owner)) throw AgentFailure("CONSENT_REQUIRED")
            val endpoint = "functions/v1/kipu-agent"
            val response = if (request == null) http.get(endpoint) {
                header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                header("X-Kipu-AI-Consent", "true")
            } else {
                val body = agentJson.encodeToString(request)
                onRequestStarted()
                http.post(endpoint) {
                    header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
                    header("X-Kipu-AI-Consent", "true")
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            }
            val body = response.bodyAsText()
            if (response.status.value !in 200..299) {
                val problem = runCatching { agentJson.decodeFromString<AgentStatus>(body) }.getOrNull()
                throw AgentFailure(problem?.code ?: "AI_UNAVAILABLE", problem?.quota,
                    problem?.retryable ?: (response.status.value in 500..599))
            }
            agentJson.decodeFromString<JsonObject>(body)
        } ?: throw AgentFailure("TIMEOUT", retryable = true)
}

internal class AgentFailure(
    val code: String,
    val quota: AssistantQuota? = null,
    val retryable: Boolean = false,
) : Exception(code)
