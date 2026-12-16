package ar.microscopio.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

/** Helpers para armar la interfaz por código, con un estilo oscuro consistente. */
object Ui {
    const val BG = 0xFF101214.toInt()
    const val PANEL = 0xFF1B1E22.toInt()
    const val BTN = 0xFF2A2F35.toInt()
    const val BTN_PRESSED = 0xFF3A4048.toInt()
    const val ACCENT = 0xFF00C2A8.toInt()
    const val TEXT = 0xFFE8EAED.toInt()
    const val TEXT_DIM = 0xFF9AA0A6.toInt()
    const val DANGER = 0xFFE53935.toInt()

    fun Context.dp(v: Number): Int = (v.toFloat() * resources.displayMetrics.density + 0.5f).toInt()

    fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius
        if (stroke > 0) setStroke(stroke, strokeColor)
    }

    /** Botón de barra lateral: texto corto, estado "activo" con borde de color. */
    fun button(ctx: Context, label: String, sizeSp: Float = 13f, onClick: (TextView) -> Unit): TextView {
        val r = ctx.dp(10).toFloat()
        return TextView(ctx).apply {
            text = label
            textSize = sizeSp
            setTextColor(TEXT)
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            val pad = ctx.dp(6)
            setPadding(pad, ctx.dp(8), pad, ctx.dp(8))
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_pressed), rounded(BTN_PRESSED, r))
                addState(intArrayOf(android.R.attr.state_selected), rounded(0xFF12403A.toInt(), r, ctx.dp(2), ACCENT))
                addState(intArrayOf(), rounded(BTN, r))
            }
            isClickable = true
            setOnClickListener { onClick(this) }
        }
    }

    fun chip(ctx: Context, label: String, selected: Boolean = false, onClick: (TextView) -> Unit): TextView =
        button(ctx, label, 13f, onClick).apply {
            isSelected = selected
            setPadding(ctx.dp(12), ctx.dp(7), ctx.dp(12), ctx.dp(7))
        }

    fun title(ctx: Context, text: String) = TextView(ctx).apply {
        this.text = text
        textSize = 15f
        setTextColor(ACCENT)
        typeface = Typeface.DEFAULT_BOLD
        setPadding(0, ctx.dp(14), 0, ctx.dp(6))
    }

    fun label(ctx: Context, text: String, sizeSp: Float = 14f, color: Int = TEXT) = TextView(ctx).apply {
        this.text = text
        textSize = sizeSp
        setTextColor(color)
        setPadding(0, ctx.dp(4), 0, ctx.dp(4))
    }

    fun vbox(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    fun hbox(ctx: Context) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }

    /** Fila de chips que se acomoda en varias líneas. */
    fun flow(ctx: Context, views: List<View>, perRow: Int = 4): LinearLayout {
        val col = vbox(ctx)
        views.chunked(perRow).forEach { row ->
            val h = hbox(ctx)
            row.forEach { v ->
                h.addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    setMargins(ctx.dp(3), ctx.dp(3), ctx.dp(3), ctx.dp(3))
                })
            }
            repeat(perRow - row.size) { h.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f)) }
            col.addView(h)
        }
        return col
    }

    /** Selecciona un chip dentro de un grupo. */
    fun selectOnly(group: List<View>, sel: View) = group.forEach { it.isSelected = it === sel }

    fun slider(ctx: Context, name: String, value: Int, onChange: (Int) -> Unit): LinearLayout {
        val box = vbox(ctx)
        val lbl = label(ctx, "$name: $value%", 13f, TEXT_DIM)
        val sb = SeekBar(ctx).apply {
            max = 100
            progress = value.coerceIn(0, 100)
            progressTintList = ColorStateList.valueOf(ACCENT)
            thumbTintList = ColorStateList.valueOf(ACCENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    lbl.text = "$name: $p%"
                    if (fromUser) onChange(p)
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) {}
            })
        }
        box.addView(lbl)
        box.addView(sb)
        return box
    }

    fun toggle(ctx: Context, label: String, on: Boolean, onChange: (Boolean) -> Unit): TextView {
        fun txt(v: Boolean) = (if (v) "✔  " else "○  ") + label
        return button(ctx, txt(on), 14f) { }.apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(ctx.dp(12), ctx.dp(9), ctx.dp(12), ctx.dp(9))
            isSelected = on
            setOnClickListener {
                isSelected = !isSelected
                text = txt(isSelected)
                onChange(isSelected)
            }
        }
    }

    fun input(ctx: Context, hint: String, numeric: Boolean = false, initial: String = "") = EditText(ctx).apply {
        this.hint = hint
        setText(initial)
        setTextColor(TEXT)
        setHintTextColor(TEXT_DIM)
        textSize = 16f
        isSingleLine = true
        inputType = if (numeric) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT
        background = rounded(BTN, ctx.dp(8).toFloat())
        setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
    }

    fun spacer(ctx: Context, h: Int = 8) = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(1, ctx.dp(h)) }

    fun lp(w: Int, h: Int, weight: Float = 0f, margin: Int = 0) = LinearLayout.LayoutParams(w, h, weight).apply {
        setMargins(margin, margin, margin, margin)
    }

    val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun parseNumber(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

    @Suppress("unused") val TRANSPARENT = Color.TRANSPARENT
}
