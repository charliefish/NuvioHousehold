package com.nuvio.tv.ui.screens.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.ColorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.request.ImageRequest
import com.nuvio.tv.R
import com.nuvio.tv.domain.model.CollectionFolder
import com.nuvio.tv.domain.model.PosterShape
import com.nuvio.tv.livetv.ondemand.HouseholdDemand
import com.nuvio.tv.livetv.ondemand.TidyIds
import com.nuvio.tv.livetv.ondemand.VodKind
import com.nuvio.tv.ui.util.contentTextDirection

private val browseCollections = setOf(
    TidyIds.GENRES, TidyIds.DIRECTORS,
    HouseholdDemand.collection(VodKind.MOVIE), HouseholdDemand.collection(VodKind.SERIES)
)
private val browseColors = longArrayOf(
    0xFF245779, 0xFF87334D, 0xFF415493, 0xFF1E706F, 0xFF8A5031, 0xFF663D88, 0xFF295578
)

/** Reuse the genre palette. Each provider folder and director keeps its colour across reloads. */
internal fun householdFolderTint(collectionId: String, folder: CollectionFolder): Long? {
    if (collectionId !in browseCollections) return null
    if (collectionId == TidyIds.GENRES && folder.textCardTint != null) return folder.textCardTint
    return browseColors[(folder.id.hashCode() and Int.MAX_VALUE) % browseColors.size]
}

/** Drawn inside the existing Nuvio card, so focus, navigation and artwork-backed glow are unchanged. */
@Composable
internal fun HouseholdFolderTile(
    title: String,
    folder: ModernPayload.CollectionFolder,
    model: ImageRequest?,
    onSuccess: (AsyncImagePainter.State.Success) -> Unit
) {
    val tint = Color(checkNotNull(folder.browseTint))
    val portrait = folder.posterShape == PosterShape.POSTER
    val compact = portrait || title.length > 22
    val scrim = remember {
        Brush.verticalGradient(
            0f to Color.Transparent, 0.30f to Color(0x10040A14),
            0.67f to Color(0x98040A14), 1f to Color(0xEF020611)
        )
    }
    Box(Modifier.fillMaxSize().folderArtwork(tint, folder)) {
        if (model != null && !folder.textCardLocked) {
            // Transparent in all non-success states, keeping the local illustration underneath.
            val clear = remember { ColorPainter(Color.Transparent) }
            AsyncImage(
                model = model,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                placeholder = clear, fallback = clear, error = clear,
                onSuccess = onSuccess
            )
        }
        Box(Modifier.fillMaxSize().background(scrim))
        if (folder.textCardLocked) {
            Icon(
                Icons.Default.Lock,
                contentDescription = stringResource(R.string.curio_stats_locked),
                tint = Color.White,
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(20.dp)
            )
        }
        Text(
            text = title,
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth()
                .padding(horizontal = if (portrait) 8.dp else 12.dp, vertical = 9.dp),
            style = MaterialTheme.typography.titleMedium.copy(
                textDirection = title.contentTextDirection(),
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 14.sp else 16.sp,
                lineHeight = if (compact) 17.sp else 19.sp
            ),
            color = Color.White,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// Draw a small static illustration locally. No bitmap allocation, timers or extra requests.
private fun Modifier.folderArtwork(tint: Color, folder: ModernPayload.CollectionFolder) = drawWithCache {
    val w = size.width
    val h = size.height
    val unit = size.minDimension
    val light = lerp(tint, Color.White, 0.62f)
    val dark = lerp(tint, Color(0xFF080B1B), 0.75f)
    val sun = Offset(w * 0.72f, h * 0.36f)
    val glow = Brush.radialGradient(listOf(lerp(tint, light, 0.58f), tint, dark), sun, w * 0.85f)
    val ridge = Path().apply {
        moveTo(0f, h * 0.54f)
        lineTo(w * 0.24f, h * 0.28f)
        lineTo(w * 0.54f, h * 0.63f)
        lineTo(w * 0.85f, h * 0.37f)
        lineTo(w, h * 0.49f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    val outline = Stroke(unit * 0.014f)
    onDrawBehind {
        drawRect(glow)
        when {
            folder.textCardLocked -> Unit
            folder.collectionId == TidyIds.DIRECTORS -> {
                // Film reel with five cutouts.
                val center = Offset(w * 0.58f, h * 0.37f)
                drawCircle(light.copy(alpha = 0.48f), unit * 0.38f, center)
                drawCircle(dark, unit * 0.04f, center)
                repeat(5) { i ->
                    rotate(i * 72f, center) {
                        drawCircle(tint, unit * 0.098f, center - Offset(0f, unit * 0.215f))
                    }
                }
            }
            folder.collectionId != TidyIds.GENRES -> {
                // Overlapping covers for a provider collection.
                repeat(3) { i ->
                    rotate(-17f + i * 13f, sun) {
                        val origin = sun + Offset((i - 2) * unit * 0.19f, -unit * 0.23f)
                        val sheet = Size(unit * 0.42f, unit * 0.66f)
                        val corner = CornerRadius(unit * 0.04f)
                        drawRoundRect(tint, origin, sheet, corner)
                        drawRoundRect(light.copy(alpha = 0.64f), origin, sheet, corner, style = outline)
                    }
                }
            }
            folder.folderId in orbitGenres -> {
                drawCircle(light.copy(alpha = 0.8f), unit * 0.17f, sun)
                rotate(-24f, sun) {
                    repeat(3) { i ->
                        val r = unit * (0.35f + i * 0.15f)
                        drawOval(light.copy(alpha = 0.54f), sun - Offset(r, r * 0.32f),
                            Size(2f * r, r * 0.64f), style = outline)
                    }
                }
            }
            else -> {
                drawCircle(light.copy(alpha = 0.85f), unit * 0.19f, sun)
                drawPath(ridge, dark.copy(alpha = 0.66f))
                drawLine(light.copy(alpha = 0.28f), Offset(0f, h * 0.59f),
                    Offset(w, h * 0.59f), unit * 0.009f)
            }
        }
    }
}

private val orbitGenres = setOf("animation", "comedy", "family", "fantasy", "music", "mystery", "scifi")
