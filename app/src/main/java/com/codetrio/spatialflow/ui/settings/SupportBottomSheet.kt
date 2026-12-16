@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.codetrio.spatialflow.ui.settings

import com.codetrio.spatialflow.ui.components.ExpressiveButtonTokens
import androidx.compose.material3.IconButtonDefaults
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.net.toUri
import com.codetrio.spatialflow.R
import com.codetrio.spatialflow.ui.SnackbarController
import com.codetrio.spatialflow.ui.theme.SpatialShapes
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val GITHUB_REPO_URL = "https://github.com/MythicalSHUB/SpatialFlow"
private const val KOFI_URL = "https://ko-fi.com/mythicalshub"
private const val UPI_VPA = "shubhamjkarande@okicici"
private const val UPI_PAYEE_NAME = "SpatialFlow Developer"

/**
 * Half-screen Material 3 Expressive Support Bottom Sheet.
 * Uses SpatialFlow's segmented Expressive list ([SettingsGroupCard]) for both the sheet
 * and the UPI QR dialog.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SupportBottomSheet(
    isSupporter: Boolean,
    onDismissRequest: () -> Unit,
    onOpenSupportSite: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showQrDialog by remember { mutableStateOf(false) }

    val copyToClipboard = remember(context) {
        { label: String, value: String, toast: String ->
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(label, value))
            SnackbarController.showMessage(toast)
        }
    }

    val launchUpi = remember(context) {
        {
            val uri = android.net.Uri.Builder()
                .scheme("upi")
                .authority("pay")
                .appendQueryParameter("pa", UPI_VPA)
                .appendQueryParameter("pn", UPI_PAYEE_NAME)
                .appendQueryParameter("cu", "INR")
                .build()
            val upiIntent = Intent(Intent.ACTION_VIEW, uri)
            try {
                context.startActivity(Intent.createChooser(upiIntent, "Contribute via UPI"))
            } catch (_: Exception) {
                try {
                    context.startActivity(upiIntent)
                } catch (_: Exception) {
                    copyToClipboard("UPI ID", UPI_VPA, "No UPI app found. UPI ID copied!")
                }
            }
        }
    }

    if (showQrDialog) {
        val upiUriString = remember {
            android.net.Uri.Builder()
                .scheme("upi")
                .authority("pay")
                .appendQueryParameter("pa", UPI_VPA)
                .appendQueryParameter("pn", UPI_PAYEE_NAME)
                .appendQueryParameter("cu", "INR")
                .build()
                .toString()
        }
        UpiQrDialog(
            upiId = UPI_VPA,
            paymentUri = upiUriString,
            onOpenUpiApp = launchUpi,
            onDismiss = { showQrDialog = false }
        )
    }

    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Compact Header Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = SpatialShapes.Medium,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            imageVector = Icons.Rounded.Favorite,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Support SpatialFlow",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isSupporter) {
                            Surface(
                                shape = SpatialShapes.Pill,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        modifier = Modifier.size(12.dp)
                                    )
                                    Text(
                                        text = "ACTIVE",
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 0.5.sp
                                        )
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = "Keep SpatialFlow free & open source",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Material 3 Expressive Segmented List
            SettingsGroupCard(
                defaultContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                items = listOf(
                    {
                        ListItem(
                            modifier = Modifier.clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, GITHUB_REPO_URL.toUri()))
                                }.onFailure {
                                    SnackbarController.showMessage("Could not open browser")
                                }
                            },
                            leadingContent = {
                                Surface(
                                    shape = SpatialShapes.Medium,
                                    color = Color(0xFFFFB300).copy(alpha = 0.18f),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Star,
                                            contentDescription = null,
                                            tint = Color(0xFFFFB300),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            },
                            headlineContent = {
                                Text("Star on GitHub", fontWeight = FontWeight.SemiBold)
                            },
                            supportingContent = {
                                Text("Free & helps more people discover SpatialFlow", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open GitHub",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    },
                    {
                        ListItem(
                            modifier = Modifier.clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onOpenSupportSite()
                                onDismissRequest()
                            },
                            leadingContent = {
                                Surface(
                                    shape = SpatialShapes.Medium,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.Verified,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            },
                            headlineContent = {
                                Text(
                                    text = if (isSupporter) "Watch Sponsor Ad" else "Watch Ad & Unlock Badge",
                                    fontWeight = FontWeight.SemiBold
                                )
                            },
                            supportingContent = {
                                Text(
                                    text = if (isSupporter) "10s offer to support development" else "10s offer • unlocks Supporter badge",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Watch Sponsor Ad",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    },
                    {
                        ListItem(
                            modifier = Modifier.clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, KOFI_URL.toUri()))
                                }.onFailure {
                                    SnackbarController.showMessage("Could not open browser")
                                }
                            },
                            leadingContent = {
                                Surface(
                                    shape = SpatialShapes.Medium,
                                    color = Color(0xFFFF5E5B).copy(alpha = 0.18f),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_kofi),
                                            contentDescription = null,
                                            tint = Color(0xFFFF5E5B),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            },
                            headlineContent = {
                                Text("Donate on Ko-fi", fontWeight = FontWeight.SemiBold)
                            },
                            supportingContent = {
                                Text("Buy me a coffee to support development", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                    contentDescription = "Open Ko-fi",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    },
                    {
                        ListItem(
                            modifier = Modifier.clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                launchUpi()
                            },
                            leadingContent = {
                                Surface(
                                    shape = SpatialShapes.Medium,
                                    color = Color(0xFF00A859).copy(alpha = 0.18f),
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_upi),
                                            contentDescription = null,
                                            tint = Color(0xFF00A859),
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            },
                            headlineContent = {
                                Text("Pay via UPI", fontWeight = FontWeight.SemiBold)
                            },
                            supportingContent = {
                                Text(UPI_VPA, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            },
                            trailingContent = {
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    FilledTonalIconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            showQrDialog = true
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                        shapes = ExpressiveButtonTokens.iconShapes()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.QrCode2,
                                            contentDescription = "Show UPI QR"
                                        )
                                    }
                                    FilledTonalIconButton(
                                        onClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            copyToClipboard("UPI ID", UPI_VPA, "UPI ID copied!")
                                        },
                                        modifier = Modifier.minimumInteractiveComponentSize(),
                                        shapes = ExpressiveButtonTokens.iconShapes()
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy UPI ID"
                                        )
                                    }
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                        )
                    }
                )
            )
        }
    }
}

/**
 * Offline QR Code dialog using Material 3 Expressive Segmented List ([SettingsGroupCard])
 * and [ContainedLoadingIndicator].
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun UpiQrDialog(
    upiId: String,
    paymentUri: String,
    onOpenUpiApp: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var qrBitmap by remember(paymentUri) { mutableStateOf<Bitmap?>(null) }
    var isGeneratingQr by remember(paymentUri) { mutableStateOf(true) }

    LaunchedEffect(paymentUri) {
        isGeneratingQr = true
        qrBitmap = withContext(Dispatchers.Default) {
            generateQrBitmap(paymentUri, sizePx = 640)
        }
        isGeneratingQr = false
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = SpatialShapes.Large,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "Scan to Pay via UPI",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Scan using GPay, PhonePe, Paytm, or BHIM",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                // High-contrast QR card (white surface required for camera QR contrast)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White,
                    shadowElevation = 2.dp,
                    modifier = Modifier.size(204.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize().padding(12.dp)
                    ) {
                        val renderedQr = qrBitmap
                        if (renderedQr != null) {
                            Image(
                                bitmap = renderedQr.asImageBitmap(),
                                contentDescription = "UPI Payment QR Code",
                                modifier = Modifier.fillMaxSize()
                            )
                        } else if (isGeneratingQr) {
                            ContainedLoadingIndicator(modifier = Modifier.size(56.dp))
                        } else {
                            Text(
                                text = "Unable to generate QR",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Material 3 Expressive Segmented List inside Dialog
                SettingsGroupCard(
                    defaultContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    items = listOf(
                        {
                            ListItem(
                                modifier = Modifier.clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("UPI ID", upiId))
                                    SnackbarController.showMessage("UPI ID copied!")
                                },
                                leadingContent = {
                                    Icon(
                                        imageVector = Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                },
                                headlineContent = {
                                    Text(upiId, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                supportingContent = {
                                    Text("Tap to copy UPI ID")
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        },
                        {
                            ListItem(
                                modifier = Modifier.clickable {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onOpenUpiApp()
                                },
                                leadingContent = {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_upi),
                                        contentDescription = null,
                                        tint = Color(0xFF00A859),
                                        modifier = Modifier.size(22.dp)
                                    )
                                },
                                headlineContent = {
                                    Text("Open UPI App", fontWeight = FontWeight.SemiBold)
                                },
                                trailingContent = {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                            )
                        }
                    )
                )

                TextButton(
                    onClick = onDismiss,
                    shape = SpatialShapes.Medium,
                    modifier = Modifier.fillMaxWidth().minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = "Close",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Encodes text into an uncompressed [Bitmap] QR Code using ZXing.
 */
private fun generateQrBitmap(content: String, sizePx: Int): Bitmap? {
    return try {
        val hints = mapOf(
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val bitMatrix = QRCodeWriter().encode(
            content,
            BarcodeFormat.QR_CODE,
            sizePx,
            sizePx,
            hints
        )
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(sizePx * sizePx)
        for (y in 0 until sizePx) {
            val offset = y * sizePx
            for (x in 0 until sizePx) {
                pixels[offset + x] = if (bitMatrix.get(x, y)) AndroidColor.BLACK else AndroidColor.WHITE
            }
        }
        bitmap.setPixels(pixels, 0, sizePx, 0, 0, sizePx, sizePx)
        bitmap
    } catch (_: Exception) {
        null
    }
}
