package com.codetrio.spatialflow.ui.player

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect

/**
 * Utilities for compressing bitmaps before palette extraction or background rendering.
 *
 * Center-crops and scales directly into a small ARGB_8888 bitmap in a single Canvas pass,
 * avoiding multi-megabyte intermediate bitmap allocations.
 */
object BitmapResolver {

    fun bitmapCompress(
        bitmap: Bitmap,
        lowQuality: Boolean = false,
        kenBurnsMode: Boolean = false
    ): Bitmap {
        val px = when {
            lowQuality   -> 4
            kenBurnsMode -> 96
            else         -> 64
        }

        val originalWidth  = bitmap.width.coerceAtLeast(1)
        val originalHeight = bitmap.height.coerceAtLeast(1)
        val size = minOf(originalWidth, originalHeight)
        val xOffset = (originalWidth - size) / 2
        val yOffset = (originalHeight - size) / 2
        val dstSize = minOf(size, px).coerceAtLeast(1)

        val out = Bitmap.createBitmap(dstSize, dstSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val srcRect = Rect(xOffset, yOffset, xOffset + size, yOffset + size)
        val dstRect = Rect(0, 0, dstSize, dstSize)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        canvas.drawBitmap(bitmap, srcRect, dstRect, paint)
        return out
    }
}
