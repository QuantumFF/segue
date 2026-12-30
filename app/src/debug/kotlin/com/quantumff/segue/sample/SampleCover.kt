package com.quantumff.segue.sample

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import java.io.ByteArrayOutputStream
import kotlin.math.absoluteValue

/** A cover in two colors of its own with the number of the album on it, so covers can be told apart. */
internal fun drawSampleCover(id: String, size: Int): ByteArray {
    val hue = (id.hashCode() * 47).absoluteValue % 360f
    val side = size.toFloat()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val from = Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.85f))
    val to = Color.HSVToColor(floatArrayOf((hue + 50) % 360, 0.75f, 0.45f))
    paint.shader = LinearGradient(0f, 0f, side, side, from, to, Shader.TileMode.CLAMP)
    canvas.drawRect(0f, 0f, side, side, paint)
    paint.shader = null
    paint.color = Color.WHITE
    paint.textAlign = Paint.Align.CENTER
    paint.typeface = Typeface.DEFAULT_BOLD
    paint.textSize = side * 0.3f
    canvas.drawText(id.substringAfter('-').take(3).uppercase(), side / 2, side * 0.6f, paint)
    return ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
}
