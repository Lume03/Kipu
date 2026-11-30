package com.kipu.app.core.database

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AssistantRoomMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), KipuDatabase::class.java)

    @Test fun upgradePreservesLedgerAndCreatesHistoryWithCascade() {
        val name = "assistant-v45-to-v46"
        helper.createDatabase(name, 45).use { db ->
            db.execSQL("""INSERT INTO transactions (id,user_id,type,amount_minor,currency_code,operation_kind,
                occurred_at,status,sync_status,created_at,updated_at)
                VALUES ('existing','owner','EXPENSE',101,'USD','CARD_PURCHASE',1000,'ACTIVE','SYNCED',1000,1000)""")
        }
        helper.runMigrationsAndValidate(name, 46, true, MIGRATION_45_46).use { db ->
            db.query("SELECT amount_minor, currency_code FROM transactions WHERE id='existing'").use {
                assertTrue(it.moveToFirst())
                assertEquals(101L, it.getLong(0))
                assertEquals("USD", it.getString(1))
            }
            db.setForeignKeyConstraintsEnabled(true)
            db.execSQL("INSERT INTO assistant_conversation VALUES ('chat','owner','Chat',1,2,'analisis')")
            db.execSQL("INSERT INTO assistant_conversation VALUES ('other','other','Other',1,2,'analisis')")
            db.execSQL("INSERT INTO assistant_message VALUES ('a','chat','asistente','Hola','[]','[]',2,'action_done')")
            db.execSQL("INSERT INTO assistant_message VALUES ('b','other','asistente','Hola','[]','[]',2,'ready')")
            db.execSQL("DELETE FROM assistant_conversation WHERE ownerId='owner'")
            db.query("SELECT id FROM assistant_message").use {
                assertTrue(it.moveToFirst())
                assertEquals("b", it.getString(0))
                assertEquals(1, it.count)
            }
        }
    }
}
