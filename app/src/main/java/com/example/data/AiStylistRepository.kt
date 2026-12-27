package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "AiStylistRepository"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val SURPRISE_VIBES = listOf(
    "Monochrome Minimal",
    "High-Contrast Editorial",
    "Relaxed Quiet Luxury",
    "Sharp Architectural",
    "Weekend Off-Duty",
    "Evening Edge",
    "Smart Street Tailored",
    "Effortless Neutral Layers",
    "Crisp Contemporary Classic",
    "Gallery-Opening Chic"
)

class AiStylistRepository {

    private val garmentSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Concise 2-5 word garment or accessory title, e.g. 'Black Wool Blazer' or 'Silver Mesh Watch'"),
            "category" to Schema.enumeration(
                values = WardrobeCategory.entries.map { it.name },
                description = "Exact wardrobe category matching the item"
            ),
            "color" to Schema.string(description = "Primary color name, e.g. 'Obsidian Black', 'White', 'Navy', 'Tan'"),
            "style" to Schema.string(description = "Primary fashion style, e.g. 'Minimal', 'Formal', 'Smart Casual', 'Streetwear', 'Classic'"),
            "season" to Schema.enumeration(
                values = Season.entries.map { it.name },
                description = "Most suitable season"
            ),
            "occasions" to Schema.array(
                items = Schema.enumeration(values = Occasion.stylableOccasions.map { it.name }),
                description = "1 to 4 best suited occasions"
            ),
            "description" to Schema.string(description = "Short 1-sentence styling description noting fabric/fit/finish")
        )
    )

    private val outfitSchema = Schema.obj(
        properties = mapOf(
            "title" to Schema.string(description = "Refined 2-4 word editorial outfit name"),
            "itemIds" to Schema.array(
                items = Schema.string(),
                description = "Exact document IDs strictly chosen from the provided OWNED_WARDROBE JSON list"
            ),
            "stylingNote" to Schema.string(description = "2 concise sentences explaining why these exact pieces work together and how to wear them"),
            "colorHarmony" to Schema.string(description = "Short phrase describing the color palette balance"),
            "weatherTip" to Schema.string(description = "Short practical tip tailored to the weather summary"),
            "confidenceScore" to Schema.integer(description = "Style cohesion score from 80 to 99")
        )
    )

    private fun garmentConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = garmentSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private fun outfitConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = outfitSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryGarmentModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = garmentConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackGarmentModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = garmentConfig(ThinkingLevel.MINIMAL)
        )
    }

    private val primaryOutfitModel by lazy {
        Firebase.ai.generativeModel(
            modelName = PRIMARY_MODEL,
            generationConfig = outfitConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackOutfitModel by lazy {
        Firebase.ai.generativeModel(
            modelName = FALLBACK_MODEL,
            generationConfig = outfitConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model transient failure; falling back to $FALLBACK_MODEL", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun analyzeGarmentPhoto(
        bitmap: Bitmap,
        localPhotoPath: String,
        thumbnailBase64: String
    ): Result<AnalyzedGarmentDraft> {
        return try {
            val prompt = content {
                image(bitmap)
                text(
                    "You are WearWise AI, a luxury personal fashion stylist. Inspect the garment, footwear, watch, sunglasses, belt, or jacket in this photo. " +
                        "Identify its concise title, exact category from the schema enum, primary color, style, best season, suitable occasions, and a 1-sentence styling description."
                )
            }

            val jsonText = runWithFallback(primaryGarmentModel, fallbackGarmentModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonText.isBlank()) {
                return Result.failure(IllegalStateException("AI returned an empty analysis."))
            }

            val obj = JSONObject(jsonText)
            val category = WardrobeCategory.fromRaw(obj.optString("category"))
            val season = Season.fromRaw(obj.optString("season"))
            val occasionsArr = obj.optJSONArray("occasions")
            val parsedOccasions = buildList {
                if (occasionsArr != null) {
                    for (i in 0 until occasionsArr.length()) {
                        val occ = Occasion.fromRaw(occasionsArr.optString(i))
                        if (occ != Occasion.DAILY && occ !in this) add(occ)
                    }
                }
            }.ifEmpty { listOf(Occasion.CASUAL) }

            Result.success(
                AnalyzedGarmentDraft(
                    draftId = UUID.randomUUID().toString(),
                    localPhotoPath = localPhotoPath,
                    thumbnailBase64 = thumbnailBase64,
                    name = obj.optString("name", category.singularLabel).trim().ifBlank { category.singularLabel }.take(80),
                    category = category,
                    color = obj.optString("color", "Black").trim().ifBlank { "Black" }.take(40),
                    style = obj.optString("style", "Minimal").trim().ifBlank { "Minimal" }.take(40),
                    season = season,
                    occasions = parsedOccasions.take(4),
                    description = obj.optString("description", "").trim().take(300)
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Garment analysis timed out", e)
            Result.failure(Exception("AI photo analysis timed out. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Garment analysis failed", e)
            Result.failure(e)
        }
    }

    suspend fun generateOutfit(
        wardrobe: List<WardrobeItem>,
        occasion: Occasion,
        source: OutfitSource,
        weather: WeatherInfo?,
        avoidedSignatures: List<String>,
        previousOutfitCount: Int
    ): Result<GeneratedOutfitDraft> {
        if (wardrobe.size < 2) {
            return Result.failure(
                IllegalStateException("Add at least 2 items to your wardrobe so WearWise AI can build an outfit.")
            )
        }

        val ownedById = wardrobe.associateBy { it.id }
        val chosenVibe = if (source == OutfitSource.SURPRISE) {
            SURPRISE_VIBES.shuffled().first()
        } else {
            when (occasion) {
                Occasion.OFFICE -> "Sharp Architectural Tailoring"
                Occasion.COLLEGE -> "Effortless Campus Minimal"
                Occasion.PARTY -> "After-Hours Monochrome Edge"
                Occasion.WEDDING -> "Refined Evening Elegance"
                Occasion.DATE -> "Quiet Luxury Magnetism"
                Occasion.TRAVEL -> "Sleek Elevated Comfort"
                Occasion.CASUAL -> "Clean Off-Duty Minimal"
                Occasion.DAILY -> "Daily Editorial Cohesion"
            }
        }

        val catalogLines = wardrobe.joinToString("\n") { item ->
            "- id=\"${item.id}\" | category=${item.category} | name=\"${item.name}\" | color=\"${item.color}\" | style=\"${item.style}\" | season=${item.season} | occasions=${item.occasions.joinToString(",")} | wears=${item.wearCount}"
        }

        val avoidedText = if (avoidedSignatures.isNotEmpty()) {
            avoidedSignatures.take(15).joinToString("\n") { "- [$it]" }
        } else {
            "None yet."
        }

        val weatherText = weather?.fullPromptSummary ?: "Weather unavailable; aim for versatile all-season layering."

        val surpriseInstruction = if (source == OutfitSource.SURPRISE) {
            "THIS IS A SURPRISE ME REQUEST (#${previousOutfitCount + 1}). Choose an unexpectedly fresh, stylish combination " +
                "leaning into the \"$chosenVibe\" direction. Do NOT repeat any of the avoided item ID combinations below if a new valid pairing exists."
        } else {
            "Style a cohesive outfit tailored specifically for ${occasion.displayName} (${occasion.subtitle}) with a \"$chosenVibe\" direction."
        }

        val prompt = """
            You are WearWise AI, a discerning luxury fashion stylist.
            CRITICAL RULE: Select ONLY exact `id` strings from OWNED_WARDROBE below. Never invent IDs or suggest clothes the user does not own.
            Pick a complete outfit: ideally 1 top (SHIRTS or T_SHIRTS), 1 bottom (JEANS or TROUSERS), 1 footwear (SHOES), plus optional JACKETS if weather/occasion suits, and up to 2–3 accessories (WATCHES, SUNGLASSES, BELTS) when owned. If the user only owns a few items, pick the best harmonious subset of 2 or more items.

            $surpriseInstruction
            Weather context: $weatherText

            AVOIDED_COMBINATIONS (sorted comma-separated item IDs — DO NOT repeat these whenever another combination is possible):
            $avoidedText

            OWNED_WARDROBE (${wardrobe.size} items):
            $catalogLines
        """.trimIndent()

        return try {
            val jsonText = runWithFallback(primaryOutfitModel, fallbackOutfitModel) { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    buffer.append(chunk.text.orEmpty())
                }
                buffer.toString()
            }

            if (jsonText.isBlank()) {
                return Result.failure(IllegalStateException("AI returned an empty outfit recommendation."))
            }

            val obj = JSONObject(jsonText)
            val idsArr = obj.optJSONArray("itemIds")
            val validIds = buildList {
                if (idsArr != null) {
                    for (i in 0 until idsArr.length()) {
                        val candidate = idsArr.optString(i).trim()
                        if (candidate in ownedById && candidate !in this) {
                            add(candidate)
                        }
                    }
                }
            }

            // Guarantee strictly owned items and non-empty result
            if (validIds.isEmpty()) {
                return Result.failure(IllegalStateException("AI could not match owned items. Please try again."))
            }

            val sortedSignature = validIds.sorted().joinToString(",")
            Result.success(
                GeneratedOutfitDraft(
                    title = obj.optString("title", chosenVibe).trim().ifBlank { chosenVibe }.take(100),
                    occasion = occasion,
                    source = source,
                    itemIds = validIds.take(12),
                    comboSignature = sortedSignature.take(500),
                    stylingNote = obj.optString("stylingNote", "Clean pairing built strictly from your wardrobe.").trim().take(600),
                    colorHarmony = obj.optString("colorHarmony", "").trim().take(160),
                    weatherTip = obj.optString("weatherTip", "").trim().take(200),
                    weatherSummary = weather?.compactSummary.orEmpty().take(120),
                    vibe = chosenVibe.take(60),
                    confidenceScore = obj.optInt("confidenceScore", 92).coerceIn(80, 99)
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Outfit generation timed out", e)
            Result.failure(Exception("Styling took too long. Please tap again to retry."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Outfit generation failed", e)
            Result.failure(e)
        }
    }
}
