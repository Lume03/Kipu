package com.kipu.app.feature.budgets.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kipu.app.core.database.KipuDatabase
import com.kipu.app.feature.movements.data.local.TransactionEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BudgetAnalyticsClassificationTest {
    @Test fun bothQueriesExcludeRejectedAndLegacyNonExpenses() = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), KipuDatabase::class.java).allowMainThreadQueries().build()
        try {
            val base = TransactionEntity("valid", "owner", "EXPENSE", 100, "PEN", occurredAt = 1)
            val records = listOf(base, base.copy(id = "conflict", syncStatus = "CONFLICT"), base.copy(id = "failed", syncStatus = "FAILED_PERMANENT")) +
                listOf("OPENING", "ADJUSTMENT", "REVERSAL", "CARD_PAYMENT_CASH").map { base.copy(id = it, legacyKind = it) }
            records.forEach { db.movementDao().insertTransaction(it) }
            val budget = db.movementDao().getExpensesInPeriod("owner", "PEN", 0, 2)
            val analytics = db.analyticsDao().observeExpenses("owner", 0, 2).first()
            assertEquals(listOf("valid"), budget.map { it.id })
            assertEquals(budget.sumOf { it.amountMinor }, analytics.sumOf { it.amountMinor })
        } finally { db.close() }
    }
}
