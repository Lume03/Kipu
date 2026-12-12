package com.kipu.app.feature.categories.presentation.categories

import com.kipu.app.feature.plans.domain.model.FreePlanLimits
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.categories.domain.CategoryRules
import com.kipu.app.feature.categories.domain.model.CategoryId
import com.kipu.app.feature.categories.domain.model.CategoryPresentation
import com.kipu.app.feature.categories.domain.model.Category
import com.kipu.app.feature.categories.domain.model.CategoryType
import com.kipu.app.feature.categories.domain.usecase.CategoryItem
import com.kipu.app.feature.categories.domain.usecase.CreateCategory
import com.kipu.app.feature.categories.domain.usecase.EnsureInitialCategoryCatalog
import com.kipu.app.feature.categories.domain.usecase.ObserveCategories
import com.kipu.app.feature.categories.domain.usecase.ObserveSelectedFreeCategoryRoots
import com.kipu.app.feature.categories.domain.usecase.SaveSelectedFreeCategoryRoots
import com.kipu.app.feature.categories.domain.usecase.SetCategoryActive
import com.kipu.app.feature.categories.domain.usecase.UpdateCategoryPresentation
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class CategoryTab {
    EXPENSE,
    INCOME;

    val categoryType: CategoryType
        get() = when (this) {
            EXPENSE -> CategoryType.EXPENSE
            INCOME -> CategoryType.INCOME
        }

    fun includes(category: Category): Boolean =
        category.categoryType == categoryType || category.categoryType == CategoryType.GENERAL

    fun filterCategories(categories: List<CategoryItem>): List<CategoryItem> =
        categories.filter { includes(it.category) }
}

data class CategoriesUiState(
    val isLoading: Boolean = true,
    val categories: List<CategoryItem> = emptyList(),
    val selectedTab: CategoryTab = CategoryTab.EXPENSE,
    val activeCustomRootsCount: Int = 0,
    val activeCustomExpenseRootsCount: Int = 0,
    val activeCustomIncomeRootsCount: Int = 0,
    val maxCustomRoots: Int = FreePlanLimits().customCategories,
    val isPremiumVerified: Boolean = false,
    val isCreateDialogOpen: Boolean = false,
    val editingCategoryId: CategoryId? = null,
    val editingRevision: Long = 1L,
    val createParentId: CategoryId? = null,
    val createCategoryName: String = "",
    val createCategoryIcon: String = "restaurant",
    val createCategoryColor: String = "#0F766E",
    val createCategoryType: CategoryType = CategoryType.EXPENSE,
    val showQuotaExceededDialog: Boolean = false,
    val categoryToDelete: CategoryItem? = null,
    val isSaving: Boolean = false,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val selectedFreeCategoryRootIds: Set<CategoryId> = emptySet(),
    val quotaSelectionDraft: Set<CategoryId> = emptySet(),
    val isQuotaSelectionOpen: Boolean = false,
) {
    val isFreeLimitReached: Boolean
        get() = isFreeLimitReachedFor(createCategoryType)

    fun isFreeLimitReachedFor(categoryType: CategoryType): Boolean {
        if (isPremiumVerified) return false
        return when (categoryType) {
            CategoryType.EXPENSE -> activeCustomExpenseRootsCount >= maxCustomRoots
            CategoryType.INCOME -> activeCustomIncomeRootsCount >= maxCustomRoots
            CategoryType.GENERAL -> activeCustomExpenseRootsCount >= maxCustomRoots || activeCustomIncomeRootsCount >= maxCustomRoots
        }
    }
    val isEditing: Boolean get() = editingCategoryId != null
}

@HiltViewModel
class CategoriesViewModel @Inject constructor(
    private val observeCategories: ObserveCategories,
    private val createCategory: CreateCategory,
    private val setCategoryActive: SetCategoryActive,
    private val updateCategoryPresentation: UpdateCategoryPresentation,
    private val observeSelectedFreeCategoryRoots: ObserveSelectedFreeCategoryRoots,
    private val saveSelectedFreeCategoryRoots: SaveSelectedFreeCategoryRoots,
    private val ensureInitialCategoryCatalog: EnsureInitialCategoryCatalog,
    private val sessionCoordinator: SessionCoordinator,
    private val syncScheduler: com.kipu.app.feature.categories.data.sync.CategorySyncScheduler,
) : ViewModel() {

    private val _uiState = MutableStateFlow(CategoriesUiState())
    val uiState: StateFlow<CategoriesUiState> = _uiState.asStateFlow()

    private var currentUserId: UserId? = null
    private var observedOwnerId: String? = null
    private var ownerEpoch = 0L
    private val ownerCommandJobs = mutableSetOf<Job>()

    init {
        viewModelScope.launch {
            sessionCoordinator.localAccess
                .map { access -> (access as? LocalAccess.Available)?.userId }
                .distinctUntilChanged()
                .collectLatest { ownerId ->
                    if (observedOwnerId != ownerId) {
                        ownerEpoch += 1
                        ownerCommandJobs.toList().forEach(Job::cancel)
                        ownerCommandJobs.clear()
                    }
                    observedOwnerId?.takeIf { it != ownerId }?.let(syncScheduler::cancelSync)
                    observedOwnerId = ownerId
                    if (ownerId == null) {
                        currentUserId = null
                        _uiState.value = CategoriesUiState(
                            isLoading = false,
                            categories = emptyList(),
                            activeCustomRootsCount = 0,
                            activeCustomExpenseRootsCount = 0,
                            activeCustomIncomeRootsCount = 0,
                            selectedFreeCategoryRootIds = emptySet(),
                        )
                        return@collectLatest
                    }

                    val userId = UserId(ownerId)
                    currentUserId = userId
                    _uiState.value = CategoriesUiState(
                        isLoading = true,
                        categories = emptyList(),
                        activeCustomRootsCount = 0,
                        activeCustomExpenseRootsCount = 0,
                        activeCustomIncomeRootsCount = 0,
                        selectedFreeCategoryRootIds = emptySet(),
                    )
                    ensureInitialCategoryCatalog(userId)
                    syncScheduler.scheduleSync(ownerId)
                    kotlinx.coroutines.flow.combine(
                        observeCategories(userId),
                        observeSelectedFreeCategoryRoots(userId),
                        observeCategories.observePremiumVerified(userId),
                    ) { items, selected, premiumVerified -> Triple(items, selected, premiumVerified) }
                        .collect { (items, selected, premiumVerified) ->
                        val categoriesList = items.map { it.category }
                        val activeRoots = CategoryRules.countActiveCustomRoots(categoriesList)
                        val activeExpense = CategoryRules.countActiveCustomExpenseRoots(categoriesList)
                        val activeIncome = CategoryRules.countActiveCustomIncomeRoots(categoriesList)
                        _uiState.update { current ->
                            current.copy(
                                isLoading = false,
                                categories = items,
                                activeCustomRootsCount = activeRoots,
                                activeCustomExpenseRootsCount = activeExpense,
                                activeCustomIncomeRootsCount = activeIncome,
                                selectedFreeCategoryRootIds = selected,
                                isPremiumVerified = premiumVerified,
                            )
                        }
                    }
                }
        }
    }

    fun openQuotaSelection() {
        val state = _uiState.value
        val activeRoots = state.categories.filter { it.category.isRoot && it.category.isCustom && it.category.isActive }
            .map { it.category.id }.toSet()
        _uiState.update {
            it.copy(
                isQuotaSelectionOpen = true,
                quotaSelectionDraft = it.selectedFreeCategoryRootIds.intersect(activeRoots),
                errorMessage = null,
            )
        }
    }

    fun dismissQuotaSelection() {
        _uiState.update { it.copy(isQuotaSelectionOpen = false, quotaSelectionDraft = emptySet()) }
    }

    fun toggleQuotaSelection(categoryId: CategoryId) {
        _uiState.update { state ->
            if (categoryId in state.quotaSelectionDraft) {
                state.copy(quotaSelectionDraft = state.quotaSelectionDraft - categoryId, errorMessage = null)
            } else {
                val newDraft = state.quotaSelectionDraft + categoryId
                val quota = CategoryRules.evaluateCustomRootQuota(
                    categories = state.categories.map { it.category },
                    selectedRootIds = newDraft,
                    limitPerType = state.maxCustomRoots,
                    premiumVerified = state.isPremiumVerified,
                )
                if (!state.isPremiumVerified && quota.selectedCounts.expenseRoots > state.maxCustomRoots) {
                    state.copy(errorMessage = "Solo puedes seleccionar hasta ${state.maxCustomRoots} categorías de gasto en el plan Free")
                } else if (!state.isPremiumVerified && quota.selectedCounts.incomeRoots > state.maxCustomRoots) {
                    state.copy(errorMessage = "Solo puedes seleccionar hasta ${state.maxCustomRoots} categorías de ingreso en el plan Free")
                } else {
                    state.copy(quotaSelectionDraft = newDraft, errorMessage = null)
                }
            }
        }
    }

    fun saveQuotaSelection() {
        val initiatingOwner = currentUserId ?: return
        val state = _uiState.value
        val selected = state.quotaSelectionDraft
        launchForOwner(initiatingOwner) { epoch ->
            saveSelectedFreeCategoryRoots(initiatingOwner, selected).fold(
                onSuccess = {
                    if (!isOwnerActive(initiatingOwner, epoch)) return@launchForOwner
                    _uiState.update {
                        it.copy(
                            isQuotaSelectionOpen = false,
                            selectedFreeCategoryRootIds = selected,
                            quotaSelectionDraft = emptySet(),
                            successMessage = "Selección del plan guardada en este dispositivo",
                        )
                    }
                },
                onFailure = { error ->
                    if (!isOwnerActive(initiatingOwner, epoch)) return@launchForOwner
                    _uiState.update { it.copy(errorMessage = error.message ?: "No se pudo guardar la selección") }
                },
            )
        }
    }

    fun onTabSelected(tab: CategoryTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun openCreateDialog(parentId: CategoryId? = null) {
        val state = _uiState.value
        val parentCategoryType = parentId?.let { requestedParentId ->
            state.categories.asSequence()
                .flatMap { root -> sequenceOf(root) + root.subcategories.asSequence() }
                .firstOrNull { it.category.id == requestedParentId }
                ?.category
                ?.categoryType
        }
        val proposedType = parentCategoryType ?: state.selectedTab.categoryType
        if (parentId == null && state.isFreeLimitReachedFor(proposedType)) {
            _uiState.update { it.copy(showQuotaExceededDialog = true) }
            return
        }
        _uiState.update {
            it.copy(
                isCreateDialogOpen = true,
                editingCategoryId = null,
                createParentId = parentId,
                createCategoryName = "",
                createCategoryIcon = if (parentId == null) "restaurant" else "shopping_cart",
                createCategoryColor = "#0F766E",
                createCategoryType = parentCategoryType ?: state.selectedTab.categoryType,
                errorMessage = null,
            )
        }
    }

    fun openEditDialog(item: CategoryItem) {
        _uiState.update {
            it.copy(
                isCreateDialogOpen = true,
                editingCategoryId = item.category.id,
                editingRevision = item.presentation?.revision ?: 1L,
                createParentId = item.category.parentId,
                createCategoryName = item.displayName,
                createCategoryIcon = item.icon,
                createCategoryColor = item.color,
                createCategoryType = item.category.categoryType,
                errorMessage = null,
            )
        }
    }

    fun closeCreateDialog() {
        _uiState.update {
            it.copy(
                isCreateDialogOpen = false,
                editingCategoryId = null,
                createParentId = null,
                createCategoryName = "",
                createCategoryType = it.selectedTab.categoryType,
                errorMessage = null,
            )
        }
    }

    fun dismissQuotaDialog() {
        _uiState.update { it.copy(showQuotaExceededDialog = false) }
    }

    fun requestDeleteCategory(item: CategoryItem) {
        _uiState.update { it.copy(categoryToDelete = item) }
    }

    fun dismissDeleteDialog() {
        _uiState.update { it.copy(categoryToDelete = null) }
    }

    fun confirmDeleteCategory() {
        val initiatingOwner = currentUserId ?: return
        val item = _uiState.value.categoryToDelete ?: return
        launchForOwner(initiatingOwner) { epoch ->
            // Inactivating a category acts as deleting/disabling it per domain rules
            val result = setCategoryActive(item.category.id, false)
            if (!isOwnerActive(initiatingOwner, epoch)) return@launchForOwner
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(
                            categoryToDelete = null,
                            successMessage = "Categoría inactivada con éxito",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            categoryToDelete = null,
                            errorMessage = com.kipu.app.feature.categories.presentation.mapCategoryErrorToSpanish(
                                error,
                                "Error al inactivar la categoría",
                            ),
                        )
                    }
                }
            )
        }
    }

    fun onNameChanged(name: String) {
        _uiState.update { it.copy(createCategoryName = name) }
    }

    fun onIconChanged(icon: String) {
        _uiState.update { it.copy(createCategoryIcon = icon) }
    }

    fun onColorChanged(color: String) {
        _uiState.update { it.copy(createCategoryColor = color) }
    }

    fun onParentIdChanged(parentId: CategoryId?) {
        _uiState.update { state ->
            val parentType = parentId?.let { requestedParentId ->
                state.categories.asSequence()
                    .flatMap { root -> sequenceOf(root) + root.subcategories.asSequence() }
                    .firstOrNull { it.category.id == requestedParentId }
                    ?.category
                    ?.categoryType
            }
            state.copy(
                createParentId = parentId,
                createCategoryType = parentType ?: state.selectedTab.categoryType,
            )
        }
    }

    fun submitCreateCategory() {
        if (_uiState.value.isSaving) return

        val initiatingOwner = currentUserId ?: run {
            _uiState.update { it.copy(errorMessage = "No hay una sesión activa.") }
            return
        }

        val state = _uiState.value
        val name = state.createCategoryName.trim()
        val submittedType = state.createParentId?.let { parentId ->
            state.categories.asSequence()
                .flatMap { root -> sequenceOf(root) + root.subcategories.asSequence() }
                .firstOrNull { it.category.id == parentId }
                ?.category
                ?.categoryType
        } ?: state.createCategoryType
        if (name.isBlank()) {
            _uiState.update { it.copy(errorMessage = "El nombre de la categoría no puede estar vacío") }
            return
        }

        _uiState.update { it.copy(isSaving = true, errorMessage = null) }

        launchForOwner(initiatingOwner) { epoch ->
            if (state.isEditing) {
                val editingId = state.editingCategoryId!!
                val result = updateCategoryPresentation(
                    presentation = CategoryPresentation(
                        categoryId = editingId,
                        ownerId = initiatingOwner,
                        name = name,
                        icon = state.createCategoryIcon,
                        color = state.createCategoryColor,
                        revision = state.editingRevision,
                    ),
                    expectedRevision = state.editingRevision,
                )
                if (!isOwnerActive(initiatingOwner, epoch)) return@launchForOwner
                result.fold(
                    onSuccess = {
                        closeCreateDialog()
                        _uiState.update { it.copy(isSaving = false, successMessage = "Categoría actualizada con éxito") }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                errorMessage = com.kipu.app.feature.categories.presentation.mapCategoryErrorToSpanish(
                                    error,
                                    "Error al actualizar la categoría",
                                ),
                            )
                        }
                    }
                )
            } else {
                if (state.createParentId == null && state.isFreeLimitReachedFor(submittedType)) {
                    _uiState.update { it.copy(isSaving = false, showQuotaExceededDialog = true) }
                    return@launchForOwner
                }
                val result = createCategory(
                    ownerId = initiatingOwner,
                    name = name,
                    icon = state.createCategoryIcon,
                    color = state.createCategoryColor,
                    parentId = state.createParentId,
                    categoryType = submittedType,
                )
                if (!isOwnerActive(initiatingOwner, epoch)) return@launchForOwner
                result.fold(
                    onSuccess = {
                        closeCreateDialog()
                        _uiState.update { it.copy(isSaving = false, successMessage = "Categoría creada con éxito") }
                    },
                    onFailure = { error ->
                        _uiState.update {
                            it.copy(
                                isSaving = false,
                                errorMessage = com.kipu.app.feature.categories.presentation.mapCategoryErrorToSpanish(
                                    error,
                                    "Error al crear la categoría",
                                ),
                            )
                        }
                    }
                )
            }
        }
    }

    fun toggleCategoryActive(categoryId: CategoryId, currentActive: Boolean) {
        val initiatingOwner = currentUserId ?: return
        launchForOwner(initiatingOwner) { epoch ->
            val targetState = !currentActive
            val result = setCategoryActive(categoryId, targetState)
            if (!isOwnerActive(initiatingOwner, epoch)) return@launchForOwner
            result.onFailure { error ->
                _uiState.update {
                    it.copy(
                        errorMessage = com.kipu.app.feature.categories.presentation.mapCategoryErrorToSpanish(
                            error,
                            "Error al actualizar el estado de la categoría",
                        ),
                    )
                }
            }
        }
    }

    fun clearErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearSuccessMessage() {
        _uiState.update { it.copy(successMessage = null) }
    }

    private fun launchForOwner(owner: UserId, action: suspend (Long) -> Unit) {
        val epoch = ownerEpoch
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                if (isOwnerActive(owner, epoch)) action(epoch)
            } finally {
                ownerCommandJobs.remove(currentCoroutineContext()[Job])
            }
        }
        ownerCommandJobs += job
        job.start()
    }

    private suspend fun isOwnerActive(owner: UserId, epoch: Long): Boolean {
        currentCoroutineContext().ensureActive()
        return ownerEpoch == epoch && currentUserId == owner &&
            (sessionCoordinator.localAccess.value as? LocalAccess.Available)?.userId == owner.value
    }
}
