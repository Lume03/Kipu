package com.kipu.app.feature.statements.presentation

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.finance.domain.model.Currency
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.statements.domain.*
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.Clock
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

/** Why a chosen PDF did not become a statement to review; each one is answered with its own sheet. */
enum class StatementImportNotice { NOT_STATEMENT, UNSUPPORTED_BANK, UNREADABLE, ALREADY_IMPORTED }

/** What the scan animation celebrates: how many movements were found and whether the PDF totals check out. */
data class StatementScanSummary(
    val importId: String,
    val label: String,
    val count: Int,
    val penTotal: String?,
    val usdTotal: String?,
    val verified: Boolean,
    val sample: List<Pair<String, String>>,
    /** Savings statements: cargos and abonos as separate pills instead of the per-currency net. */
    val flows: List<String> = emptyList(),
    /** Several PDFs: which picked file this is (0-based) and its cycle month, for «Leyendo 3 de 7 · Ago 2026». */
    val ordinal: Int = 0,
    val month: String? = null,
)

enum class StatementQueueFileStatus { WAITING, READING, READ, LOCKED, SKIPPED }

/** One picked PDF in a multi-file import, as the compact queue under the scan shows it. */
data class StatementQueueFile(val name: String, val status: StatementQueueFileStatus = StatementQueueFileStatus.WAITING, val month: String? = null)

data class StatementImportUiState(
    val pending: List<StatementImport> = emptyList(),
    val busy: Boolean = false,
    val reading: Boolean = false,
    val fileName: String? = null,
    val fileSize: Long? = null,
    val attemptsLeft: Int = StatementImportViewModel.MAX_PASSWORD_ATTEMPTS,
    val lockedOut: Boolean = false,
    val notice: StatementImportNotice? = null,
    val scan: StatementScanSummary? = null,
    val premiumLocked: Boolean = false,
    val showConsent: Boolean = false,
    val pickDocument: Boolean = false,
    val showPassword: Boolean = false,
    val password: String = "",
    val wrongPassword: Boolean = false,
    val showPremium: Boolean = false,
    val message: String? = null,
    val openImportId: String? = null,
    val queue: StatementImportQueue? = null,
    val passwordFiles: List<String> = emptyList(),
    val passwordBatchResult: String? = null,
    /** Several PDFs: each file read so far gets its own scan, played one after another while reading goes on. */
    val queueFiles: List<StatementQueueFile> = emptyList(),
    val queueScans: List<StatementScanSummary> = emptyList(),
    val queueScansShown: Int = 0,
)

internal data class StatementPdf(val uri: Uri, val name: String?, val size: Long?)

/** Source URI and password deliberately never enter saved state or navigation. */
@HiltViewModel
class StatementImportViewModel @Inject constructor(
    private val importer: ImportCardStatement,
    private val store: StatementImportStore,
    private val premium: StatementImportAccess,
    private val session: SessionCoordinator,
    private val confirmer: ConfirmStatementImport,
    private val clock: Clock = Clock.systemUTC(),
) : ViewModel() {
    companion object { const val MAX_PASSWORD_ATTEMPTS = 3 }

    private val _state = MutableStateFlow(StatementImportUiState())
    val state: StateFlow<StatementImportUiState> = _state.asStateFlow()
    private var owner: String? = (session.localAccess.value as? LocalAccess.Available)?.userId
    private var source: Uri? = null
    private data class LockedPdf(
        val file: StatementPdf,
        val name: String,
        val attemptsLeft: Int = MAX_PASSWORD_ATTEMPTS,
        val ordinal: Int = 0,
    )
    private var lockedPdfs = emptyList<LockedPdf>()
    private var passwordBatchTotal = 0
    private var passwordBatchUnlocked = 0
    private var consent = false
    private var operation: Job? = null

    init {
        viewModelScope.launch {
            session.localAccess.collectLatest { access ->
                if (owner == null && access is LocalAccess.Available) owner = access.userId
                if (!hasAccess()) {
                    operation?.cancel()
                    source = null
                    lockedPdfs = emptyList()
                    consent = false
                    _state.value = StatementImportUiState(message = "Desbloquea tu sesión para importar estados de cuenta.")
                } else {
                    try { store.purgeExpired(requireNotNull(owner), clock.millis()) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { _state.update { it.copy(message = "No pudimos limpiar las importaciones vencidas.") } }
                    val locked = try { !premium.canImport(requireNotNull(owner)) }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (_: Exception) { false }
                    if (hasAccess()) _state.update { it.copy(premiumLocked = locked) }
                    store.observePending(requireNotNull(owner))
                        .catch { _state.update { it.copy(message = "No pudimos cargar las importaciones pendientes.") } }
                        .collect { rows -> if (hasAccess()) _state.update { it.copy(pending = rows) } }
                }
            }
        }
    }

    private fun hasAccess() = owner != null && (session.localAccess.value as? LocalAccess.Available)?.userId == owner

    fun requestImport() = work {
        if (!premium.canImport(requireNotNull(owner))) {
            if (hasAccess()) _state.update { it.copy(showPremium = true) }
        } else if (hasAccess()) {
            _state.update { it.copy(showConsent = !consent, pickDocument = consent, message = null) }
        }
    }

    fun acceptConsent() {
        if (!hasAccess() || !_state.value.showConsent) return
        consent = true
        _state.update { it.copy(showConsent = false, pickDocument = true) }
    }
    fun cancelConsent() { _state.update { it.copy(showConsent = false) } }
    fun pickerLaunched() { _state.update { it.copy(pickDocument = false) } }
    fun documentPicked(uri: Uri?, fileName: String? = null, fileSize: Long? = null) {
        pickerLaunched()
        if (!hasAccess() || !consent || _state.value.busy) return
        if (uri != null) {
            source = uri
            lockedPdfs = emptyList()
            _state.update { it.copy(fileName = fileName, fileSize = fileSize, attemptsLeft = MAX_PASSWORD_ATTEMPTS,
                lockedOut = false, wrongPassword = false, notice = null, scan = null, queue = null,
                passwordFiles = emptyList(), passwordBatchResult = null, password = "", showPassword = false) }
            read()
        }
    }

    internal fun documentsPicked(files: List<StatementPdf>) {
        if (files.size <= 1) {
            val file = files.firstOrNull()
            documentPicked(file?.uri, file?.name, file?.size)
            return
        }
        pickerLaunched()
        if (!hasAccess() || !consent || _state.value.busy) return
        source = null
        lockedPdfs = emptyList()
        passwordBatchTotal = 0
        passwordBatchUnlocked = 0
        val pdfs = files.mapIndexed { index, file -> LockedPdf(file, file.name ?: "PDF ${index + 1}", ordinal = index) }
        _state.update { it.copy(queue = StatementImportQueue(files.size), scan = null, notice = null, lockedOut = false,
            openImportId = null, showPassword = false, password = "", passwordBatchResult = null, passwordFiles = emptyList(),
            queueFiles = pdfs.map { pdf -> StatementQueueFile(pdf.name) }, queueScans = emptyList(), queueScansShown = 0) }
        readQueue(pdfs)
    }

    private fun showQueuePassword(queue: StatementImportQueue, collective: Boolean, batchResult: String?) {
        val first = lockedPdfs.firstOrNull()
        val names = if (collective && lockedPdfs.size > 1) lockedPdfs.map { it.name } else emptyList()
        _state.update {
            it.copy(queue = queue, showPassword = first != null, passwordFiles = names, password = "",
                fileName = first?.name, fileSize = first?.file?.size,
                attemptsLeft = first?.attemptsLeft ?: MAX_PASSWORD_ATTEMPTS,
                wrongPassword = first != null && first.attemptsLeft < MAX_PASSWORD_ATTEMPTS,
                passwordBatchResult = batchResult.takeIf { first != null },
                message = batchResult.takeIf { first == null },
                openImportId = queue.current?.id.takeIf { first == null && queue.issues.isEmpty() })
        }
    }

    private fun readQueue(files: List<LockedPdf>, secret: CharArray? = null, collective: Boolean = false) {
        val job = work {
            _state.update { it.copy(reading = true) }
            val user = requireNotNull(owner)
            var queue = requireNotNull(_state.value.queue)
            val stillLocked = mutableListOf<LockedPdf>()
            var unlocked = 0
            for (pdf in files) {
                if (!hasAccess()) return@work
                markQueueFile(pdf.ordinal, StatementQueueFileStatus.READING)
                var result: StatementImportResult? = null
                val known = queue.statements.size
                queue = queue.read(pdf.name, import = {
                    // Both the importer and the PDF reader erase the buffer they receive.
                    val attempt = secret?.copyOf()
                    try {
                        importer(user, DocumentRef(pdf.file.uri.toString()), consent, attempt).also { result = it }
                    } finally {
                        attempt?.fill('\u0000')
                    }
                }, lookup = { id -> store.observe(user, id).first()?.statement })
                when (result) {
                    StatementImportResult.PasswordRequired, StatementImportResult.WrongPassword -> {
                        val left = pdf.attemptsLeft - if (secret != null) 1 else 0
                        if (left > 0) stillLocked += pdf.copy(attemptsLeft = left)
                        else queue = queue.skip(pdf.name, "Contraseña incorrecta tras tres intentos")
                        markQueueFile(pdf.ordinal, if (left > 0) StatementQueueFileStatus.LOCKED else StatementQueueFileStatus.SKIPPED)
                    }
                    is StatementImportResult.Imported, is StatementImportResult.AlreadyImported,
                    StatementImportResult.Unsupported, StatementImportResult.NoExtractableText -> unlocked++
                    else -> Unit
                }
                if (result != StatementImportResult.PasswordRequired && result != StatementImportResult.WrongPassword) {
                    val id = when (val read = result) {
                        is StatementImportResult.Imported -> read.importId
                        is StatementImportResult.AlreadyImported -> read.importId
                        else -> null
                    }?.takeIf { queue.statements.size > known }
                    val scan = id?.let { scanSummary(user, it)?.copy(ordinal = pdf.ordinal) }
                    markQueueFile(pdf.ordinal, if (id != null) StatementQueueFileStatus.READ else StatementQueueFileStatus.SKIPPED, scan?.month)
                    if (scan != null && hasAccess()) _state.update { it.copy(queueScans = it.queueScans + scan) }
                }
            }
            if (!hasAccess()) return@work
            lockedPdfs = stillLocked + lockedPdfs.drop(files.size)
            if (secret == null) {
                passwordBatchTotal = lockedPdfs.size
                passwordBatchUnlocked = 0
            } else {
                passwordBatchUnlocked += unlocked
            }
            val batchResult = if (lockedPdfs.isNotEmpty() && passwordBatchTotal > 1 &&
                (passwordBatchUnlocked > 0 || _state.value.passwordBatchResult != null || collective)
            ) "$passwordBatchUnlocked de $passwordBatchTotal desbloqueados" else null
            showQueuePassword(queue, collective = secret == null || collective && lockedPdfs.size > 1, batchResult = batchResult)
        }
        if (job == null) secret?.fill('\u0000')
        else job.invokeOnCompletion { secret?.fill('\u0000') }
    }

    private fun markQueueFile(ordinal: Int, status: StatementQueueFileStatus, month: String? = null) {
        if (hasAccess()) _state.update { state ->
            state.copy(queueFiles = state.queueFiles.mapIndexed { index, file ->
                if (index == ordinal) file.copy(status = status, month = month ?: file.month) else file
            })
        }
    }

    /** The scan of one statement in the queue has had its moment; the next one (or the review) follows. */
    fun queueScanFinished() {
        _state.update { it.copy(queueScansShown = (it.queueScansShown + 1).coerceAtMost(it.queueScans.size)) }
    }

    internal fun choosePasswordFile(index: Int) {
        val state = _state.value
        if (!hasAccess() || state.busy || !state.showPassword || state.passwordFiles.isEmpty()) return
        val selected = lockedPdfs.getOrNull(index) ?: return
        lockedPdfs = listOf(selected) + lockedPdfs.filterIndexed { position, _ -> position != index }
        showQueuePassword(requireNotNull(state.queue), collective = false, batchResult = state.passwordBatchResult)
    }

    fun resumeQueue() {
        if (!hasAccess() || _state.value.busy || source != null || lockedPdfs.isNotEmpty()) return
        _state.update { it.copy(openImportId = it.queue?.current?.id) }
    }

    fun adjustQueueOpeningDebt() = work {
        val id = _state.value.queue?.lastSummaryImportId ?: return@work
        confirmer.adjustOpeningDebt(requireNotNull(owner), id).fold(
            onSuccess = { summary -> if (hasAccess()) _state.update { state ->
                val queue = state.queue ?: return@update state
                if (queue.lastSummaryImportId != id || queue.summaries.isEmpty()) state
                else state.copy(queue = queue.copy(summaries = queue.summaries.dropLast(1) + summary))
            } },
            onFailure = { if (hasAccess()) _state.update { it.copy(message = "No pudimos ajustar la deuda inicial.") } },
        )
    }

    fun advanceQueue(id: String, completed: Boolean, summary: StatementImportSummary?) {
        if (!hasAccess()) return
        _state.update {
            val queue = it.queue?.takeIf { queue -> queue.current?.id == id } ?: return@update it
            val advanced = queue.advance(completed, summary)
            it.copy(queue = advanced, openImportId = advanced.current?.id)
        }
    }

    fun dismissQueue() {
        if (!_state.value.busy && lockedPdfs.isEmpty()) _state.update { it.copy(queue = null) }
    }
    fun passwordChanged(value: String) {
        if (_state.value.showPassword && !_state.value.busy && hasAccess()) _state.update { it.copy(password = value) }
    }
    fun submitPassword() {
        val state = _state.value
        if (!state.showPassword || state.busy || !hasAccess() || state.password.isEmpty()) return
        val secret = state.password.toCharArray()
        val collective = state.passwordFiles.isNotEmpty()
        _state.update { it.copy(password = "", showPassword = false) }
        if (state.queue != null) {
            val files = if (state.passwordFiles.isNotEmpty()) lockedPdfs else lockedPdfs.take(1)
            readQueue(files, secret, collective)
        } else read(secret)
    }
    fun cancelPassword() {
        val state = _state.value
        if (!state.showPassword || state.busy || !hasAccess()) return
        if (state.queue != null) {
            val cancelled = if (state.passwordFiles.isNotEmpty()) lockedPdfs else lockedPdfs.take(1)
            lockedPdfs = lockedPdfs.drop(cancelled.size)
            val queue = cancelled.fold(state.queue) { queue, pdf -> queue.skip(pdf.name, "Lectura cancelada") }
            showQueuePassword(queue, collective = false, batchResult = state.passwordBatchResult)
            return
        }
        source = null
        _state.update { it.copy(password = "", showPassword = false, wrongPassword = false, lockedOut = false) }
    }
    fun dismissMessage() { _state.update { it.copy(message = null) } }
    fun dismissNotice() { _state.update { it.copy(notice = null, lockedOut = false) } }
    fun clearScan() { _state.update { it.copy(scan = null) } }
    fun dismissPremium() { _state.update { it.copy(showPremium = false) } }
    fun consumeNavigation() { _state.update { it.copy(openImportId = null) } }
    fun resumeImport(id: String) = work {
        if (!premium.canImport(requireNotNull(owner))) {
            if (hasAccess()) _state.update { it.copy(showPremium = true) }
        } else if (hasAccess() && store.observe(requireNotNull(owner), id).first()?.statement?.let {
                it.status == StatementImportStatus.PENDING && it.expiresAt > clock.millis()
            } == true) {
            _state.update { it.copy(openImportId = id) }
        }
    }

    private fun read(secret: CharArray? = null) {
        val uri = source
        if (uri == null || !hasAccess() || _state.value.busy) { secret?.fill('\u0000'); return }
        _state.update { it.copy(reading = true) }
        work {
            try {
                val result = importer(requireNotNull(owner), DocumentRef(uri.toString()), consent, secret)
                if (!hasAccess()) return@work
                val wrong = result == StatementImportResult.WrongPassword
                val left = if (wrong) (_state.value.attemptsLeft - 1).coerceAtLeast(0) else _state.value.attemptsLeft
                val lockedOut = wrong && left == 0
                val needsPassword = (result == StatementImportResult.PasswordRequired || wrong) && !lockedOut
                if (!needsPassword) source = null
                val summary = (result as? StatementImportResult.Imported)?.let { scanSummary(requireNotNull(owner), it.importId) }
                _state.update {
                    it.copy(showPassword = needsPassword, wrongPassword = wrong && !lockedOut, attemptsLeft = left, lockedOut = lockedOut,
                        password = "", showConsent = result == StatementImportResult.ConsentRequired,
                        showPremium = result == StatementImportResult.PremiumRequired,
                        scan = summary,
                        notice = when (result) {
                            StatementImportResult.NoExtractableText -> StatementImportNotice.UNREADABLE
                            StatementImportResult.Unsupported -> StatementImportNotice.UNSUPPORTED_BANK
                            StatementImportResult.Invalid -> StatementImportNotice.NOT_STATEMENT
                            is StatementImportResult.AlreadyImported -> StatementImportNotice.ALREADY_IMPORTED.takeIf { result.completed }
                            else -> null
                        },
                        openImportId = when (result) {
                            is StatementImportResult.Imported -> result.importId
                            is StatementImportResult.AlreadyImported -> result.importId.takeUnless { result.completed }
                            else -> null
                        }, message = when (result) {
                            StatementImportResult.NoExtractableText -> "Este PDF no tiene texto legible; por ahora solo admitimos estados de cuenta digitales"
                            StatementImportResult.Unsupported -> "Por ahora solo admitimos estados de cuenta BCP Visa y de cuentas de ahorro BCP"
                            StatementImportResult.Invalid -> "No pudimos leer este estado de cuenta. Revisa el PDF e inténtalo otra vez."
                            is StatementImportResult.AlreadyImported -> "Ya importaste este estado de cuenta".takeIf { result.completed }
                            else -> null
                        })
                }
            } finally { secret?.fill('\u0000') }
        }
        // Also erase if the scope is cancelled before the coroutine body can start.
        operation?.invokeOnCompletion { secret?.fill('\u0000') }
    }

    /** Totals and a few real descriptions for the scan animation; never fails the import. */
    private suspend fun scanSummary(user: String, importId: String): StatementScanSummary? {
        return try {
            val snapshot = store.observe(user, importId).first() ?: return null
            val lines = snapshot.lines.filter { it.kind != StatementLineKind.INSTALLMENT_MONTHLY_CHARGE }
            val deposit = snapshot.statement.isDeposit
            fun total(currency: Currency) = lines.filter { it.currency == currency }.takeIf { it.isNotEmpty() && !deposit }
                ?.let { rows -> statementCurrencyTotal(rows, currency) }
            StatementScanSummary(importId, snapshot.statement.label(), lines.size, total(Currency.PEN), total(Currency.USD),
                month = snapshot.statement.cycleEnd.statementMonth(),
                verified = snapshot.statement.reconciledPen != false && snapshot.statement.reconciledUsd != false,
                sample = lines.take(9).map { it.description to statementPlainAmount(it.amountMinor) },
                flows = if (!deposit) emptyList() else lines.map { it.currency }.distinct().flatMap { currency ->
                    listOf(false, true).filter { credit -> lines.any { it.currency == currency && it.isCredit() == credit } }
                        .map { credit -> "${if (credit) "Abonos" else "Cargos"} ${statementFlowTotal(lines, currency, credit)}" }
                })
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }
    }

    private fun work(block: suspend () -> Unit): Job? {
        if (!hasAccess() || _state.value.busy) return null
        _state.update { it.copy(busy = true, message = null) }
        operation = viewModelScope.launch {
            try { block() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                source = null
                lockedPdfs = emptyList()
                if (hasAccess()) _state.update { it.copy(password = "", showPassword = false,
                    passwordFiles = emptyList(), passwordBatchResult = null,
                    message = "No pudimos completar la lectura. Vuelve a elegir el PDF.") }
            } finally { if (hasAccess()) _state.update { it.copy(busy = false, reading = false) } }
        }
        return operation
    }
}
