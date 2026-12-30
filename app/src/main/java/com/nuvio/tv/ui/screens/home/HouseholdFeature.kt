package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text

/** Metadata on Nuvio's existing, focus-driven backdrop. No trailer or extra focus stop. */
@Composable
internal fun HouseholdFeature(preview: HeroPreview?, compact: Boolean, modifier: Modifier) {
    val item = preview ?: return
    val details = listOfNotNull(
        item.contentTypeText?.takeIf { it.isNotBlank() },
        item.yearText?.takeIf { it.isNotBlank() },
        item.runtimeText?.takeIf { it.isNotBlank() },
        item.genres.take(2).joinToString(" / ").takeIf { it.isNotBlank() }
    ).distinct()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(if (compact) 5.dp else 8.dp)) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.headlineLarge,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = if (compact) 23.sp else 32.sp,
            lineHeight = if (compact) 27.sp else 36.sp,
            maxLines = if (compact) 1 else 2,
            overflow = TextOverflow.Ellipsis
        )
        if (details.isNotEmpty()) Text(
            text = details.joinToString("   ·   "),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            color = Color.White.copy(alpha = 0.9f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        item.description?.trim()?.takeIf { it.isNotEmpty() }?.let { plot ->
            Text(
                text = plot,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.78f),
                maxLines = if (compact) 2 else 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
