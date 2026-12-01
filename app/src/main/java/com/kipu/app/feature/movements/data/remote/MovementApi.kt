package com.kipu.app.feature.movements.data.remote

import com.kipu.app.core.network.AuthenticatedSessionProvider
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.kipu.app.feature.movements.domain.model.MovementLineItem
import javax.inject.Inject
import javax.inject.Singleton

sealed interface MovementApiResponse<out T> {
    data class Success<T>(val data: T) : MovementApiResponse<T>
    data class Error(val statusCode: Int, val message: String?) : MovementApiResponse<Nothing>
    data class NetworkFailure(val exception: Throwable) : MovementApiResponse<Nothing>
}

@Serializable
data class RemoteMovementLineItem(
    val position: Int,
    val description: String,
    val quantity: Double,
    @SerialName("amount_minor") val amountMinor: Long,
    val currency: String,
) {
    val item: MovementLineItem get() = MovementLineItem(description, quantity, amountMinor)
}

@Serializable
data class ReplaceMovementLineItemsResponse(val status: String)

@Singleton
class MovementApi @Inject constructor(
    private val httpClient: HttpClient,
    private val sessionProvider: AuthenticatedSessionProvider,
) {
    private val commandJson = Json { encodeDefaults = true; explicitNulls = true }
    private suspend fun getAuthHeader(expectedOwner: String? = null): String? {
        val session = sessionProvider.currentSession() ?: sessionProvider.refreshSession() ?: return null
        if (expectedOwner != null && session.userId.toString() != expectedOwner) return null
        return "Bearer ${session.accessToken}"
    }

    suspend fun replaceLineItems(
        owner: String, transactionId: String, requestId: String, items: List<RemoteMovementLineItem>,
        receiptKey: String? = null,
    ): MovementApiResponse<ReplaceMovementLineItemsResponse> = lineItemsRequest(owner) { auth ->
        httpClient.post("rest/v1/rpc/replace_movement_line_items") {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, auth)
            setBody(buildJsonObject {
                put("p_movement_id", transactionId)
                put("p_request_id", requestId)
                put("p_items", commandJson.encodeToJsonElement(items))
                if (receiptKey != null) put("p_receipt_key", receiptKey)
            })
        }
    }

    internal suspend fun hasReceipt(owner: String, key: String): MovementApiResponse<List<kotlinx.serialization.json.JsonObject>> =
        lineItemsRequest(owner) { auth ->
            httpClient.get("rest/v1/movement_receipt_keys") {
                header(HttpHeaders.Authorization, auth)
                parameter("select", "transaction_id,transactions!inner()")
                parameter("owner_id", "eq.$owner")
                parameter("receipt_key", "eq.$key")
                parameter("transactions.status", "not.in.(VOIDED,FAILED)")
                parameter("limit", 1)
            }
        }

    suspend fun fetchLineItems(owner: String, transactionId: String): MovementApiResponse<List<RemoteMovementLineItem>> =
        lineItemsRequest(owner) { auth ->
            httpClient.get("rest/v1/movement_line_items") {
                header(HttpHeaders.Authorization, auth)
                parameter("select", "position,description,quantity,amount_minor,currency")
                parameter("owner_id", "eq.$owner")
                parameter("transaction_id", "eq.$transactionId")
                parameter("order", "position.asc")
                parameter("limit", MovementLineItem.MAX_ITEMS)
            }
        }

    private suspend inline fun <reified T> lineItemsRequest(
        owner: String, request: (String) -> io.ktor.client.statement.HttpResponse,
    ): MovementApiResponse<T> {
        return try {
            val auth = getAuthHeader(owner) ?: return MovementApiResponse.Error(401, "No active session")
            val response = request(auth)
            if (response.status == HttpStatusCode.OK) MovementApiResponse.Success(response.body<T>())
            else MovementApiResponse.Error(response.status.value, response.body<String>())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            MovementApiResponse.NetworkFailure(failure)
        }
    }

    suspend fun registerTransaction(
        request: RegisterTransactionRequestDto,
        expectedOwner: String? = null,
    ): MovementApiResponse<RegisterTransactionResponseDto> {
        return try {
            val auth = getAuthHeader(expectedOwner) ?: return MovementApiResponse.Error(401, "No active session")
            val rpc = when (request.contractVersion) {
                1 -> "register_transaction_v1"
                2 -> "register_transaction_v2"
                else -> return MovementApiResponse.Error(400, "Unsupported contract version")
            }
            val response = httpClient.post("rest/v1/rpc/$rpc") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, auth)
                setBody(mapOf("p_command" to request))
            }
            when (response.status) {
                HttpStatusCode.OK -> MovementApiResponse.Success(response.body<RegisterTransactionResponseDto>())
                else -> MovementApiResponse.Error(response.status.value, response.body<String>())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MovementApiResponse.NetworkFailure(e)
        }
    }

    suspend fun registerRefund(
        request: RefundTransactionRequestDto,
        expectedOwner: String? = null,
    ): MovementApiResponse<RefundTransactionResponseDto> {
        return try {
            val auth = getAuthHeader(expectedOwner) ?: return MovementApiResponse.Error(401, "No active session")
            val response = httpClient.post("rest/v1/rpc/refund_transaction_v1") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, auth)
                setBody(buildJsonObject { put("p_command", commandJson.encodeToJsonElement(request)) })
            }
            when (response.status) {
                HttpStatusCode.OK -> MovementApiResponse.Success(response.body<RefundTransactionResponseDto>())
                else -> MovementApiResponse.Error(response.status.value, response.body<String>())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MovementApiResponse.NetworkFailure(e)
        }
    }

    suspend fun reviseOrVoidTransaction(
        request: ReviseOrVoidTransactionRequestDto,
        expectedOwner: String? = null,
    ): MovementApiResponse<ReviseOrVoidTransactionResponseDto> {
        return try {
            val auth = getAuthHeader(expectedOwner) ?: return MovementApiResponse.Error(401, "No active session")
            val rpc = when (request.commandType) {
                "REVISE_TRANSACTION" -> "revise_transaction_v1"
                "VOID_TRANSACTION" -> "void_transaction_v1"
                else -> return MovementApiResponse.Error(400, "Unsupported command type: ${request.commandType}")
            }
            val response = httpClient.post("rest/v1/rpc/$rpc") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, auth)
                setBody(buildJsonObject { put("p_command", commandJson.encodeToJsonElement(request)) })
            }
            when (response.status) {
                HttpStatusCode.OK -> MovementApiResponse.Success(response.body<ReviseOrVoidTransactionResponseDto>())
                else -> MovementApiResponse.Error(response.status.value, response.body<String>())
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            MovementApiResponse.NetworkFailure(e)
        }
    }
}
