package com.codetrio.spatialflow.ui.player.video

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codetrio.spatialflow.data.innertube.VideoCaptionTrack

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoQualitySheet(
    sheetState: SheetState,
    availableHeights: List<Int>,
    selectedHeight: Int?,
    captionTracks: List<VideoCaptionTrack>,
    selectedCaption: VideoCaptionTrack?,
    onSelectHeight: (Int?) -> Unit,
    onSelectCaption: (VideoCaptionTrack?) -> Unit,
    onDismissRequest: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 8.dp)
        ) {
            // Quality Header
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.HighQuality,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
                Text(
                    text = "Video Quality",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            val sortedHeights = remember(availableHeights) {
                availableHeights.sortedDescending()
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
            ) {
                // Auto Option
                item(key = "quality_auto", contentType = "quality_option") {
                    QualityRow(
                        label = "Auto (Highest Quality)",
                        subtitle = selectedHeight?.let { "Currently playing at ${it}p" } ?: "Selects highest resolution available",
                        isSelected = selectedHeight == null,
                        onClick = {
                            onSelectHeight(null)
                            onDismissRequest()
                        }
                    )
                }

                // Available resolution heights
                items(
                    items = sortedHeights,
                    key = { height -> "quality_$height" },
                    contentType = { "quality_option" }
                ) { height ->
                    val label = when (height) {
                        4320 -> "8K Ultra HD (4320p)"
                        2160 -> "4K Ultra HD (2160p)"
                        1440 -> "2K Quad HD (1440p)"
                        1080 -> "1080p Full HD"
                        720 -> "720p HD"
                        480 -> "480p SD"
                        360 -> "360p Data Saver"
                        else -> "${height}p"
                    }
                    QualityRow(
                        label = label,
                        subtitle = null,
                        isSelected = selectedHeight == height,
                        onClick = {
                            onSelectHeight(height)
                            onDismissRequest()
                        }
                    )
                }

                // Subtitle / Captions section if available
                if (captionTracks.isNotEmpty()) {
                    item(key = "captions_header", contentType = "section_header") {
                        Column {
                            Spacer(modifier = Modifier.height(16.dp))
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                            Spacer(modifier = Modifier.height(12.dp))

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ClosedCaption,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                                Text(
                                    text = "Subtitles / Closed Captions",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }

                    // Captions Off
                    item(key = "caption_off", contentType = "caption_option") {
                        QualityRow(
                            label = "Off",
                            subtitle = null,
                            isSelected = selectedCaption == null,
                            onClick = {
                                onSelectCaption(null)
                                onDismissRequest()
                            }
                        )
                    }

                    itemsIndexed(
                        items = captionTracks,
                        key = { idx, track -> "caption_${idx}_${track.languageCode}" },
                        contentType = { _, _ -> "caption_option" }
                    ) { _, track ->
                        QualityRow(
                            label = track.name,
                            subtitle = track.languageCode,
                            isSelected = selectedCaption?.languageCode == track.languageCode,
                            onClick = {
                                onSelectCaption(track)
                                onDismissRequest()
                            }
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QualityRow(
    label: String,
    subtitle: String?,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (isSelected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selected",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

