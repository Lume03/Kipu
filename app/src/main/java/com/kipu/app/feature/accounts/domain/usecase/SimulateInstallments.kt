package com.kipu.app.feature.accounts.domain.usecase

import com.kipu.app.core.finance.domain.InstallmentCalculator
import com.kipu.app.feature.accounts.domain.model.CreditCard
import com.kipu.app.feature.accounts.domain.model.InstallmentSimulation
import com.kipu.app.feature.accounts.domain.model.PurchaseCandidate
import com.kipu.app.feature.accounts.domain.model.RateSource
import java.time.ZoneId
import javax.inject.Inject

/** Pure preview use case. It never persists a transaction, debt, or ledger entry. */
class SimulateInstallments @Inject constructor() {
    operator fun invoke(
        candidate: PurchaseCandidate,
        card: CreditCard,
        installmentsCount: Int = candidate.suggestedInstallments,
        acceptedReferenceTeaBps: Int? = null,
        zeroInterestPromotion: Boolean = false,
        terms: com.kipu.app.feature.accounts.domain.model.PurchaseTerms? = null,
    ): InstallmentSimulation {
        require(candidate.cardId == card.id) { "Purchase candidate belongs to another card" }
        require(candidate.amount.currency == card.currency) { "Purchase currency does not match the card" }

        val personalTea = if (zeroInterestPromotion) null else card.personalTeaBps?.takeIf { it > 0 }
        val teaBps = if (zeroInterestPromotion) 0 else personalTea ?: acceptedReferenceTeaBps?.takeIf { it > 0 }
        val rateSource = when {
            zeroInterestPromotion -> RateSource.NONE
            personalTea != null -> RateSource.PERSONAL_TEA
            teaBps != null -> RateSource.REFERENTIAL_CATALOG
            else -> RateSource.NONE
        }
        val purchaseDateInPeru = candidate.occurredAt.atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE).toLocalDate()
        val simulation = InstallmentCalculator.simulateForPurchase(
            cardId = card.id,
            principal = candidate.amount,
            installmentsCount = terms?.installmentsCount ?: installmentsCount,
            configuration = card.billingCycleConfiguration,
            operationDate = purchaseDateInPeru,
            processingDate = candidate.processedAt?.atZone(com.kipu.app.core.di.LIMA_BUSINESS_ZONE)?.toLocalDate(),
            teaBps = teaBps,
            rateSource = rateSource,
            candidateId = candidate.id,
            terms = terms,
        )
        return if (zeroInterestPromotion && terms == null) {
            simulation.copy(
                disclaimer = "Vista previa basada en la promoción sin intereses que indicaste del comercio. Al confirmar se guardan los términos sin interés indicados.",
            )
        } else simulation
    }
}
