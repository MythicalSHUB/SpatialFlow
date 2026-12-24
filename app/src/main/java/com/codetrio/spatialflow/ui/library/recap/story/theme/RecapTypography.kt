package com.codetrio.spatialflow.ui.library.recap.story.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.codetrio.spatialflow.R

/**
 * Open-licensed (SIL OFL 1.1) typography stack dedicated to Music Recap.
 * Static TTF instances guarantee identical rendering from API 25 through API 37.
 *
 * - [RecapDisplayWideFont]: Unbounded Black — warped "20/RECAP/RECAP/26" ring, "26" wallpaper, marquees.
 * - [RecapHeadlineFont]: Outfit Black — bold geometric headlines matching the reference video.
 * - [RecapCaptionFont]: Outfit Bold/SemiBold — crisp captions and supporting copy.
 * - [RecapInterFont]: Inter Bold/SemiBold/Medium — tight `-5%` tracking editorial typography.
 * - [RecapBartleFont]: BBH Bartle — heavy display brand wordmark.
 */
val RecapDisplayWideFont: FontFamily = FontFamily(
    Font(R.font.recap_unbounded_black, weight = FontWeight.Black)
)

val RecapHeadlineFont: FontFamily = FontFamily(
    Font(R.font.recap_outfit_black, weight = FontWeight.Black)
)

val RecapCaptionFont: FontFamily = FontFamily(
    Font(R.font.recap_outfit_bold, weight = FontWeight.Bold),
    Font(R.font.recap_outfit_semibold, weight = FontWeight.SemiBold)
)

val RecapInterFont: FontFamily = FontFamily(
    Font(R.font.recap_inter_bold, weight = FontWeight.Bold),
    Font(R.font.recap_inter_semibold, weight = FontWeight.SemiBold),
    Font(R.font.recap_inter_medium, weight = FontWeight.Medium)
)

val RecapBartleFont: FontFamily = FontFamily(
    Font(R.font.recap_bbh_bartle, weight = FontWeight.Normal)
)

/**
 * Editorial text style: Inter Bold at -5% tracking with centered line height.
 */
fun recapEditorialStyle(
    fontSize: TextUnit,
    color: Color = Color.White,
    alpha: Float = 1f,
    lineHeightEm: Float = 1.0f,
    textAlign: TextAlign = TextAlign.Start
): TextStyle = TextStyle(
    fontFamily = RecapInterFont,
    fontWeight = FontWeight.Bold,
    fontSize = fontSize,
    letterSpacing = (-0.05).em,
    lineHeight = lineHeightEm.em,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    textAlign = textAlign,
    color = color.copy(alpha = color.alpha * alpha)
)

/** Convenience overload accepting raw sp float. */
fun recapEditorialStyle(
    sizeSp: Float,
    color: Color = Color.White,
    alpha: Float = 1f,
    lineHeightEm: Float = 1.0f,
    textAlign: TextAlign = TextAlign.Start
): TextStyle = recapEditorialStyle(sizeSp.sp, color, alpha, lineHeightEm, textAlign)
