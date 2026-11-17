package com.metavitae.linklab

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.os.SystemClock
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import kotlin.math.roundToInt

/**
 * Look copied from Field Rig (Nov 17, Field Rig itself untouched): glass panels with cut corners,
 * glowing numbers, amber for "you can do this now", red only for danger). Same tokens as the HUD prototype.
 */
object Hud {
    const val VOID = 0xFF04070B.toInt()
    const val GLASS = 0x7A08161E
    const val LINE = 0xFF5CE1E6.toInt()
    const val LINE_DIM = 0x6B5CE1E6
    const val INK = 0xFFE4FBFC.toInt()
    const val DIM = 0xFF86C9CE.toInt()
    const val ACT = 0xFFFFB020.toInt()
    const val ACT_DARK = 0xFF170D00.toInt()
    const val RISK = 0xFFFF4D5E.toInt()
    const val OK = 0xFF5BF0A0.toInt()

    private var label: Typeface? = null
    private var labelBold: Typeface? = null
    private var mono: Typeface? = null
    fun label(c: Context) = label ?: (font(c, R.font.chakra_semibold) ?: Typeface.DEFAULT).also { label = it }
    fun labelBold(c: Context) = labelBold ?: (font(c, R.font.chakra_bold) ?: Typeface.DEFAULT_BOLD).also { labelBold = it }
    fun mono(c: Context) = mono ?: (font(c, R.font.share_tech_mono) ?: Typeface.MONOSPACE).also { mono = it }
    private fun font(c: Context, id: Int) = try { ResourcesCompat.getFont(c, id) } catch (_: Exception) { null }

    fun dp(c: Context, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics)
    fun dpi(c: Context, v: Int) = dp(c, v.toFloat()).roundToInt()

    /** Glass panel: cut top-left and bottom-right corners, cyan hairline, faint inner glow. */
    class Glass(private val c: Context, private val stroke: Int = LINE_DIM, private val fill: Int = GLASS, private val cut: Float = 9f) : Drawable() {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        override fun draw(canvas: Canvas) {
            val b = bounds; val k = dp(c, cut)
            path.reset()
            path.moveTo(b.left + k, b.top.toFloat()); path.lineTo(b.right.toFloat(), b.top.toFloat())
            path.lineTo(b.right.toFloat(), b.bottom - k); path.lineTo(b.right - k, b.bottom.toFloat())
            path.lineTo(b.left.toFloat(), b.bottom.toFloat()); path.lineTo(b.left.toFloat(), b.top + k); path.close()
            p.style = Paint.Style.FILL; p.color = fill; p.shader = null; canvas.drawPath(path, p)
            p.shader = LinearGradient(0f, b.top.toFloat(), 0f, b.top + dp(c, 18f), 0x2E5CE1E6, 0x005CE1E6, Shader.TileMode.CLAMP)
            canvas.drawPath(path, p); p.shader = null
            p.style = Paint.Style.STROKE; p.strokeWidth = dp(c, 1f); p.color = stroke; canvas.drawPath(path, p)
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    fun text(c: Context, s: String, size: Float = 15f, color: Int = INK, bold: Boolean = false) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color); typeface = if (bold) labelBold(c) else label(c); includeFontPadding = false
        setLineSpacing(0f, 1.15f)
    }

    /** Small uppercase label with tracking. */
    fun lab(c: Context, s: String, color: Int = DIM) = TextView(c).apply {
        text = s.uppercase(); textSize = 11f; setTextColor(color); typeface = labelBold(c); letterSpacing = 0.18f; includeFontPadding = false
    }

    /** Glowing number. */
    fun num(c: Context, s: String, size: Float = 22f, color: Int = INK) = TextView(c).apply {
        text = s; textSize = size; setTextColor(color); typeface = mono(c); includeFontPadding = false
        setShadowLayer(dp(c, 6f), 0f, 0f, if (color == ACT) 0x99FFB020.toInt() else 0x8C5CE1E6.toInt())
    }

    fun panel(c: Context, vertical: Boolean = true, pad: Int = 12) = LinearLayout(c).apply {
        orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        background = Glass(c); val p = dpi(c, pad); setPadding(p, dpi(c, pad - 2), p, dpi(c, pad - 2))
    }

    /** Amber action button: what you can do now. */
    fun act(c: Context, s: String, onClick: (View) -> Unit) = Button(c).apply {
        text = s; isAllCaps = false; textSize = 17f; letterSpacing = 0.12f; typeface = labelBold(c); setTextColor(ACT_DARK)
        background = Glass(c, 0xFFFFE3A6.toInt(), ACT, 10f); minHeight = dpi(c, 60); stateListAnimator = null
        setShadowLayer(0f, 0f, 0f, 0); elevation = dp(c, 6f); outlineSpotShadowColorCompat(this)
        setOnClickListener(onClick); press(this)
    }

    /** Secondary button: cyan glass. */
    fun ghost(c: Context, s: String, onClick: (View) -> Unit) = Button(c).apply {
        text = s; isAllCaps = false; textSize = 14f; letterSpacing = 0.1f; typeface = labelBold(c); setTextColor(INK)
        background = Glass(c, LINE_DIM, 0x2A5CE1E6, 8f); minHeight = dpi(c, 50); stateListAnimator = null
        setOnClickListener(onClick); press(this)
    }

    /** A chip that can be picked; the picked one turns amber. */
    fun chip(c: Context, s: String, on: Boolean, onClick: (View) -> Unit) = Button(c).apply {
        text = s; isAllCaps = false; textSize = 13f; letterSpacing = 0.1f; typeface = labelBold(c); minHeight = dpi(c, 48); minWidth = 0; minimumWidth = 0
        setPadding(dpi(c, 10), 0, dpi(c, 10), 0); stateListAnimator = null; setOnClickListener(onClick); setOn(this, on)
    }
    private fun outlineSpotShadowColorCompat(v: View) { if (android.os.Build.VERSION.SDK_INT >= 28) { v.outlineSpotShadowColor = ACT; v.outlineAmbientShadowColor = ACT } }
    fun setOn(b: Button, on: Boolean) {
        b.setTextColor(if (on) ACT else INK)
        b.background = Glass(b.context, if (on) ACT else LINE_DIM, if (on) 0x29FFB020 else 0x145CE1E6, 7f)
    }

    fun lp(w: Int = -1, h: Int = -2, top: Int = 0, weight: Float = 0f, c: Context? = null) =
        LinearLayout.LayoutParams(w, h, weight).apply { if (c != null) topMargin = dpi(c, top) }

    fun row(c: Context, vararg views: View, gap: Int = 8) = LinearLayout(c).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        views.forEachIndexed { i, v -> addView(v, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i > 0) leftMargin = dpi(c, gap) }) }
    }

    /** Screen background: deep void with a faint scanline wash. */
    fun ground(c: Context) = object : Drawable() {
        private val p = Paint()
        override fun draw(canvas: Canvas) {
            canvas.drawColor(VOID)
            p.color = 0x095CE1E6; val step = dp(c, 3f)
            var y = 0f; while (y < bounds.height()) { canvas.drawRect(0f, y, bounds.width().toFloat(), y + 1f, p); y += step }
            p.shader = android.graphics.RadialGradient(bounds.width() / 2f, bounds.height() * 0.35f, bounds.height() * 0.8f, 0x1A5CE1E6, 0x00000000, Shader.TileMode.CLAMP)
            canvas.drawRect(bounds, p); p.shader = null
        }
        override fun setAlpha(alpha: Int) {}
        override fun setColorFilter(cf: android.graphics.ColorFilter?) {}
        @Deprecated("Deprecated in Java") override fun getOpacity() = android.graphics.PixelFormat.OPAQUE
    }

    /** Screen header: step code tag + title + a line that pulses when the phone speaks. */
    fun header(c: Context, kicker: String, title: String) = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        addView(lab(c, kicker, ACT))
        addView(text(c, title, 26f, INK, true).apply { letterSpacing = 0.04f }, lp(c = c, top = 2))
    }

    /** Small press feedback (Field Rig's Motion2.press, simplified). */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    fun press(v: View) = v.setOnTouchListener { b, e ->
        when (e.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> b.animate().scaleX(0.97f).scaleY(0.97f).setDuration(70).start()
            android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> b.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
        }
        false
    }
}
