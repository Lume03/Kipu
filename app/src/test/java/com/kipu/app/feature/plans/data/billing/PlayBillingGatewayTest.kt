package com.kipu.app.feature.plans.data.billing

import android.app.Activity
import android.app.Application
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.ProductDetailsResponseListener
import com.android.billingclient.api.PurchasesResponseListener
import com.android.billingclient.api.QueryProductDetailsResult
import com.kipu.app.feature.plans.domain.model.BillingProduct
import com.kipu.app.feature.plans.domain.model.BillingProductKind
import com.kipu.app.feature.plans.domain.model.BillingPurchaseRequest
import com.kipu.app.feature.plans.domain.model.CommercialOption
import com.kipu.app.feature.plans.domain.model.EphemeralPurchaseToken
import com.kipu.app.feature.plans.domain.model.LocalizedBillingOffer
import com.kipu.app.feature.plans.domain.model.StorePurchaseState
import com.kipu.app.feature.plans.domain.model.StorePurchaseUpdate
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class PlayBillingGatewayTest {
    @Test
    fun mapsOnlyTheThreeServerCatalogPlanTypesToPlayProductKinds() {
        val monthly = BillingProduct.fromCatalog("m", "kipu_pro_monthly", "monthly", "Monthly", "PRO_MONTHLY")
        val annual = BillingProduct.fromCatalog("a", "kipu_pro_annual", "annual", "Annual", "PRO_ANNUAL")
        val lifetime = BillingProduct.fromCatalog("l", "kipu_pro_lifetime", null, "Lifetime", "PRO_LIFETIME")

        assertEquals(CommercialOption.MONTHLY, monthly?.option)
        assertEquals(BillingProductKind.SUBSCRIPTION, monthly?.kind)
        assertEquals(CommercialOption.ANNUAL, annual?.option)
        assertEquals(BillingProductKind.SUBSCRIPTION, annual?.kind)
        assertEquals(CommercialOption.LIFETIME, lifetime?.option)
        assertEquals(BillingProductKind.ONE_TIME, lifetime?.kind)
        assertNull(BillingProduct.fromCatalog("free", "free", null, "Free", "FREE"))
        assertNull(BillingProduct.fromCatalog("l", "kipu_pro_lifetime", "annual", "Lifetime", "PRO_LIFETIME"))
    }

    @Test
    fun purchaseCallbacksRequireBackendVerificationAndPendingNeverDoes() {
        val ephemeral = EphemeralPurchaseToken("provider-token-secret")
        val purchased = StorePurchaseUpdate("kipu_pro_monthly", ephemeral, StorePurchaseState.PURCHASED)
        val pending = StorePurchaseUpdate("kipu_pro_monthly", ephemeral, StorePurchaseState.PENDING)

        assertTrue(purchased.requiresBackendVerification)
        assertFalse(pending.requiresBackendVerification)
        assertFalse(purchased.toString().contains("provider-token-secret"))
        assertFalse(ephemeral.toString().contains("provider-token-secret"))
        assertFalse(BillingPurchaseRequest("kipu_pro_monthly", ephemeral).toString().contains("provider-token-secret"))
        assertNotNull(purchased.purchaseToken)
    }

    @Test
    fun launchPurchaseAllowsOneTimeOfferWithNullOfferTokenAndRejectsMissingOffer() = runTest {
        val ok = BillingResult.newBuilder().setResponseCode(BillingClient.BillingResponseCode.OK).build()
        val client = mockk<BillingClient>(relaxed = true)
        every { client.isReady } returns true

        val nullTokenOffer = mockk<ProductDetails.OneTimePurchaseOfferDetails> {
            every { formattedPrice } returns "S/ 49.99"
            every { priceCurrencyCode } returns "PEN"
            every { offerToken } returns null
        }
        val detailsWithNullToken = mockk<ProductDetails>(relaxed = true) {
            every { productId } returns "kipu_pro_lifetime"
            every { oneTimePurchaseOfferDetailsList } returns listOf(nullTokenOffer)
            every { oneTimePurchaseOfferDetails } returns nullTokenOffer
        }
        val detailsWithoutOffer = mockk<ProductDetails>(relaxed = true) {
            every { productId } returns "kipu_pro_lifetime"
            every { oneTimePurchaseOfferDetailsList } returns emptyList()
            every { oneTimePurchaseOfferDetails } returns null
        }
        var currentDetails = detailsWithNullToken
        every { client.queryProductDetailsAsync(any(), any()) } answers {
            secondArg<ProductDetailsResponseListener>().onProductDetailsResponse(
                ok,
                QueryProductDetailsResult.create(listOf(currentDetails), emptyList()),
            )
        }
        val capturedFlow = slot<BillingFlowParams>()
        every { client.launchBillingFlow(any(), capture(capturedFlow)) } returns ok

        val gateway = PlayBillingGateway(connectionTimeoutMillis = 500L) { client }
        val lifetimeOffer = LocalizedBillingOffer(
            product = BillingProduct("l", "kipu_pro_lifetime", null, "Lifetime", CommercialOption.LIFETIME, BillingProductKind.ONE_TIME),
            formattedPrice = "S/ 49.99",
            currencyCode = "PEN",
            offerToken = null,
            trialPeriodDays = null,
            renewalPeriod = null,
        )

        gateway.launchPurchase(mockk<Activity>(relaxed = true), lifetimeOffer, "obfuscated-account")
        verify(exactly = 1) { client.launchBillingFlow(any(), any()) }
        assertNull((capturedFlow.captured.zzk().single() as BillingFlowParams.ProductDetailsParams).zzb())

        currentDetails = detailsWithoutOffer
        try {
            gateway.launchPurchase(mockk<Activity>(relaxed = true), lifetimeOffer, "obfuscated-account")
            fail("Expected BillingUnavailableException when one-time offer is absent")
        } catch (_: BillingUnavailableException) {
        }
    }

    @Test
    fun ensureConnectedGuardsDuplicateCallbacksFailsOnDisconnectAndTimesOutReleasingMutex() = runTest {
        val ok = BillingResult.newBuilder().setResponseCode(BillingClient.BillingResponseCode.OK).build()
        val client = mockk<BillingClient>(relaxed = true)
        var ready = false
        every { client.isReady } answers { ready }
        every { client.queryPurchasesAsync(any(), any()) } answers {
            secondArg<PurchasesResponseListener>().onQueryPurchasesResponse(ok, emptyList())
        }

        var attempt = 0
        every { client.startConnection(any()) } answers {
            val listener = firstArg<BillingClientStateListener>()
            when (attempt++) {
                0 -> {
                    ready = true
                    listener.onBillingSetupFinished(ok)
                    listener.onBillingSetupFinished(ok)
                }
                1 -> listener.onBillingServiceDisconnected()
                2 -> Unit // Never invokes callbacks to exercise timeout
                else -> {
                    ready = true
                    listener.onBillingSetupFinished(ok)
                }
            }
        }

        val gateway = PlayBillingGateway(connectionTimeoutMillis = 100L) { client }

        assertEquals(emptyList<StorePurchaseUpdate>(), gateway.recoverPurchaseUpdates())

        ready = false
        try {
            gateway.recoverPurchaseUpdates()
            fail("Expected BillingUnavailableException on disconnect during setup")
        } catch (_: BillingUnavailableException) {
        }

        try {
            gateway.recoverPurchaseUpdates()
            fail("Expected BillingUnavailableException on setup timeout")
        } catch (_: BillingUnavailableException) {
        }

        assertEquals(emptyList<StorePurchaseUpdate>(), gateway.recoverPurchaseUpdates())
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun readyClientWithoutProductDetailsCallbackTimesOutAndPreservesCancellation() = runTest {
        val ok = BillingResult.newBuilder().setResponseCode(BillingClient.BillingResponseCode.OK).build()
        val client = mockk<BillingClient>(relaxed = true)
        every { client.isReady } returns true
        val capturedListeners = mutableListOf<ProductDetailsResponseListener>()
        every { client.queryProductDetailsAsync(any(), any()) } answers {
            capturedListeners += secondArg<ProductDetailsResponseListener>()
        }

        val gateway = PlayBillingGateway(connectionTimeoutMillis = 500L, queryTimeoutMillis = 100L) { client }
        val product = BillingProduct("a", "kipu_pro_annual", "annual", "Annual", CommercialOption.ANNUAL, BillingProductKind.SUBSCRIPTION)

        try {
            gateway.queryOffers(listOf(product))
            fail("Expected BillingUnavailableException when queryProductDetailsAsync never calls back")
        } catch (_: BillingUnavailableException) {
        }
        // A late callback arriving after timeout must be ignored safely.
        capturedListeners.single().onProductDetailsResponse(ok, QueryProductDetailsResult.create(emptyList(), emptyList()))

        var completionCause: Throwable? = null
        val job = launch { gateway.queryOffers(listOf(product)) }
        job.invokeOnCompletion { completionCause = it }
        runCurrent()
        assertTrue(job.isActive)
        job.cancel()
        runCurrent()
        assertTrue(completionCause is CancellationException && completionCause !is TimeoutCancellationException)
        capturedListeners.last().onProductDetailsResponse(ok, QueryProductDetailsResult.create(emptyList(), emptyList()))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun readyClientWithoutPurchasesCallbackTimesOutAndPreservesCancellation() = runTest {
        val ok = BillingResult.newBuilder().setResponseCode(BillingClient.BillingResponseCode.OK).build()
        val client = mockk<BillingClient>(relaxed = true)
        every { client.isReady } returns true
        val capturedListeners = mutableListOf<PurchasesResponseListener>()
        every { client.queryPurchasesAsync(any(), any()) } answers {
            capturedListeners += secondArg<PurchasesResponseListener>()
        }

        val gateway = PlayBillingGateway(connectionTimeoutMillis = 500L, queryTimeoutMillis = 100L) { client }

        try {
            gateway.requeryPurchases()
            fail("Expected BillingUnavailableException when queryPurchasesAsync never calls back during requery")
        } catch (_: BillingUnavailableException) {
        }
        try {
            gateway.recoverPurchaseUpdates()
            fail("Expected BillingUnavailableException when queryPurchasesAsync never calls back during recover")
        } catch (_: BillingUnavailableException) {
        }
        capturedListeners.forEach { it.onQueryPurchasesResponse(ok, emptyList()) }

        var completionCause: Throwable? = null
        val job = launch { gateway.requeryPurchases() }
        job.invokeOnCompletion { completionCause = it }
        runCurrent()
        assertTrue(job.isActive)
        job.cancel()
        runCurrent()
        assertTrue(completionCause is CancellationException && completionCause !is TimeoutCancellationException)
        capturedListeners.last().onQueryPurchasesResponse(ok, emptyList())
    }
}
