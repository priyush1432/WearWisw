package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class WardrobeRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to access your wardrobe.")

    fun observeProfile(userId: String): Flow<UserProfile?> = flow {
        val path = "users/$userId"
        emitAll(
            db.collection("users").document(userId)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeWardrobe(userId: String): Flow<List<WardrobeItem>> = flow {
        val path = "users/$userId/wardrobe"
        emitAll(
            db.collection("users").document(userId).collection("wardrobe")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(WardrobeItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeOutfits(userId: String): Flow<List<OutfitRecommendation>> = flow {
        val path = "users/$userId/outfits"
        emitAll(
            db.collection("users").document(userId).collection("outfits")
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(OutfitRecommendation::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        .sortedByDescending { it.createdAt?.seconds ?: 0L }
                }
                .catch { error ->
                    val fsError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsError == null && error is CancellationException) throw error
                    if (auth.currentUser?.uid == userId) {
                        handleFirestoreError(fsError ?: error, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(userId: String, displayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId) { "User mismatch." }
            val ref = db.collection("users").document(uid)
            val snap = ref.get().await()
            if (!snap.exists()) {
                val safeName = displayName.trim().ifBlank { "Stylist Member" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "city" to "New York",
                    "preferredStyle" to "Minimal",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfileCity(userId: String, city: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId()
            check(uid == userId)
            val cleanCity = city.trim().ifBlank { "New York" }.take(80)
            db.collection("users").document(uid).update(
                mapOf(
                    "city" to cleanCity,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun addWardrobeItem(draft: AnalyzedGarmentDraft): Result<WardrobeItem> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/wardrobe"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("wardrobe").document()
            path = docRef.path

            val safeName = draft.name.trim().ifBlank { draft.category.singularLabel }.take(80)
            val safeColor = draft.color.trim().ifBlank { "Black" }.take(40)
            val safeStyle = draft.style.trim().ifBlank { "Minimal" }.take(40)
            val safeOccasions = draft.occasions.map { it.name }.distinct().take(7)
            val safeDescription = draft.description.trim().take(300)
            val safeLocalPath = draft.localPhotoPath.trim().take(300)
            val safeThumb = draft.thumbnailBase64.take(40000)

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "name" to safeName,
                "category" to draft.category.name,
                "color" to safeColor,
                "style" to safeStyle,
                "season" to draft.season.name,
                "occasions" to safeOccasions,
                "wearCount" to 0L,
                "favorite" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safeDescription.isNotEmpty()) payload["description"] = safeDescription
            if (safeLocalPath.isNotEmpty()) payload["localPhotoPath"] = safeLocalPath
            if (safeThumb.isNotEmpty()) payload["thumbnailBase64"] = safeThumb

            docRef.set(payload).await()
            Result.success(
                WardrobeItem(
                    id = docRef.id,
                    userId = uid,
                    name = safeName,
                    category = draft.category.name,
                    color = safeColor,
                    style = safeStyle,
                    season = draft.season.name,
                    occasions = safeOccasions,
                    description = safeDescription,
                    localPhotoPath = safeLocalPath,
                    thumbnailBase64 = safeThumb,
                    wearCount = 0L,
                    favorite = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateWardrobeItem(
        itemId: String,
        name: String,
        category: WardrobeCategory,
        color: String,
        style: String,
        season: Season,
        occasions: List<Occasion>,
        description: String
    ): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/wardrobe/$itemId"
        return try {
            val uid = requireUserId()
            require(itemId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("wardrobe").document(itemId)
            path = docRef.path
            val payload = mapOf(
                "name" to name.trim().ifBlank { category.singularLabel }.take(80),
                "category" to category.name,
                "color" to color.trim().ifBlank { "Black" }.take(40),
                "style" to style.trim().ifBlank { "Minimal" }.take(40),
                "season" to season.name,
                "occasions" to occasions.map { it.name }.distinct().take(7),
                "description" to description.trim().take(300),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.update(payload).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleItemFavorite(itemId: String, favorite: Boolean): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/wardrobe/$itemId"
        return try {
            val uid = requireUserId()
            require(itemId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("wardrobe").document(itemId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "favorite" to favorite,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun incrementItemWear(itemId: String, nextCount: Long): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/wardrobe/$itemId"
        return try {
            val uid = requireUserId()
            require(itemId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("wardrobe").document(itemId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "wearCount" to nextCount.coerceIn(0L, 100000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteWardrobeItem(itemId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/wardrobe/$itemId"
        return try {
            val uid = requireUserId()
            require(itemId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("wardrobe").document(itemId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun saveOutfit(draft: GeneratedOutfitDraft): Result<OutfitRecommendation> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/outfits"
        return try {
            val uid = requireUserId()
            val docRef = db.collection("users").document(uid).collection("outfits").document()
            path = docRef.path

            val safeIds = draft.itemIds.distinct().take(12)
            require(safeIds.isNotEmpty()) { "Outfit must contain at least one wardrobe item." }
            val safeTitle = draft.title.trim().ifBlank { "Curated Monochrome Look" }.take(100)
            val safeSig = draft.comboSignature.trim().ifBlank { safeIds.sorted().joinToString(",") }.take(500)
            val safeNote = draft.stylingNote.trim().ifBlank { "Balanced pairing from your closet." }.take(600)
            val safeColorHarmony = draft.colorHarmony.trim().take(160)
            val safeWeatherTip = draft.weatherTip.trim().take(200)
            val safeWeatherSummary = draft.weatherSummary.trim().take(120)
            val safeVibe = draft.vibe.trim().take(60)
            val safeScore = draft.confidenceScore.coerceIn(0, 100).toLong()

            val payload = mutableMapOf<String, Any>(
                "userId" to uid,
                "title" to safeTitle,
                "occasion" to draft.occasion.name,
                "source" to draft.source.name,
                "itemIds" to safeIds,
                "comboSignature" to safeSig,
                "stylingNote" to safeNote,
                "confidenceScore" to safeScore,
                "favorite" to false,
                "worn" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (safeColorHarmony.isNotEmpty()) payload["colorHarmony"] = safeColorHarmony
            if (safeWeatherTip.isNotEmpty()) payload["weatherTip"] = safeWeatherTip
            if (safeWeatherSummary.isNotEmpty()) payload["weatherSummary"] = safeWeatherSummary
            if (safeVibe.isNotEmpty()) payload["vibe"] = safeVibe

            docRef.set(payload).await()
            Result.success(
                OutfitRecommendation(
                    id = docRef.id,
                    userId = uid,
                    title = safeTitle,
                    occasion = draft.occasion.name,
                    source = draft.source.name,
                    itemIds = safeIds,
                    comboSignature = safeSig,
                    stylingNote = safeNote,
                    colorHarmony = safeColorHarmony,
                    weatherTip = safeWeatherTip,
                    weatherSummary = safeWeatherSummary,
                    vibe = safeVibe,
                    confidenceScore = safeScore,
                    favorite = false,
                    worn = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun toggleOutfitFavorite(outfitId: String, favorite: Boolean): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/outfits/$outfitId"
        return try {
            val uid = requireUserId()
            require(outfitId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("outfits").document(outfitId)
            path = docRef.path
            docRef.update(
                mapOf(
                    "favorite" to favorite,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun markOutfitWorn(outfit: OutfitRecommendation, wardrobe: List<WardrobeItem>): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/outfits/${outfit.id}"
        return try {
            val uid = requireUserId()
            require(outfit.id.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("outfits").document(outfit.id)
            path = docRef.path
            docRef.update(
                mapOf(
                    "worn" to true,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // Increment wear counts for each still-existing owned item
            val wardrobeById = wardrobe.associateBy { it.id }
            outfit.itemIds.distinct().forEach { itemId ->
                val item = wardrobeById[itemId] ?: return@forEach
                val nextCount = (item.wearCount + 1L).coerceIn(0L, 100000L)
                runCatching {
                    db.collection("users").document(uid).collection("wardrobe").document(itemId)
                        .update(
                            mapOf(
                                "wearCount" to nextCount,
                                "updatedAt" to FieldValue.serverTimestamp()
                            )
                        ).await()
                }
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteOutfit(outfitId: String): Result<Unit> {
        var path = "users/${auth.currentUser?.uid ?: "unauthenticated"}/outfits/$outfitId"
        return try {
            val uid = requireUserId()
            require(outfitId.isNotBlank())
            val docRef = db.collection("users").document(uid).collection("outfits").document(outfitId)
            path = docRef.path
            docRef.delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
