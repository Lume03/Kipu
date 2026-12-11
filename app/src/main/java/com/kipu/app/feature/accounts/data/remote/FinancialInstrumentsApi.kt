package com.kipu.app.feature.accounts.data.remote

import com.kipu.app.core.network.AuthenticatedSessionProvider
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.serialization.json.*
import javax.inject.Inject
import javax.inject.Singleton

sealed interface FinancialApiResponse<out T> {
    data class Success<T>(val data: T) : FinancialApiResponse<T>
    data class Error(val statusCode: Int, val message: String?) : FinancialApiResponse<Nothing>
    data class NetworkFailure(val exception: Throwable) : FinancialApiResponse<Nothing>
}

@Singleton
class FinancialInstrumentsApi @Inject constructor(
    private val httpClient: HttpClient,
    private val sessionProvider: AuthenticatedSessionProvider,
) {
    private suspend fun getAuthHeader(expectedOwner: String? = null): String? {
        val session = sessionProvider.currentSession() ?: sessionProvider.refreshSession() ?: return null
        if (expectedOwner != null && session.userId.toString() != expectedOwner) return null
        return "Bearer ${session.accessToken}"
    }

    suspend fun createAccount(request: CreateAccountRequestDto, expectedOwner: String? = null): FinancialApiResponse<CommandResponseDto> {
        return callRpc("create_account_v1", request, expectedOwner)
    }

    suspend fun registerCard(request: RegisterCardRequestDto, expectedOwner: String? = null): FinancialApiResponse<CommandResponseDto> {
        return callRpc({
            if (request.openingDebtMinor == null) "register_card_v1" else "register_card_with_opening_v1"
        }, request, expectedOwner)
    }

    suspend fun updateAppearance(request: UpdateAppearanceRequestDto, expectedOwner: String? = null): FinancialApiResponse<CommandResponseDto> {
        return callRpc("update_instrument_appearance_v1", request, expectedOwner)
    }

    suspend fun updateDebitCardIdentity(request: UpdateDebitCardIdentityRequestDto, expectedOwner: String? = null): FinancialApiResponse<CommandResponseDto> {
        return callRpc("update_debit_card_identity_v1", request, expectedOwner)
    }

    suspend fun setArchived(request: SetArchivedRequestDto, expectedOwner: String? = null): FinancialApiResponse<CommandResponseDto> {
        return callRpc("set_instrument_archived_v1", request, expectedOwner)
    }

    suspend fun deleteInstrument(request: DeleteInstrumentRequestDto, expectedOwner: String): FinancialApiResponse<CommandResponseDto> =
        callRpc("delete_financial_instrument_v1", request, expectedOwner)

    suspend fun deleteUnusedCard(request: DeleteUnusedCardRequestDto, expectedOwner: String? = null): FinancialApiResponse<CommandResponseDto> {
        return callRpc("delete_unused_card_v1", request, expectedOwner)
    }

    suspend fun recordOpeningAdjustment(request: RecordOpeningAdjustmentRequestDto, expectedOwner: String? = null,
        creditLiability: Boolean = false): FinancialApiResponse<CommandResponseDto> {
        val rpc = if (creditLiability) "record_credit_opening_adjustment_v1" else "record_opening_adjustment_v1"
        return callRpc(rpc, request, expectedOwner)
    }

    suspend fun registerCreditPurchase(request: CreditCommandRequestDto, expectedOwner: String? = null): FinancialApiResponse<CreditCommandResponseDto> {
        return callRpc("register_transaction_v1", request, expectedOwner)
    }

    suspend fun allocateCreditPayment(request: CreditCommandRequestDto, expectedOwner: String? = null): FinancialApiResponse<CreditCommandResponseDto> {
        return callRpc("allocate_credit_payment_v1", request, expectedOwner)
    }

    suspend fun updatePersonalTea(request: UpdatePersonalTeaRequestDto, expectedOwner: String? = null): FinancialApiResponse<PersonalTeaCommandResponseDto> {
        return callRpc("update_card_personal_tea_v1", request, expectedOwner)
    }

    suspend fun updateCreditCardTerms(request: UpdateCreditCardTermsRequestDto, expectedOwner: String? = null): FinancialApiResponse<PersonalTeaCommandResponseDto> {
        return callRpc("update_credit_card_terms_v1", request, expectedOwner)
    }

    suspend fun fetchCreditProducts(): FinancialApiResponse<List<CreditProductCatalogDto>> {
        return try {
            val auth = getAuthHeader() ?: return FinancialApiResponse.Error(401, "No active session")
            val response = httpClient.get("rest/v1/credit_products") {
                header(HttpHeaders.Authorization, auth)
                url {
                    parameters.append(
                        "select",
                        "id,institution_code,product_name,card_network,reference_tea_bps,reference_tea_pen_min_bps,reference_tea_pen_max_bps,reference_tea_usd_min_bps,reference_tea_usd_max_bps,published_tea_summary,published_tcea_summary,membership_fee_pen_minor,membership_fee_usd_minor,membership_condition,source_url,verification_status,catalog_as_of,effective_from,effective_to",
                    )
                    parameters.append("is_catalog_listed", "eq.true")
                    parameters.append("order", "institution_code.asc,product_name.asc")
                }
            }
            when (response.status) {
                HttpStatusCode.OK -> FinancialApiResponse.Success(response.body())
                else -> FinancialApiResponse.Error(response.status.value, response.body<String>())
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            FinancialApiResponse.NetworkFailure(e)
        }
    }

    suspend fun fetchCreditUtilizationNotifications(cardId: String? = null): FinancialApiResponse<List<CreditUtilizationNotificationDto>> {
        return try {
            val auth = getAuthHeader() ?: return FinancialApiResponse.Error(401, "No active session")
            val response = httpClient.get("rest/v1/app_notifications") {
                header(HttpHeaders.Authorization, auth)
                url {
                    parameters.append(
                        "select",
                        "id,title,body,notification_type,reference_entity_type,reference_entity_id,is_read,created_at,event_key",
                    )
                    parameters.append("notification_type", "eq.CREDIT_UTILIZATION_THRESHOLD_CROSSED")
                    parameters.append("reference_entity_type", "eq.CARD")
                    parameters.append("is_read", "eq.false")
                    if (cardId != null) parameters.append("reference_entity_id", "eq.$cardId")
                    parameters.append("order", "created_at.desc")
                }
            }
            when (response.status) {
                HttpStatusCode.OK -> FinancialApiResponse.Success(response.body())
                else -> FinancialApiResponse.Error(response.status.value, response.body<String>())
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            FinancialApiResponse.NetworkFailure(e)
        }
    }

    suspend fun pullChanges(request: PullChangesRequestDto, expectedOwner: String? = null): FinancialApiResponse<PullChangesResponseDto> {
        return try {
            val auth = getAuthHeader(expectedOwner) ?: return FinancialApiResponse.Error(401, "No active session")
            val response = httpClient.post("rest/v1/rpc/pull_financial_changes_v1") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, auth)
                setBody(request)
            }
            when (response.status) {
                HttpStatusCode.OK -> {
                    val page = response.body<PullChangesResponseDto>()
                    // The deployed financial projection omits transaction_links. Read the existing
                    // owner-scoped REST relation before committing a page, never infer a purchase.
                    val refunds = page.changes.filter {
                        it.entityType.uppercase() in setOf("TRANSACTION", "MOVEMENT") &&
                            it.payload?.jsonObject?.get("operation_kind")?.jsonPrimitive?.content == "REFUND"
                    }
                    if (refunds.isEmpty()) return FinancialApiResponse.Success(page)
                    val links = httpClient.get("rest/v1/transaction_links") {
                        header(HttpHeaders.Authorization, auth)
                        url {
                            parameters.append("select", "source_transaction_id,target_transaction_id")
                            parameters.append("link_type", "eq.REFUND")
                            expectedOwner?.let { parameters.append("user_id", "eq.$it") }
                            parameters.append("target_transaction_id", "in.(${refunds.joinToString(",") { it.entityId }})")
                        }
                    }
                    if (links.status != HttpStatusCode.OK) return FinancialApiResponse.Error(links.status.value, "Refund links unavailable")
                    val byRefund = links.body<JsonArray>().associate {
                        it.jsonObject.getValue("target_transaction_id").jsonPrimitive.content to
                            it.jsonObject.getValue("source_transaction_id")
                    }
                    if (refunds.any { it.entityId !in byRefund && it.payload?.jsonObject?.get("statement_historical")?.jsonPrimitive?.booleanOrNull != true })
                        return FinancialApiResponse.Error(409, "Refund link missing")
                    FinancialApiResponse.Success(page.copy(changes = page.changes.map { change ->
                        val purchase = byRefund[change.entityId]
                        if (purchase == null) change else change.copy(payload = JsonObject(requireNotNull(change.payload).jsonObject +
                            ("refund_purchase_id" to purchase)))
                    }))
                }
                else -> FinancialApiResponse.Error(response.status.value, response.body<String>())
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            FinancialApiResponse.NetworkFailure(e)
        }
    }

    private suspend inline fun <reified T, reified R> callRpc(
        rpcName: () -> String,
        request: T,
        expectedOwner: String?,
    ): FinancialApiResponse<R> {
        return try {
            val auth = getAuthHeader(expectedOwner) ?: return FinancialApiResponse.Error(401, "No active session")
            val response = httpClient.post("rest/v1/rpc/${rpcName()}") {
                contentType(ContentType.Application.Json)
                header(HttpHeaders.Authorization, auth)
                setBody(mapOf("p_command" to request))
            }
            when (response.status) {
                HttpStatusCode.OK -> FinancialApiResponse.Success(response.body<R>())
                else -> FinancialApiResponse.Error(response.status.value, response.body<String>())
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            FinancialApiResponse.NetworkFailure(e)
        }
    }

    private suspend inline fun <reified T, reified R> callRpc(
        rpcName: String,
        request: T,
        expectedOwner: String?,
    ): FinancialApiResponse<R> = callRpc({ rpcName }, request, expectedOwner)
}
