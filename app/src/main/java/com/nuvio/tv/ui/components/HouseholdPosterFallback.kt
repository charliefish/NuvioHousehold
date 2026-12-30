package com.nuvio.tv.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.nuvio.tv.ui.util.contentTextDirection

private val twilight = listOf(
    Color(0xFF387E90), Color(0xFF9A4C59), Color(0xFF4F559E), Color(0xFF2F7764),
    Color(0xFFB26739), Color(0xFF77467F), Color(0xFF335D94)
)

/** Only composed when an On Demand poster is unavailable. The parent still owns focus and actions. */
@Composable
internal fun HouseholdPosterFallback(title: String) {
    val seed = remember(title) { title.hashCode() and Int.MAX_VALUE }
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val w = size.width
            val h = size.height
            val u = size.minDimension
            val tint = twilight[seed % twilight.size]
            val night = lerp(tint, Color(0xFF030611), 0.88f)
            val haze = lerp(tint, Color(0xFFFFE4C0), 0.48f)
            val sun = Offset(w * (0.32f + (seed % 11) * 0.036f), h * 0.31f)
            val sky = Brush.verticalGradient(0f to night, 0.27f to tint, 0.52f to haze, 1f to night)
            val horizon = Brush.verticalGradient(0.35f to lerp(tint, night, 0.35f), 0.68f to night)
            val ridge = Path().apply {
                moveTo(0f, h * 0.46f)
                cubicTo(w * 0.3f, h * 0.2f, w * 0.63f, h * 0.66f, w, h * 0.33f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            onDrawBehind {
                drawRect(sky)
                drawCircle(Color(0xFFFFECCC), u * 0.126f, sun)
                repeat(3) { ring ->
                    drawCircle(Color.White.copy(alpha = 0.22f), u * (0.19f + 0.065f * ring),
                        sun, style = Stroke(u * 0.004f))
                }
                drawPath(ridge, horizon)
            }
        },
        contentAlignment = Alignment.BottomStart
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(textDirection = title.contentTextDirection()),
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            fontSize = if (title.length > 23) 13.sp else 15.sp,
            lineHeight = 17.sp,
            maxLines = 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(10.dp)
        )
    }
}
