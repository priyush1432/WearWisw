package com.example.ui.components

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Checkroom
import androidx.compose.material.icons.outlined.DryCleaning
import androidx.compose.material.icons.outlined.HorizontalRule
import androidx.compose.material.icons.outlined.IceSkating
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Style
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Watch
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.WardrobeCategory
import java.io.File

fun WardrobeCategory.icon(): ImageVector = when (this) {
    WardrobeCategory.SHIRTS -> Icons.Outlined.Checkroom
    WardrobeCategory.T_SHIRTS -> Icons.Outlined.DryCleaning
    WardrobeCategory.JEANS -> Icons.Outlined.Style
    WardrobeCategory.TROUSERS -> Icons.Outlined.Style
    WardrobeCategory.SHOES -> Icons.Outlined.IceSkating
    WardrobeCategory.WATCHES -> Icons.Outlined.Watch
    WardrobeCategory.SUNGLASSES -> Icons.Outlined.Visibility
    WardrobeCategory.BELTS -> Icons.Outlined.HorizontalRule
    WardrobeCategory.JACKETS -> Icons.Outlined.ShoppingBag
}

@Composable
fun ClothingPhoto(
    localPhotoPath: String,
    thumbnailBase64: String,
    category: WardrobeCategory,
    contentDescription: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    val localFile = remember(localPhotoPath) {
        if (localPhotoPath.isNotBlank()) File(localPhotoPath).takeIf { it.exists() } else null
    }
    val decodedThumb = remember(thumbnailBase64, localFile) {
        if (localFile == null && thumbnailBase64.isNotBlank()) {
            runCatching {
                val bytes = Base64.decode(thumbnailBase64, Base64.NO_WRAP)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        } else {
            null
        }
    }

    Box(
        modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerHigh),
        contentAlignment = Alignment.Center
    ) {
        when {
            localFile != null -> {
                AsyncImage(
                    model = localFile,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize()
                )
            }
            decodedThumb != null -> {
                Image(
                    bitmap = decodedThumb,
                    contentDescription = contentDescription,
                    contentScale = contentScale,
                    modifier = Modifier.fillMaxSize()
                )
            }
            else -> {
                Icon(
                    imageVector = category.icon(),
                    contentDescription = contentDescription,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}
