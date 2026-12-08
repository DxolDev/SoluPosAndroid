package com.solupos.escaner.ui.pricecheck

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.solupos.escaner.pricecheck.ImageSizing
import com.solupos.escaner.pricecheck.PixelSize
import com.solupos.escaner.pricecheck.PriceInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val MAX_HEIGHT = 180.dp
private val SHEET_PADDING = 48.dp
private val Corners = RoundedCornerShape(12.dp)

private sealed interface ImageLoad {
    data object Loading : ImageLoad
    data class Shown(val bitmap: ImageBitmap) : ImageLoad
    data object Failed : ImageLoad
}

/**
 * Imagen del producto sobre el nombre. Solo ocupa espacio si el producto tiene
 * imagen: mientras carga, un recuadro discreto; si falla, desaparece. La carga
 * se cancela al cerrar la hoja (produceState sale de la composición).
 */
@Composable
fun ProductImage(info: PriceInfo, load: suspend (PriceInfo) -> ByteArray?) {
    if (info.imageId == null) return
    val density = LocalDensity.current
    val box = with(density) {
        PixelSize((LocalConfiguration.current.screenWidthDp.dp - SHEET_PADDING).roundToPx(), MAX_HEIGHT.roundToPx())
    }
    val state by produceState<ImageLoad>(ImageLoad.Loading, info.itemId, info.imageId) {
        val bytes = load(info)
        val bitmap = bytes?.let { withContext(Dispatchers.Default) { decodeScaled(it, box) } }
        value = bitmap?.let { ImageLoad.Shown(it.asImageBitmap()) } ?: ImageLoad.Failed
    }

    when (val s = state) {
        ImageLoad.Loading -> Box(
            Modifier.fillMaxWidth().height(MAX_HEIGHT).clip(Corners)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        )
        // El bitmap ya mide lo que se muestra: el recorte redondeado cae en sus bordes.
        is ImageLoad.Shown -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(s.bitmap, contentDescription = info.displayName, contentScale = ContentScale.Fit, modifier = Modifier.clip(Corners))
        }
        ImageLoad.Failed -> Unit
    }
}

/**
 * Lee primero solo las medidas, decodifica con inSampleSize y escala al tamaño
 * final; así nunca se guarda la foto completa. null si los bytes no son imagen.
 */
private fun decodeScaled(bytes: ByteArray, box: PixelSize): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val original = PixelSize(bounds.outWidth, bounds.outHeight)
    if (original.width <= 0 || original.height <= 0) return null

    val options = BitmapFactory.Options().apply { inSampleSize = ImageSizing.sampleSize(original, box) }
    val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
    val target = ImageSizing.fit(PixelSize(decoded.width, decoded.height), box)
    if (target.width == decoded.width && target.height == decoded.height) return decoded
    return Bitmap.createScaledBitmap(decoded, target.width, target.height, true).also {
        if (it !== decoded) decoded.recycle()
    }
}
