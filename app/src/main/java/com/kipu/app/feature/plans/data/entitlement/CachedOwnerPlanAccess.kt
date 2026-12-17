package com.kipu.app.feature.plans.data.entitlement

import com.kipu.app.feature.plans.data.local.FeatureAccessCacheDao
import com.kipu.app.feature.plans.domain.model.OfflineEntitlementLeaseDecision
import java.util.UUID
import javax.inject.Inject

/** For widget display only. The caller must verify the owner against its persisted widget session. */
class CachedOwnerPlanAccess @Inject constructor(
    private val cacheDao: FeatureAccessCacheDao,
    private val evaluator: EffectiveEntitlementEvaluator,
) {
    suspend fun isPremiumVerified(ownerId: String): Boolean {
        val owner = runCatching { UUID.fromString(ownerId) }.getOrNull() ?: return false
        val cache = cacheDao.get(owner)?.takeIf { it.userId == owner } ?: return false
        return evaluator.evaluate(ownerId, cache) is OfflineEntitlementLeaseDecision.Allowed
    }
}
