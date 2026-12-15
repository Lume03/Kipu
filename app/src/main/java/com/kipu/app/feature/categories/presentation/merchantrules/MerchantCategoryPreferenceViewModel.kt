package com.kipu.app.feature.categories.presentation.merchantrules

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kipu.app.core.finance.domain.model.UserId
import com.kipu.app.core.session.LocalAccess
import com.kipu.app.core.session.SessionCoordinator
import com.kipu.app.feature.categories.domain.CategoriesRepository
import com.kipu.app.feature.categories.presentation.components.MERCHANT_SEARCH_DEBOUNCE_MS
import com.kipu.app.feature.categories.domain.CategoryRules
import com.kipu.app.feature.categories.domain.model.Category
import com.kipu.app.feature.categories.domain.model.CategoryPresentation
import com.kipu.app.feature.categories.domain.model.MerchantCatalogEntry
import com.kipu.app.feature.categories.domain.model.MerchantCategoryPreference
import com.kipu.app.feature.categories.domain.usecase.CategoryItem
import com.kipu.app.feature.categories.domain.usecase.DeleteMerchantCategoryPreference
import com.kipu.app.feature.categories.domain.usecase.SetMerchantCategoryPreference
import com.kipu.app.feature.movements.presentation.CategoryOption
import com.kipu.app.feature.movements.presentation.toCategoryOption
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MerchantCategoryChoice(
    val category: Category,
    val option: CategoryOption,
) {
    val displayName: String get() = option.name
}

data class MerchantCategoryPreferenceUiState(
    val ownerId: UserId? = null,
    val merchants: List<MerchantCatalogEntry> = emptyList(),
    val catalog: List<MerchantCatalogEntry> = emptyList(),
    val merchantQuery: String = "",
    val selectedMerchant: MerchantCatalogEntry? = null,
    val eligibleCategories: List<MerchantCategoryChoice> = emptyList(),
    val selectedCategoryId: com.kipu.app.feature.categories.domain.model.CategoryId? = null,
    val categoryChoiceDirty: Boolean = false,
    val allPreferences: List<MerchantCategoryPreference> = emptyList(),
    val existingPreference: MerchantCategoryPreference? = null,
    val needsNewChoice: Boolean = false,
    val isSaving: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
)

@HiltViewModel
class MerchantCategoryPreferenceViewModel @Inject constructor(
    private val repository: CategoriesRepository,
    private val sessionCoordinator: SessionCoordinator,
    private val setPreference: SetMerchantCategoryPreference,
    private val deletePreference: DeleteMerchantCategoryPreference,
) : ViewModel() {
    private val _uiState = MutableStateFlow(MerchantCategoryPreferenceUiState())
    val uiState = _uiState.asStateFlow()
    private var merchantSearchJob: Job? = null
    private var ownerObservationJob: Job? = null

    init {
        viewModelScope.launch {
            sessionCoordinator.localAccess.collectLatest { access ->
                ownerObservationJob?.cancel()
                val owner = (access as? LocalAccess.Available)?.userId?.let(::UserId)
                _uiState.value = MerchantCategoryPreferenceUiState(ownerId = owner)
                if (owner != null) {
                    ownerObservationJob = launch {
                        combine(
                            repository.observeMerchantCatalog(),
                            repository.observeCategories(owner),
                            repository.observeCategoryPresentations(owner),
                            repository.observeMerchantCategoryPreferences(owner),
                        ) { catalog, categories, presentations, preferences ->
                            PreferenceSnapshot(catalog, categories, presentations, preferences)
                        }.collect { snapshot -> applySnapshot(owner, snapshot) }
                    }
                }
            }
        }
    }

    fun onMerchantQueryChange(value: String) {
        merchantSearchJob?.cancel()
        _uiState.update {
            it.copy(
                merchantQuery = value,
                merchants = emptyList(),
                selectedMerchant = null,
                existingPreference = null,
                categoryChoiceDirty = false,
                message = null,
                isError = false,
            )
        }
        if (value.isBlank()) return
        merchantSearchJob = viewModelScope.launch {
            delay(MERCHANT_SEARCH_DEBOUNCE_MS)
            repository.searchMerchants(value).collectLatest { results ->
                _uiState.update { it.copy(merchants = results.filter(MerchantCatalogEntry::isActive)) }
            }
        }
    }

    fun onSelectMerchant(merchant: MerchantCatalogEntry) {
        merchantSearchJob?.cancel()
        val state = _uiState.value
        val preference = state.allPreferences.firstOrNull {
            it.ownerId == state.ownerId && it.merchantId == merchant.id && it.deletedAt == null
        }
        val categoryAvailable = preference?.categoryId?.let { id -> state.eligibleCategories.any { it.category.id == id } } == true
        val unavailable = preference != null && !categoryAvailable
        _uiState.update {
            it.copy(
                selectedMerchant = merchant,
                existingPreference = preference,
                categoryChoiceDirty = false,
                merchantQuery = merchant.name,
                merchants = emptyList(),
                selectedCategoryId = preference?.categoryId?.takeIf { categoryAvailable },
                needsNewChoice = unavailable,
                message = if (unavailable) {
                    "La categoría guardada ya no está disponible. Elige otra."
                } else null,
                isError = unavailable,
            )
        }
    }

    fun onSelectCategory(categoryId: com.kipu.app.feature.categories.domain.model.CategoryId) {
        if (_uiState.value.eligibleCategories.none { it.category.id == categoryId }) return
        _uiState.update { it.copy(selectedCategoryId = categoryId, categoryChoiceDirty = true, needsNewChoice = false, message = null, isError = false) }
    }

    fun onSave() {
        val state = _uiState.value
        if (state.isSaving) return
        val owner = state.ownerId ?: return
        val merchant = state.selectedMerchant ?: return
        val categoryId = state.selectedCategoryId ?: return
        _uiState.update { it.copy(isSaving = true, message = null, isError = false) }
        viewModelScope.launch {
            val result = setPreference(owner, merchant.id, categoryId)
            _uiState.update {
                it.copy(
                    isSaving = false,
                    categoryChoiceDirty = it.categoryChoiceDirty && !(result.isSuccess && it.selectedCategoryId == categoryId),
                    message = if (result.isSuccess) "Preferencia guardada para operaciones futuras." else
                        com.kipu.app.feature.categories.presentation.mapCategoryErrorToSpanish(
                            result.exceptionOrNull(),
                            "No se pudo guardar la preferencia.",
                        ),
                    isError = result.isFailure,
                    needsNewChoice = false,
                )
            }
        }
    }

    fun onClear() {
        val state = _uiState.value
        if (state.isSaving) return
        val owner = state.ownerId ?: return
        val merchant = state.selectedMerchant ?: return
        _uiState.update { it.copy(isSaving = true, message = null, isError = false) }
        viewModelScope.launch {
            val result = deletePreference(owner, merchant.id)
            _uiState.update {
                if (result.isSuccess) {
                    it.copy(
                        isSaving = false,
                        selectedCategoryId = null,
                        categoryChoiceDirty = false,
                        existingPreference = null,
                        needsNewChoice = false,
                        message = "Preferencia eliminada.",
                        isError = false,
                    )
                } else {
                    it.copy(
                        isSaving = false,
                        message = com.kipu.app.feature.categories.presentation.mapCategoryErrorToSpanish(
                            result.exceptionOrNull(),
                            "No se pudo eliminar la preferencia.",
                        ),
                        isError = true,
                    )
                }
            }
        }
    }

    private fun applySnapshot(owner: UserId, snapshot: PreferenceSnapshot) {
        val presentations = snapshot.presentations.associateBy(CategoryPresentation::categoryId)
        val byId = snapshot.categories.associateBy(Category::id)
        val eligible = snapshot.categories.filter { category ->
            val parent = category.parentId?.let(byId::get)
            CategoryRules.isEligibleForAssignment(category, parent) &&
                !category.isPlanLocked && parent?.isPlanLocked != true &&
                (category.ownerId == null || category.ownerId == owner)
        }.map { category ->
            val item = CategoryItem(category, presentations[category.id])
            val parent = category.parentId?.let(byId::get)?.let {
                CategoryItem(it, presentations[it.id])
            }
            MerchantCategoryChoice(
                category = category,
                option = item.toCategoryOption(parent).copy(
                    name = presentations[category.id]?.name ?: "Categoría personal",
                    parentName = parent?.let { presentations[it.category.id]?.name ?: "Categoría personal" },
                ),
            )
        }.sortedBy(MerchantCategoryChoice::displayName)
        val state = _uiState.value
        val merchant = state.selectedMerchant
        val preference = merchant?.let { selected ->
            snapshot.preferences.firstOrNull { it.ownerId == owner && it.merchantId == selected.id && it.deletedAt == null }
        }
        val preferenceIsEligible = preference?.categoryId?.let { id -> eligible.any { it.category.id == id } } == true
        _uiState.update {
            // A background snapshot may refresh labels and eligibility, but must not
            // replace a valid category the user is still choosing in this form.
            val keepDraft = it.categoryChoiceDirty && eligible.any { choice -> choice.category.id == it.selectedCategoryId }
            it.copy(
                ownerId = owner,
                catalog = snapshot.catalog,
                eligibleCategories = eligible,
                allPreferences = snapshot.preferences,
                existingPreference = preference,
                categoryChoiceDirty = keepDraft,
                selectedCategoryId = when {
                    keepDraft -> it.selectedCategoryId
                    preferenceIsEligible -> preference?.categoryId
                    it.selectedCategoryId != null && eligible.any { item -> item.category.id == it.selectedCategoryId } -> it.selectedCategoryId
                    else -> null
                },
                needsNewChoice = !keepDraft && preference != null && !preferenceIsEligible,
                message = if (!keepDraft && preference != null && !preferenceIsEligible) {
                    "La categoría guardada ya no está disponible. Elige otra."
                } else it.message,
                isError = if (!keepDraft && preference != null && !preferenceIsEligible) true else it.isError,
            )
        }
    }

    private data class PreferenceSnapshot(
        val catalog: List<MerchantCatalogEntry>,
        val categories: List<Category>,
        val presentations: List<CategoryPresentation>,
        val preferences: List<MerchantCategoryPreference>,
    )
}
