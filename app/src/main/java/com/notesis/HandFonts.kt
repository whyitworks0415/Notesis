package com.notesis

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import kotlin.math.ceil

/**
 * The handwriting fonts the app carries (assets/fonts, SIL Open Font
 * License): for text boxes, under these names in [TEXT_FONTS], and for the
 * agents' handwriting ([HandFonts.write]), where each character becomes ink.
 */
internal enum class HandFont(val key: String, val label: String, val asset: String) {
    /** Nanum Pen Script: a quick, slim pen hand. */
    PEN("pen", "Pen script", "fonts/NanumPenScript-Regular.ttf"),
    /** Gaegu: round and even, the easiest to read. */
    ROUND("round", "Rounded hand", "fonts/Gaegu-Regular.ttf"),
    /** Single Day: a felt-tip marker. */
    MARKER("marker", "Marker hand", "fonts/SingleDay-Regular.ttf"),
    ;

    /** The family name a text box keeps for this font. */
    val family: String get() = "hand:$key"

    companion object {
        fun of(word: String): HandFont? {
            val w = word.trim().lowercase().removePrefix("hand:")
            return entries.firstOrNull { it.key == w || it.label.lowercase() == w || it.name.lowercase() == w }
        }
    }
}

internal object HandFonts {
    @Volatile private var app: Context? = null
    private val faces = HashMap<HandFont, Typeface>()
    private val templates = HashMap<String, Pair<GlyphTemplate, Float>>()

    /** Remembers where the fonts are; the faces themselves are read when first asked for. */
    fun init(context: Context) { if (app == null) app = context.applicationContext }

    fun typeface(font: HandFont): Typeface? = synchronized(faces) {
        faces[font] ?: app?.let { context ->
            runCatching { Typeface.createFromAsset(context.assets, font.asset) }.getOrNull()?.also { faces[font] = it }
        }
    }

    /** A text box's family name made into a face: a carried handwriting font, or a system family. */
    fun familyFace(family: String, style: Int): Typeface {
        if (family.startsWith("hand:")) {
            HandFont.of(family)?.let { typeface(it) }?.let { return Typeface.create(it, style) }
            return Typeface.create(Typeface.DEFAULT, style)
        }
        return if (family.isNotBlank()) Typeface.create(family, style) else Typeface.create(Typeface.DEFAULT, style)
    }

    /**
     * [text] in [font] as ink strokes at [size] page units, wrapped at
     * [wrapWidth] (0 for none), from the top-left corner. Templates are made
     * once per character and font and kept.
     */
    fun write(text: String, font: HandFont, size: Float, wrapWidth: Float, lineSpacing: Float): HandwrittenText {
        val face = typeface(font) ?: Typeface.DEFAULT
        val thicknesses = ArrayList<Float>()
        val result = layOutHandwriting(text, size, wrapWidth, lineSpacing, penEm = 0f) { c ->
            template(font, face, c).also { if (it.first.strokes.isNotEmpty()) thicknesses += it.second }.first
        }
        // The pen as thick as the font's strokes are, so the ink reads as the font does.
        val pen = thicknesses.sorted().let { if (it.isEmpty()) 0.06f else it[it.size / 2] }
        return HandwrittenText(result.strokes, result.width, result.height, (pen * size).coerceIn(0.6f, 12f))
    }

    private fun template(font: HandFont, face: Typeface, c: String): Pair<GlyphTemplate, Float> = synchronized(templates) {
        templates.getOrPut("${font.key}|$c") { render(face, c) }
    }

    private const val EM = 128f

    private fun render(face: Typeface, c: String): Pair<GlyphTemplate, Float> {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = EM; color = Color.BLACK }
        val advance = paint.measureText(c)
        if (c.isBlank()) return GlyphTemplate(emptyList(), advance / EM) to 0f
        val bounds = Rect()
        paint.getTextBounds(c, 0, c.length, bounds)
        val pad = 6
        val left = minOf(0, bounds.left) - pad
        val w = ceil(maxOf(advance, bounds.right.toFloat())).toInt() - left + pad
        val top = minOf(bounds.top, (-EM).toInt()) - pad
        val h = maxOf(bounds.bottom, (EM * 0.35f).toInt()) - top + pad
        val bitmap = Bitmap.createBitmap(w.coerceIn(8, 1024), h.coerceIn(8, 1024), Bitmap.Config.ARGB_8888)
        Canvas(bitmap).drawText(c, -left.toFloat(), -top.toFloat(), paint)
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        bitmap.recycle()
        val grid = BooleanArray(pixels.size) { (pixels[it] ushr 24) > 110 }
        val (template, thickness) = glyphTemplate(grid, w.coerceIn(8, 1024), h.coerceIn(8, 1024), baseline = -top.toFloat(), em = EM, advancePx = advance)
        // Back from the bitmap's corner to the pen's position.
        val shifted = template.strokes.map { line -> line.map { p -> floatArrayOf(p[0] + left / EM, p[1]) } }
        return GlyphTemplate(shifted, template.advance) to thickness
    }
}
