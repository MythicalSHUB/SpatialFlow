package com.codetrio.spatialflow.ui.settings.telegram

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.telegram.TelegramClient
import com.codetrio.spatialflow.telegram.TgStrippedJpeg
import com.codetrio.spatialflow.ui.explore.ImageSemanticSize
import com.codetrio.spatialflow.ui.explore.SpatialImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * High-performance Telegram avatar component.
 * Uses SpatialImage to render full-resolution chat photos with smooth hardware decoding,
 * falling back to decoded minithumbnails, monograms, or brand icons.
 */
@Composable
fun TelegramChatAvatar(
    photoMinithumbnail: ByteArray?,
    photoChatId: Long,
    modifier: Modifier = Modifier,
    fallbackTitle: String? = null,
    size: Dp = 48.dp,
) {
    var fullPhotoPath by remember(photoChatId) { mutableStateOf<String?>(null) }

    LaunchedEffect(photoChatId) {
        if (photoChatId != 0L) {
            val validPath = withContext(Dispatchers.IO) {
                val path = runCatching { TelegramClient.downloadChatPhotoFile(photoChatId) }.getOrNull()
                if (path != null && File(path).exists()) path else null
            }
            if (validPath != null) {
                fullPhotoPath = validPath
            }
        }
    }

    val fullPhotoFile = remember(fullPhotoPath) { fullPhotoPath?.let { File(it) } }
    val minithumbModel = remember(photoMinithumbnail) {
        if (photoMinithumbnail == null || photoMinithumbnail.isEmpty()) null
        else if (TgStrippedJpeg.isStripped(photoMinithumbnail)) {
            TgStrippedJpeg.reconstruct(photoMinithumbnail) ?: photoMinithumbnail
        } else {
            photoMinithumbnail
        }
    }
    val model = fullPhotoFile ?: minithumbModel

    if (model != null) {
        SpatialImage(
            model = model,
            contentDescription = fallbackTitle ?: "Telegram Avatar",
            size = ImageSemanticSize.AvatarSmall,
            shape = CircleShape,
            contentScale = ContentScale.Crop,
            modifier = modifier
                .size(size)
                .clip(CircleShape),
        )
    } else {
        Box(
            modifier = modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            if (!fallbackTitle.isNullOrBlank()) {
                val letter = fallbackTitle.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "T"
                Text(
                    text = letter,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = (size.value * 0.45f).sp,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_telegram),
                    contentDescription = "Telegram Avatar",
                    tint = Color(0xFF2AABEE),
                    modifier = Modifier
                        .padding((size * 0.22f))
                        .fillMaxSize(),
                )
            }
        }
    }
}
