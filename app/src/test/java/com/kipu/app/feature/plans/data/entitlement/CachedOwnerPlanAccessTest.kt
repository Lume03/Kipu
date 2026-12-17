package com.kipu.app.feature.plans.data.entitlement

import com.kipu.app.feature.plans.data.local.FeatureAccessCacheDao
import com.kipu.app.feature.plans.data.local.FeatureAccessCacheEntity
import com.kipu.app.feature.plans.domain.model.OfflineEntitlementLeaseDecision
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CachedOwnerPlanAccessTest {
    private val owner = UUID.randomUUID()
    private val other = UUID.randomUUID()
    private val dao = mockk<FeatureAccessCacheDao>()

    @Test
    fun `allows premium only when cache belongs to owner and evaluator allows lease`() = runTest {
        val cache = FeatureAccessCacheEntity(owner, 1, "PREMIUM", source = "SIGNED_SERVER_GRANT")
        coEvery { dao.get(owner) } returns cache
        var decision: OfflineEntitlementLeaseDecision = OfflineEntitlementLeaseDecision.Allowed(1)
        val access = CachedOwnerPlanAccess(dao, EffectiveEntitlementEvaluator { id, entry ->
            if (id == owner.toString() && entry == cache) decision else OfflineEntitlementLeaseDecision.PremiumRequired
        })

        assertTrue(access.isPremiumVerified(owner.toString()))

        decision = OfflineEntitlementLeaseDecision.RevalidationRequired(OfflineEntitlementLeaseDecision.Reason.LEASE_EXPIRED)
        assertFalse(access.isPremiumVerified(owner.toString()))

        decision = OfflineEntitlementLeaseDecision.PremiumRequired
        assertFalse(access.isPremiumVerified(owner.toString()))

        assertFalse(CachedOwnerPlanAccess(dao, DenyUnverifiedEntitlementEvaluator).isPremiumVerified(owner.toString()))
    }

    @Test
    fun `denies when cache is missing or belongs to another owner`() = runTest {
        val access = CachedOwnerPlanAccess(dao, EffectiveEntitlementEvaluator { _, _ -> OfflineEntitlementLeaseDecision.Allowed(1) })
        coEvery { dao.get(owner) } returns null
        assertFalse(access.isPremiumVerified(owner.toString()))

        coEvery { dao.get(owner) } returns FeatureAccessCacheEntity(other, 1, "PREMIUM", source = "SIGNED_SERVER_GRANT")
        assertFalse(access.isPremiumVerified(owner.toString()))
    }

    @Test
    fun `denies malformed or blank owner id without querying cache`() = runTest {
        val access = CachedOwnerPlanAccess(dao, EffectiveEntitlementEvaluator { _, _ -> OfflineEntitlementLeaseDecision.Allowed(1) })
        assertFalse(access.isPremiumVerified(""))
        assertFalse(access.isPremiumVerified("not-a-uuid"))
        coVerify(exactly = 0) { dao.get(any()) }
    }
}
