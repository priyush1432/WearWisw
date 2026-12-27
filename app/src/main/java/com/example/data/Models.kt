package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class WardrobeCategory(val displayName: String, val singularLabel: String) {
    SHIRTS("Shirts", "Shirt"),
    T_SHIRTS("T-Shirts", "T-Shirt"),
    JEANS("Jeans", "Jeans"),
    TROUSERS("Trousers", "Trousers"),
    SHOES("Shoes", "Shoes"),
    WATCHES("Watches", "Watch"),
    SUNGLASSES("Sunglasses", "Sunglasses"),
    BELTS("Belts", "Belt"),
    JACKETS("Jackets", "Jacket");

    companion object {
        fun fromRaw(raw: String?): WardrobeCategory {
            val normalized = raw.orEmpty().trim().uppercase().replace("-", "_").replace(" ", "_")
            return entries.firstOrNull { it.name == normalized }
                ?: when (normalized) {
                    "SHIRT", "DRESS_SHIRT", "BUTTON_DOWN" -> SHIRTS
                    "TSHIRT", "T_SHIRT", "TEE", "POLO" -> T_SHIRTS
                    "DENIM", "JEAN" -> JEANS
                    "PANTS", "CHINOS", "SLACKS", "TROUSER" -> TROUSERS
                    "SHOE", "SNEAKERS", "LOAFERS", "BOOTS", "FOOTWEAR" -> SHOES
                    "WATCH", "TIMEPIECE" -> WATCHES
                    "SUNGLASS", "SHADES", "EYEWEAR" -> SUNGLASSES
                    "BELT" -> BELTS
                    "JACKET", "BLAZER", "COAT", "OUTERWEAR", "HOODIE" -> JACKETS
                    else -> SHIRTS
                }
        }
    }
}

enum class Season(val displayName: String) {
    ALL_SEASON("All Season"),
    SUMMER("Summer"),
    WINTER("Winter"),
    MONSOON("Monsoon");

    companion object {
        fun fromRaw(raw: String?): Season =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ALL_SEASON
    }
}

enum class Occasion(val displayName: String, val subtitle: String) {
    DAILY("Daily", "Effortless everyday look"),
    OFFICE("Office", "Sharp, composed & work-ready"),
    COLLEGE("College", "Relaxed, smart & comfortable"),
    PARTY("Party", "Bold, elevated & night-out ready"),
    WEDDING("Wedding", "Refined & celebration-worthy"),
    DATE("Date", "Confident, effortless & polished"),
    TRAVEL("Travel", "Breathable, versatile & transit-proof"),
    CASUAL("Casual", "Easygoing off-duty style");

    companion object {
        val stylableOccasions: List<Occasion> = listOf(
            OFFICE, COLLEGE, PARTY, WEDDING, DATE, TRAVEL, CASUAL
        )

        fun fromRaw(raw: String?): Occasion =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: CASUAL
    }
}

enum class OutfitSource(val displayName: String) {
    TODAY("Today's Pick"),
    SURPRISE("Surprise Me"),
    OCCASION("Occasion"),
    STYLIST("AI Stylist");

    companion object {
        fun fromRaw(raw: String?): OutfitSource =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: TODAY
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val city: String = "New York",
    val preferredStyle: String = "Minimal",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class WardrobeItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val category: String = WardrobeCategory.SHIRTS.name,
    val color: String = "Black",
    val style: String = "Minimal",
    val season: String = Season.ALL_SEASON.name,
    val occasions: List<String> = listOf(Occasion.CASUAL.name),
    val description: String = "",
    val localPhotoPath: String = "",
    val thumbnailBase64: String = "",
    val wearCount: Long = 0L,
    val favorite: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val categoryEnum: WardrobeCategory get() = WardrobeCategory.fromRaw(category)
    val seasonEnum: Season get() = Season.fromRaw(season)
}

@Keep
@IgnoreExtraProperties
data class OutfitRecommendation(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val occasion: String = Occasion.DAILY.name,
    val source: String = OutfitSource.TODAY.name,
    val itemIds: List<String> = emptyList(),
    val comboSignature: String = "",
    val stylingNote: String = "",
    val colorHarmony: String = "",
    val weatherTip: String = "",
    val weatherSummary: String = "",
    val vibe: String = "",
    val confidenceScore: Long = 90L,
    val favorite: Boolean = false,
    val worn: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val occasionEnum: Occasion get() = Occasion.fromRaw(occasion)
    val sourceEnum: OutfitSource get() = OutfitSource.fromRaw(source)
}

data class WeatherInfo(
    val city: String,
    val temperatureC: Int,
    val feelsLikeC: Int,
    val condition: String,
    val isRainy: Boolean,
    val humidityPercent: Int,
    val windKph: Int
) {
    val compactSummary: String get() = "${temperatureC}°C · $condition"
    val fullPromptSummary: String
        get() = "$city: ${temperatureC}°C (feels like ${feelsLikeC}°C), $condition, humidity $humidityPercent%, wind ${windKph} km/h"
}

data class AnalyzedGarmentDraft(
    val draftId: String,
    val localPhotoPath: String,
    val thumbnailBase64: String,
    val name: String,
    val category: WardrobeCategory,
    val color: String,
    val style: String,
    val season: Season,
    val occasions: List<Occasion>,
    val description: String
)

data class GeneratedOutfitDraft(
    val title: String,
    val occasion: Occasion,
    val source: OutfitSource,
    val itemIds: List<String>,
    val comboSignature: String,
    val stylingNote: String,
    val colorHarmony: String,
    val weatherTip: String,
    val weatherSummary: String,
    val vibe: String,
    val confidenceScore: Int
)

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
