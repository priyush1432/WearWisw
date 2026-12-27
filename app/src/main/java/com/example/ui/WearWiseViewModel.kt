package com.example.ui

import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiStylistRepository
import com.example.data.AnalyzedGarmentDraft
import com.example.data.Occasion
import com.example.data.OutfitRecommendation
import com.example.data.OutfitSource
import com.example.data.PhotoStorageManager
import com.example.data.Season
import com.example.data.UiState
import com.example.data.UserProfile
import com.example.data.WardrobeCategory
import com.example.data.WardrobeItem
import com.example.data.WardrobeRepository
import com.example.data.WeatherInfo
import com.example.data.WeatherRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "WearWiseVM"
private const val STOP_TIMEOUT_MILLIS = 5000L

data class AnalysisProgress(
    val current: Int,
    val total: Int
)

class WearWiseViewModel(
    private val wardrobeRepository: WardrobeRepository,
    private val aiRepository: AiStylistRepository,
    private val weatherRepository: WeatherRepository,
    private val photoStorage: PhotoStorageManager,
    val currentUserId: String,
    initialDisplayName: String
) : ViewModel() {

    val profileState: StateFlow<UserProfile?> = wardrobeRepository.observeProfile(currentUserId)
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing profile", fsError ?: error)
            emit(null)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

    val wardrobeState: StateFlow<UiState<List<WardrobeItem>>> = wardrobeRepository.observeWardrobe(currentUserId)
        .map<List<WardrobeItem>, UiState<List<WardrobeItem>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing wardrobe", root)
            emit(UiState.Error(root.message ?: "Failed to load wardrobe."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    val outfitsState: StateFlow<UiState<List<OutfitRecommendation>>> = wardrobeRepository.observeOutfits(currentUserId)
        .map<List<OutfitRecommendation>, UiState<List<OutfitRecommendation>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Error observing outfits", root)
            emit(UiState.Error(root.message ?: "Failed to load outfits."))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), UiState.Loading)

    private val _weatherState = MutableStateFlow<WeatherInfo?>(null)
    val weatherState: StateFlow<WeatherInfo?> = _weatherState.asStateFlow()

    private val _isLoadingWeather = MutableStateFlow(false)
    val isLoadingWeather: StateFlow<Boolean> = _isLoadingWeather.asStateFlow()

    private val _isStyling = MutableStateFlow(false)
    val isStyling: StateFlow<Boolean> = _isStyling.asStateFlow()

    private val _activeStylingLabel = MutableStateFlow("")
    val activeStylingLabel: StateFlow<String> = _activeStylingLabel.asStateFlow()

    private val _featuredOutfitId = MutableStateFlow<String?>(null)
    val featuredOutfitId: StateFlow<String?> = _featuredOutfitId.asStateFlow()

    private val _occasionOutfitId = MutableStateFlow<String?>(null)
    val occasionOutfitId: StateFlow<String?> = _occasionOutfitId.asStateFlow()

    private val _selectedOccasion = MutableStateFlow(Occasion.OFFICE)
    val selectedOccasion: StateFlow<Occasion> = _selectedOccasion.asStateFlow()

    private val _selectedCategory = MutableStateFlow<WardrobeCategory?>(null)
    val selectedCategory: StateFlow<WardrobeCategory?> = _selectedCategory.asStateFlow()

    private val _analysisProgress = MutableStateFlow<AnalysisProgress?>(null)
    val analysisProgress: StateFlow<AnalysisProgress?> = _analysisProgress.asStateFlow()

    private val _pendingDrafts = MutableStateFlow<List<AnalyzedGarmentDraft>>(emptyList())
    val pendingDrafts: StateFlow<List<AnalyzedGarmentDraft>> = _pendingDrafts.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

    init {
        viewModelScope.launch {
            wardrobeRepository.ensureUserProfile(currentUserId, initialDisplayName)
        }
        refreshWeatherForCity("New York", persistCity = false)
        viewModelScope.launch {
            profileState.collect { profile ->
                val savedCity = profile?.city?.trim()
                if (!savedCity.isNullOrBlank() && _weatherState.value?.city?.equals(savedCity, ignoreCase = true) != true) {
                    refreshWeatherForCity(savedCity, persistCity = false)
                }
            }
        }
    }

    fun selectCategory(category: WardrobeCategory?) {
        _selectedCategory.value = category
    }

    fun selectOccasion(occasion: Occasion) {
        _selectedOccasion.value = occasion
    }

    fun refreshWeatherForCity(city: String, persistCity: Boolean = true) {
        viewModelScope.launch {
            _isLoadingWeather.value = true
            val result = weatherRepository.fetchWeatherForCity(city)
            result.onSuccess { info ->
                _weatherState.value = info
                if (persistCity) {
                    wardrobeRepository.updateProfileCity(currentUserId, info.city)
                    _snackbarEvents.tryEmit("Weather updated for ${info.city}")
                }
            }.onFailure { err ->
                if (persistCity) {
                    _snackbarEvents.tryEmit(err.message ?: "Could not fetch weather for $city")
                }
            }
            _isLoadingWeather.value = false
        }
    }

    fun refreshWeatherFromGps() {
        viewModelScope.launch {
            _isLoadingWeather.value = true
            val fallback = profileState.value?.city ?: _weatherState.value?.city ?: "New York"
            weatherRepository.fetchWeatherFromDeviceLocation(fallback)
                .onSuccess { info ->
                    _weatherState.value = info
                    wardrobeRepository.updateProfileCity(currentUserId, info.city)
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not read local weather.")
                }
            _isLoadingWeather.value = false
        }
    }

    fun processUploadedPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val drafts = mutableListOf<AnalyzedGarmentDraft>()
            _analysisProgress.value = AnalysisProgress(current = 1, total = uris.size)
            var lastError: String? = null

            uris.forEachIndexed { index, uri ->
                _analysisProgress.value = AnalysisProgress(current = index + 1, total = uris.size)
                try {
                    val processed = photoStorage.processAndPersistUri(currentUserId, uri)
                    val aiResult = aiRepository.analyzeGarmentPhoto(
                        bitmap = processed.visionBitmap,
                        localPhotoPath = processed.localPath,
                        thumbnailBase64 = processed.thumbnailBase64
                    )
                    aiResult.onSuccess { draft ->
                        drafts.add(draft)
                    }.onFailure { err ->
                        lastError = err.message
                        // Fallback draft keeps the real photo so the user can categorize manually instead of losing their upload
                        drafts.add(
                            AnalyzedGarmentDraft(
                                draftId = java.util.UUID.randomUUID().toString(),
                                localPhotoPath = processed.localPath,
                                thumbnailBase64 = processed.thumbnailBase64,
                                name = "New Wardrobe Item",
                                category = WardrobeCategory.SHIRTS,
                                color = "Black",
                                style = "Minimal",
                                season = Season.ALL_SEASON,
                                occasions = listOf(Occasion.CASUAL),
                                description = ""
                            )
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Failed processing photo URI", e)
                    lastError = e.localizedMessage ?: "Failed to read photo."
                }
            }

            _analysisProgress.value = null
            if (drafts.isNotEmpty()) {
                _pendingDrafts.value = _pendingDrafts.value + drafts
                if (lastError != null) {
                    _snackbarEvents.tryEmit("AI tagging unavailable: $lastError. Review details manually.")
                }
            } else {
                _snackbarEvents.tryEmit(lastError ?: "Could not process selected photo(s).")
            }
        }
    }

    fun updateDraft(updated: AnalyzedGarmentDraft) {
        _pendingDrafts.value = _pendingDrafts.value.map {
            if (it.draftId == updated.draftId) updated else it
        }
    }

    fun discardDraft(draftId: String) {
        val target = _pendingDrafts.value.firstOrNull { it.draftId == draftId }
        if (target != null) {
            photoStorage.deleteLocalPhoto(target.localPhotoPath)
        }
        _pendingDrafts.value = _pendingDrafts.value.filterNot { it.draftId == draftId }
    }

    fun discardAllDrafts() {
        _pendingDrafts.value.forEach { photoStorage.deleteLocalPhoto(it.localPhotoPath) }
        _pendingDrafts.value = emptyList()
    }

    fun saveDraft(draft: AnalyzedGarmentDraft) {
        viewModelScope.launch {
            wardrobeRepository.addWardrobeItem(draft)
                .onSuccess {
                    _pendingDrafts.value = _pendingDrafts.value.filterNot { it.draftId == draft.draftId }
                    _snackbarEvents.tryEmit("Added ${draft.name} to ${draft.category.displayName}")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Failed to save item.")
                }
        }
    }

    fun saveAllDrafts() {
        val batch = _pendingDrafts.value
        if (batch.isEmpty()) return
        viewModelScope.launch {
            var saved = 0
            for (draft in batch) {
                wardrobeRepository.addWardrobeItem(draft).onSuccess {
                    saved++
                    _pendingDrafts.value = _pendingDrafts.value.filterNot { it.draftId == draft.draftId }
                }
            }
            if (saved > 0) {
                _snackbarEvents.tryEmit("Added $saved item${if (saved == 1) "" else "s"} to your wardrobe")
            } else {
                _snackbarEvents.tryEmit("Could not save items. Please try again.")
            }
        }
    }

    fun updateWardrobeItem(
        itemId: String,
        name: String,
        category: WardrobeCategory,
        color: String,
        style: String,
        season: Season,
        occasions: List<Occasion>,
        description: String
    ) {
        viewModelScope.launch {
            wardrobeRepository.updateWardrobeItem(
                itemId = itemId,
                name = name,
                category = category,
                color = color,
                style = style,
                season = season,
                occasions = occasions,
                description = description
            ).onSuccess {
                _snackbarEvents.tryEmit("Item updated")
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not update item.")
            }
        }
    }

    fun toggleItemFavorite(item: WardrobeItem) {
        viewModelScope.launch {
            wardrobeRepository.toggleItemFavorite(item.id, !item.favorite)
                .onFailure { err -> _snackbarEvents.tryEmit(err.message ?: "Update failed.") }
        }
    }

    fun deleteWardrobeItem(item: WardrobeItem) {
        viewModelScope.launch {
            wardrobeRepository.deleteWardrobeItem(item.id)
                .onSuccess {
                    photoStorage.deleteLocalPhoto(item.localPhotoPath)
                    _snackbarEvents.tryEmit("Removed ${item.name}")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not delete item.")
                }
        }
    }

    fun generateTodaysOutfit() {
        generateOutfitInternal(
            occasion = Occasion.DAILY,
            source = OutfitSource.TODAY,
            label = "Styling Today's Look…"
        )
    }

    fun triggerSurpriseMe() {
        generateOutfitInternal(
            occasion = Occasion.CASUAL,
            source = OutfitSource.SURPRISE,
            label = "Creating a fresh Surprise combo…"
        )
    }

    fun generateOccasionOutfit(occasion: Occasion) {
        _selectedOccasion.value = occasion
        generateOutfitInternal(
            occasion = occasion,
            source = OutfitSource.OCCASION,
            label = "Styling for ${occasion.displayName}…"
        )
    }

    private fun generateOutfitInternal(
        occasion: Occasion,
        source: OutfitSource,
        label: String
    ) {
        if (_isStyling.value) return
        val wardrobe = (wardrobeState.value as? UiState.Success)?.data.orEmpty()
        if (wardrobe.size < 2) {
            _snackbarEvents.tryEmit("Add at least 2 items to your wardrobe to unlock AI outfits.")
            return
        }

        val existingOutfits = (outfitsState.value as? UiState.Success)?.data.orEmpty()
        val avoided = existingOutfits.map { it.comboSignature }.distinct()

        viewModelScope.launch {
            _isStyling.value = true
            _activeStylingLabel.value = label
            try {
                val aiResult = aiRepository.generateOutfit(
                    wardrobe = wardrobe,
                    occasion = occasion,
                    source = source,
                    weather = _weatherState.value,
                    avoidedSignatures = avoided,
                    previousOutfitCount = existingOutfits.size
                )
                aiResult.onSuccess { draft ->
                    wardrobeRepository.saveOutfit(draft)
                        .onSuccess { saved ->
                            if (source == OutfitSource.OCCASION) {
                                _occasionOutfitId.value = saved.id
                            } else {
                                _featuredOutfitId.value = saved.id
                            }
                            val prefix = if (source == OutfitSource.SURPRISE) "Surprise ready: " else "Styled: "
                            _snackbarEvents.tryEmit("$prefix${saved.title}")
                        }
                        .onFailure { err ->
                            _snackbarEvents.tryEmit(err.message ?: "Could not save outfit.")
                        }
                }.onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "AI styling failed. Please try again.")
                }
            } finally {
                _isStyling.value = false
                _activeStylingLabel.value = ""
            }
        }
    }

    fun toggleOutfitFavorite(outfit: OutfitRecommendation) {
        viewModelScope.launch {
            val next = !outfit.favorite
            wardrobeRepository.toggleOutfitFavorite(outfit.id, next)
                .onSuccess {
                    _snackbarEvents.tryEmit(if (next) "Saved to favourites" else "Removed from favourites")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not update favourite.")
                }
        }
    }

    fun markOutfitWorn(outfit: OutfitRecommendation) {
        val wardrobe = (wardrobeState.value as? UiState.Success)?.data.orEmpty()
        viewModelScope.launch {
            wardrobeRepository.markOutfitWorn(outfit, wardrobe)
                .onSuccess { _snackbarEvents.tryEmit("Logged as worn today") }
                .onFailure { err -> _snackbarEvents.tryEmit(err.message ?: "Could not log outfit.") }
        }
    }

    fun deleteOutfit(outfit: OutfitRecommendation) {
        viewModelScope.launch {
            wardrobeRepository.deleteOutfit(outfit.id)
                .onSuccess {
                    if (_featuredOutfitId.value == outfit.id) _featuredOutfitId.value = null
                    if (_occasionOutfitId.value == outfit.id) _occasionOutfitId.value = null
                    _snackbarEvents.tryEmit("Outfit removed from history")
                }
                .onFailure { err ->
                    _snackbarEvents.tryEmit(err.message ?: "Could not delete outfit.")
                }
        }
    }
}
