package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BusinessCenter
import androidx.compose.material.icons.outlined.Celebration
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Nightlife
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.Occasion
import com.example.data.OutfitRecommendation
import com.example.data.WardrobeItem
import com.example.ui.components.OutfitCard

private fun Occasion.icon(): ImageVector = when (this) {
    Occasion.OFFICE -> Icons.Outlined.BusinessCenter
    Occasion.COLLEGE -> Icons.Outlined.School
    Occasion.PARTY -> Icons.Outlined.Nightlife
    Occasion.WEDDING -> Icons.Outlined.Celebration
    Occasion.DATE -> Icons.Outlined.FavoriteBorder
    Occasion.TRAVEL -> Icons.Outlined.Flight
    Occasion.CASUAL, Occasion.DAILY -> Icons.Outlined.Weekend
}

@Composable
fun OccasionsScreen(
    wardrobe: List<WardrobeItem>,
    selectedOccasion: Occasion,
    occasionOutfit: OutfitRecommendation?,
    isStyling: Boolean,
    activeStylingLabel: String,
    onSelectOccasion: (Occasion) -> Unit,
    onGenerateForOccasion: (Occasion) -> Unit,
    onToggleFavorite: (OutfitRecommendation) -> Unit,
    onMarkWorn: (OutfitRecommendation) -> Unit
) {
    val rows = Occasion.stylableOccasions.chunked(2)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column {
                Text(
                    text = "OCCASION STYLING",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Dress for the moment",
                    style = MaterialTheme.typography.displayMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Choose where you are headed and AI builds a cohesive look strictly from clothes you own.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(rows.size) { rowIndex ->
            val pair = rows[rowIndex]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                pair.forEach { occasion ->
                    val isSelected = selectedOccasion == occasion
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surfaceContainer
                        },
                        contentColor = if (isSelected) {
                            MaterialTheme.colorScheme.onPrimary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onSelectOccasion(occasion) }
                            .testTag("occasion_card_${occasion.name.lowercase()}")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Icon(
                                imageVector = occasion.icon(),
                                contentDescription = occasion.displayName,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = occasion.displayName,
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = occasion.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        item {
            Button(
                onClick = { onGenerateForOccasion(selectedOccasion) },
                enabled = !isStyling && wardrobe.size >= 2,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("generate_occasion_outfit_button")
            ) {
                if (isStyling) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(activeStylingLabel.ifBlank { "Styling…" })
                } else {
                    Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (wardrobe.size >= 2) {
                            "Style for ${selectedOccasion.displayName}"
                        } else {
                            "Add 2+ Wardrobe Items First"
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }

        item {
            AnimatedContent(
                targetState = occasionOutfit,
                label = "occasion_outfit_card"
            ) { outfit ->
                if (outfit != null) {
                    OutfitCard(
                        outfit = outfit,
                        wardrobe = wardrobe,
                        onToggleFavorite = { onToggleFavorite(outfit) },
                        onMarkWorn = { onMarkWorn(outfit) }
                    )
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}
