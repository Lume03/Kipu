package com.kipu.app.feature.statements

import android.content.Context
import android.net.Uri
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.feature.statements.data.PdfBoxStatementDocumentReader
import com.kipu.app.feature.statements.domain.DocumentRef
import com.kipu.app.feature.statements.domain.*
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.AccessPermission
import com.tom_roush.pdfbox.pdmodel.encryption.StandardProtectionPolicy
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.ByteArrayOutputStream
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = android.app.Application::class)
class PdfBoxStatementDocumentReaderTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()

    private fun generatedPdf(text: String? = "Synthetic statement text", encrypted: Boolean = false): ByteArray {
        PDFBoxResourceLoader.init(context)
        return PDDocument().use { document ->
            val page = PDPage()
            document.addPage(page)
            if (text != null) PDPageContentStream(document, page).use { stream ->
                stream.beginText()
                stream.setFont(PDType1Font.HELVETICA, 12f)
                stream.newLineAtOffset(50f, 700f)
                stream.showText(text)
                stream.endText()
            }
            if (encrypted) document.protect(StandardProtectionPolicy("owner-synthetic", "secret-synthetic", AccessPermission()))
            ByteArrayOutputStream().also { document.save(it) }.toByteArray()
        }
    }

    private fun register(bytes: ByteArray): DocumentRef = Uri.parse("content://statements/synthetic").also {
        shadowOf(context.contentResolver).registerInputStreamSupplier(it) { bytes.inputStream() }
    }.let { DocumentRef(it.toString()) }

    @Test fun `reads positions and clears password on successful opening`() = runBlocking {
        val password = "secret-synthetic".toCharArray()
        val result = PdfBoxStatementDocumentReader(context).read(register(generatedPdf(encrypted = true)), password)
        assertTrue(result is StatementReadResult.Opened)
        val words = (result as StatementReadResult.Opened).pages.single().words
        assertEquals(listOf("Synthetic", "statement", "text"), words.map { it.text })
        assertTrue(words.all { it.x1 > it.x0 && it.y1 > it.y0 })
        assertTrue(password.all { it == '\u0000' })
    }

    @Test fun `distinguishes absent and wrong passwords and wipes failed password`() = runBlocking {
        val reader = PdfBoxStatementDocumentReader(context)
        val uri = register(generatedPdf(encrypted = true))
        assertEquals(StatementReadResult.PasswordRequired, reader.read(uri, null))
        val wrong = "wrong".toCharArray()
        assertEquals(StatementReadResult.WrongPassword, reader.read(uri, wrong))
        assertTrue(wrong.all { it == '\u0000' })
    }

    @Test fun `handles empty and unreadable documents`() = runBlocking {
        val reader = PdfBoxStatementDocumentReader(context)
        assertEquals(StatementReadResult.NoExtractableText, reader.read(register(generatedPdf(null)), null))
        val password = charArrayOf('x')
        assertEquals(StatementReadResult.Unreadable, reader.read(register(byteArrayOf(1, 2, 3)), password))
        assertTrue(password.all { it == '\u0000' })
    }

    @Test fun `synthetic visa statement parses and reconciles both currencies`() = runBlocking {
        val fixture = requireNotNull(javaClass.getResourceAsStream("/statements/visa/visa_sample.pdf")) { "Synthetic Visa fixture missing" }
        val read = PdfBoxStatementDocumentReader(context).read(register(fixture.use { it.readBytes() }), null)
        assertTrue(read is StatementReadResult.Opened)
        val parsed = BcpVisaStatementParser().parse((read as StatementReadResult.Opened).pages)
        assertTrue(parsed is StatementParseResult.Parsed)
        val statement = (parsed as StatementParseResult.Parsed).statement
        val counts = statement.lines.groupingBy { it.kind }.eachCount()
        assertEquals(2, counts[StatementLineKind.PURCHASE])
        assertEquals(1, counts[StatementLineKind.CARD_PAYMENT])
        assertEquals(1, counts[StatementLineKind.POINTS_REDEMPTION])
        assertEquals(1, counts[StatementLineKind.REFUND])
        assertEquals(1, counts[StatementLineKind.INTEREST])
        assertEquals(1, counts[StatementLineKind.INSURANCE])
        assertEquals(2, counts[StatementLineKind.INSTALLMENT_PURCHASE])
        assertEquals(listOf(1, 2), statement.lines.filter { it.kind == StatementLineKind.INSTALLMENT_PURCHASE }.map { it.installmentNumber })
        assertEquals(9, statement.lines.size)
        assertEquals(11800L, statement.totals.getValue(Currency.PEN).billedMinor)
        assertEquals(700L, statement.totals.getValue(Currency.USD).billedMinor)
        assertTrue(statement.reconciliation.getValue(Currency.PEN).matches)
        assertTrue(statement.reconciliation.getValue(Currency.USD).matches)
    }

    @Test fun `private local statements reconcile in both currencies`() = runBlocking {
        val directory = (System.getenv("KIPU_PRIVATE_VISA_STATEMENTS")?.let { sequenceOf(File(it)) } ?: emptySequence()) + sequenceOf(
            File("docs/EECC"),
            File("../docs/EECC"),
        )
        val available = directory.firstOrNull { it.isDirectory && it.listFiles { f -> f.extension.equals("pdf", true) }?.isNotEmpty() == true }
        assumeTrue("Local statement samples are available", available != null)
        val files = available!!.listFiles { file -> file.extension.equals("pdf", true) }.orEmpty().sortedBy { it.name }
        assumeTrue("No local statement samples", files.isNotEmpty())
        val reader = PdfBoxStatementDocumentReader(context)
        val parser = BcpVisaStatementParser()
        files.forEachIndexed { index, file ->
            // Supplier streams the private fixture directly; no copies or extracted text are written.
            val uri = Uri.parse("content://statements/local/$index")
            shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { file.inputStream() }
            val read = reader.read(DocumentRef(uri.toString()), null)
            assertTrue("Local sample ${index + 1}: opening failed", read is StatementReadResult.Opened)
            val parsed = parser.parse((read as StatementReadResult.Opened).pages)
            assertTrue("Local sample ${index + 1}: parsing failed", parsed is StatementParseResult.Parsed)
            val statement = (parsed as StatementParseResult.Parsed).statement
            val counts = statement.lines.groupingBy { it.kind }.eachCount()
            val status = statement.reconciliation.mapValues { it.value.matches }
            println("Local sample ${index + 1}: counts=$counts reconciliation=$status")
            assertTrue("Local sample ${index + 1}: reconciliation failed", statement.reconciliation.values.all { it.matches })
            assertTrue("Local sample ${index + 1}: bank total missing", statement.totals.values.any { it.bankTotalMinor != null })
            assertTrue("Local sample ${index + 1}: incomplete installment detail",
                statement.lines.filter { it.kind == StatementLineKind.INSTALLMENT_PURCHASE }.all {
                    it.installmentTeaBps != null && it.installmentPrincipalMinor != null &&
                        it.installmentInterestMinor != null && it.installmentBilledMinor != null
                })
        }
    }
}
