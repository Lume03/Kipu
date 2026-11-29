package com.kipu.app.feature.movements.data

import com.kipu.app.core.network.AuthenticatedSessionProvider
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import javax.inject.Inject
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable

@Serializable
internal data class MovementAiRequest(
    val texto: String,
    val fecha_hoy: String,
    val categorias: List<String>,
    val cuentas: List<String>,
    val moneda: String,
    val cuentas_detalle: List<ActionAiAccount>? = null,
)

@Serializable
internal data class MovementAiQuota(val used: Int, val limit: Int)

@Serializable
internal data class MovementAiSuggestion(
    val tipo: String? = null,
    val monto: Double? = null,
    val categoria: String? = null,
    val cuenta: String? = null,
    val fecha: String? = null,
    val nota: String? = null,
    val confianza: Double? = null,
    val comercio: String? = null,
    val producto: String? = null,
    val comercio_dicho: String? = null,
    val comercio_sugerido: String? = null,
    val dominio_sugerido: String? = null,
    val monto_alternativo: Double? = null,
)

@Serializable
internal data class MovementAiResponse(
    val movimientos: List<MovementAiSuggestion> = emptyList(),
    val quota: MovementAiQuota? = null,
    val code: String? = null,
)

class MovementAiApi @Inject constructor(
    private val http: HttpClient,
    private val sessions: AuthenticatedSessionProvider,
) {
    internal suspend fun quota(owner: String): MovementAiResponse? = quota(owner, "parse-movement")

    internal suspend fun actionQuota(owner: String): MovementAiResponse? = quota(owner, "interpret-action")

    private suspend fun quota(owner: String, endpoint: String): MovementAiResponse? = withTimeoutOrNull(2_500) {
        val session = sessions.currentSession()?.takeIf { it.userId.toString() == owner }
            ?: return@withTimeoutOrNull null
        http.get("functions/v1/$endpoint") {
            header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
        }.body<MovementAiResponse>()
    }

    internal suspend fun parse(owner: String, request: MovementAiRequest): MovementAiResponse? =
        post(owner, "parse-movement", request)

    internal suspend fun interpretAction(owner: String, request: MovementAiRequest): ActionAiResponse? =
        post(owner, "interpret-action", request)

    private suspend inline fun <reified T> post(owner: String, endpoint: String, request: MovementAiRequest): T? = withTimeoutOrNull(9_000) {
        val session = sessions.currentSession()?.takeIf { it.userId.toString() == owner }
            ?: return@withTimeoutOrNull null
        http.post("functions/v1/$endpoint") {
            header(HttpHeaders.Authorization, "Bearer ${session.accessToken}")
            contentType(ContentType.Application.Json)
            setBody(request)
        }.body<T>()
    }
}
