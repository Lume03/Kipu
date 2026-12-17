package com.kipu.app.feature.portability

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class DataPrivacyConfirmationTest {
    @Test
    fun `each confirmation names the action and its export scope`() {
        val csv = privacyConfirmationCopy("csv", 2)
        assertEquals("Exportar movimientos (CSV)", csv.title)
        assertEquals("Exportar movimientos CSV", csv.confirmLabel)
        assertEquals(true, csv.message.contains("movimientos"))
        assertEquals(true, csv.message.contains("Lima"))
        assertEquals(true, csv.message.contains("ISO 8601"))
        assertEquals(true, csv.message.contains("status"))
        assertEquals(true, csv.message.contains("anulados o fallidos"))
        assertEquals(true, csv.message.contains("2 cambios locales"))

        val json = privacyConfirmationCopy("json", 2)
        assertEquals("Exportar todos mis datos (JSON)", json.title)
        assertEquals("Exportar todos mis datos", json.confirmLabel)
        assertEquals(true, json.message.contains("todos los datos de tu cuenta"))
        assertEquals(true, json.message.contains("2 cambios locales"))

        val restore = privacyConfirmationCopy("restore", 2)
        assertEquals("Restaurar datos sincronizados", restore.title)
        assertEquals("Restaurar datos", restore.confirmLabel)
        assertEquals(true, restore.message.contains("sincronizados con el servidor"))
        assertFalse(restore.message.contains("2 cambios locales"))
        assertFalse(restore.message.contains("sin sincronizar"))
    }
}
