package ar.microscopio.app

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ar.microscopio.app.Ui.dp

/** Herramientas de referencia para el banco: colores, códigos SMD, capacitores, encapsulados. */
class ToolsActivity : Activity() {

    private lateinit var content: FrameLayout
    private val tabs = mutableListOf<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = Ui.hbox(this).apply { setBackgroundColor(Ui.BG); gravity = Gravity.TOP }
        val side = Ui.vbox(this).apply { setBackgroundColor(Ui.PANEL); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        side.addView(Ui.button(this, "← Volver", 14f) { finish() }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        side.addView(Ui.spacer(this, 10))
        val sections = listOf(
            "Colores de\nresistencia" to ::colorTab,
            "Código SMD\nresistencias" to ::smdTab,
            "Código de\ncapacitores" to ::capTab,
            "Calculadoras" to ::calcTab,
            "Medidas de\nencapsulados" to ::packagesTab,
        )
        sections.forEach { (name, builder) ->
            val b = Ui.button(this, name, 14f) { show(it, builder()) }
            tabs += b
            side.addView(b, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        }
        root.addView(ScrollView(this).apply { addView(side) }, LinearLayout.LayoutParams(dp(180), Ui.MATCH))
        content = FrameLayout(this)
        root.addView(content, LinearLayout.LayoutParams(0, Ui.MATCH, 1f))
        setContentView(root)
        show(tabs[0], colorTab())
    }

    private fun show(tab: View, v: View) {
        Ui.selectOnly(tabs, tab)
        content.removeAllViews()
        content.addView(ScrollView(this).apply {
            setPadding(dp(24), dp(12), dp(24), dp(24))
            addView(v)
        }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
    }

    private fun result(text: String = "") = Ui.label(this, text, 26f, Ui.ACCENT).apply {
        setPadding(0, dp(10), 0, dp(10))
    }

    private fun watch(e: EditText, f: () -> Unit) = e.addTextChangedListener(object : TextWatcher {
        override fun afterTextChanged(s: Editable?) = f()
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    })

    // ------------------------------------------------------------------
    // Colores
    // ------------------------------------------------------------------

    private fun colorTab(): View {
        val c = Ui.vbox(this)
        c.addView(Ui.label(this, "Código de colores de resistencias", 22f))
        var bandCount = 4
        val bands = mutableListOf("Marrón", "Negro", "Rojo", "Dorado", "Marrón", "Marrón")
        val res = result()
        val drawing = ResistorDrawing()
        val pickers = Ui.vbox(this)

        fun digitCount() = if (bandCount == 4) 2 else 3
        fun recompute() {
            val dc = digitCount()
            val digits = bands.take(dc).map { ElectronicsCalc.color(it).digit ?: 0 }
            val mult = ElectronicsCalc.color(bands[dc]).multiplierExp ?: 0
            val tol = ElectronicsCalc.color(bands[dc + 1]).tolerance ?: ""
            val v = ElectronicsCalc.resistorValue(digits, mult)
            var txt = "${ElectronicsCalc.formatOhms(v)}  $tol"
            if (bandCount == 6) ElectronicsCalc.color(bands[5]).tempCo?.let { txt += "  ·  $it" }
            res.text = txt
            drawing.colors = bands.take(bandCount).map { ElectronicsCalc.color(it).argb }
        }

        fun buildPickers() {
            pickers.removeAllViews()
            val dc = digitCount()
            val names = (1..dc).map { "Dígito $it" } + listOf("Multiplicador", "Tolerancia") + (if (bandCount == 6) listOf("Temperatura") else emptyList())
            names.forEachIndexed { idx, name ->
                pickers.addView(Ui.label(this, "Banda ${idx + 1}: $name", 13f, Ui.TEXT_DIM))
                val options = ElectronicsCalc.COLORS.filter {
                    when {
                        idx < dc -> it.digit != null
                        idx == dc -> it.multiplierExp != null
                        idx == dc + 1 -> it.tolerance != null
                        else -> it.tempCo != null
                    }
                }
                val chips = mutableListOf<View>()
                options.forEach { col ->
                    chips += colorChip(col, bands[idx] == col.name) { v ->
                        Ui.selectOnly(chips, v); bands[idx] = col.name; recompute()
                    }
                }
                pickers.addView(Ui.flow(this, chips, 7))
            }
            // Si un color quedó inválido para su banda, corregir
            for (i in 0 until dc) if (ElectronicsCalc.color(bands[i]).digit == null) bands[i] = "Negro"
            recompute()
        }

        val countChips = mutableListOf<View>()
        listOf(4, 5, 6).forEach { n ->
            countChips += Ui.chip(this, "$n bandas", n == bandCount) { v ->
                Ui.selectOnly(countChips, v); bandCount = n
                if (n == 4) { bands[2] = "Rojo"; bands[3] = "Dorado" } else { bands[2] = "Negro"; bands[3] = "Marrón"; bands[4] = "Marrón" }
                buildPickers()
            }
        }
        c.addView(Ui.flow(this, countChips, 3))
        c.addView(drawing, LinearLayout.LayoutParams(Ui.MATCH, dp(90)))
        c.addView(res)
        c.addView(pickers)

        // Valor → colores
        c.addView(Ui.title(this, "Al revés: de valor a colores"))
        val input = Ui.input(this, "Ej: 4k7, 220, 1M, 0R47")
        val out = Ui.label(this, "", 16f)
        watch(input) {
            val ohms = ElectronicsCalc.parseOhms(input.text.toString())
            out.text = if (ohms == null) "" else {
                val b4 = ElectronicsCalc.ohmsToBands(ohms, 2)
                val b5 = ElectronicsCalc.ohmsToBands(ohms, 3)
                buildString {
                    append(ElectronicsCalc.formatOhms(ohms)).append("\n")
                    append("4 bandas: ").append(b4?.joinToString(" – ")?.plus(" – (tolerancia)") ?: "no representable con 2 dígitos").append("\n")
                    append("5 bandas: ").append(b5?.joinToString(" – ")?.plus(" – (tolerancia)") ?: "no representable")
                    val e24 = ElectronicsCalc.nearestE24(ohms)
                    if (kotlin.math.abs(e24 - ohms) / ohms > 0.001) append("\nValor comercial E24 más cercano: ").append(ElectronicsCalc.formatOhms(e24))
                }
            }
        }
        c.addView(input)
        c.addView(out)
        buildPickers()
        return c
    }

    private fun colorChip(col: ElectronicsCalc.BandColor, sel: Boolean, onClick: (TextView) -> Unit): TextView {
        val dark = col.name in listOf("Negro", "Marrón", "Azul", "Violeta", "Rojo", "Verde")
        return Ui.chip(this, col.name, sel, onClick).apply {
            textSize = 12f
            if (col.argb != 0) {
                val r = dp(10).toFloat()
                background = android.graphics.drawable.StateListDrawable().apply {
                    addState(intArrayOf(android.R.attr.state_selected), Ui.rounded(col.argb, r, dp(3), Ui.ACCENT))
                    addState(intArrayOf(), Ui.rounded(col.argb, r, dp(1), 0xFF555555.toInt()))
                }
                setTextColor(if (dark) Color.WHITE else Color.BLACK)
            }
        }
    }

    /** Dibujo de una resistencia con sus bandas. */
    private inner class ResistorDrawing : View(this@ToolsActivity) {
        var colors: List<Int> = emptyList(); set(v) { field = v; invalidate() }
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            val bodyW = minOf(w * 0.7f, dp(420).toFloat())
            val left = (w - bodyW) / 2; val right = left + bodyW
            p.color = 0xFF9E9E9E.toInt(); p.strokeWidth = dp(4).toFloat()
            canvas.drawLine(left - dp(60), h / 2, right + dp(60), h / 2, p)
            p.color = 0xFFE3C99B.toInt()
            canvas.drawRoundRect(RectF(left, h * 0.15f, right, h * 0.85f), h * 0.3f, h * 0.3f, p)
            val n = colors.size
            if (n == 0) return
            val bw = bodyW / 14
            colors.forEachIndexed { i, col ->
                // la última banda (tolerancia) separada a la derecha
                val isLast = i == n - 1 && n >= 4
                val x = if (isLast) right - bw * 2.5f else left + bw * (2 + i * 1.8f)
                p.color = if (col == 0) 0xFFE3C99B.toInt() else col
                canvas.drawRect(x, h * 0.15f, x + bw, h * 0.85f, p)
            }
        }
    }

    // ------------------------------------------------------------------
    // SMD
    // ------------------------------------------------------------------

    private fun smdTab(): View {
        val c = Ui.vbox(this)
        c.addView(Ui.label(this, "Código impreso en resistencias SMD", 22f))
        c.addView(Ui.label(this, "Escribí lo que ves en el componente (con el microscopio se lee perfecto):", 14f, Ui.TEXT_DIM))
        val input = Ui.input(this, "Ej: 103, 4R7, 1002, 01C, R010")
        val res = result()
        val sys = Ui.label(this, "", 14f, Ui.TEXT_DIM)
        watch(input) {
            val r = ElectronicsCalc.decodeSmdResistor(input.text.toString())
            res.text = r?.let { ElectronicsCalc.formatOhms(it.first) } ?: if (input.text.isNullOrBlank()) "" else "Código no reconocido"
            sys.text = r?.second ?: ""
        }
        c.addView(input)
        c.addView(res)
        c.addView(sys)
        c.addView(Ui.title(this, "Cómo se lee"))
        c.addView(Ui.label(this,
            "• 3 dígitos (5%): dos cifras + cantidad de ceros. 472 = 47 × 100 = 4,7 kΩ\n" +
            "• 4 dígitos (1%): tres cifras + ceros. 1002 = 100 × 100 = 10 kΩ\n" +
            "• R marca la coma: 4R7 = 4,7 Ω · R10 = 0,1 Ω\n" +
            "• EIA-96 (1%): número de tabla + letra multiplicadora. 01C = 10 kΩ\n" +
            "  Letras: Z=0,001 Y/R=0,01 X/S=0,1 A=1 B/H=10 C=100 D=1k E=10k F=100k\n" +
            "• 0 / 000 = puente de 0 Ω\n" +
            "• Shunts: M marca la coma en miliohms. 5M0 = 5 mΩ", 14f))
        return c
    }

    // ------------------------------------------------------------------
    // Capacitores
    // ------------------------------------------------------------------

    private fun capTab(): View {
        val c = Ui.vbox(this)
        c.addView(Ui.label(this, "Código de capacitores", 22f))
        val input = Ui.input(this, "Ej: 104, 222, 4n7, 2p2, 0.1")
        val res = result()
        watch(input) {
            val f = ElectronicsCalc.decodeCapacitor(input.text.toString())
            res.text = if (f == null) (if (input.text.isNullOrBlank()) "" else "Código no reconocido") else {
                val pf = f * 1e12
                "${ElectronicsCalc.formatFarads(f)}   (= ${Geo.fmt(pf, if (pf < 10) 1 else 0)} pF)"
            }
        }
        c.addView(input)
        c.addView(res)
        c.addView(Ui.title(this, "Valores comunes"))
        c.addView(Ui.label(this,
            "101 = 100 pF   ·   102 = 1 nF   ·   103 = 10 nF   ·   104 = 100 nF\n" +
            "105 = 1 µF   ·   220 = 22 pF   ·   471 = 470 pF   ·   223 = 22 nF\n\n" +
            "Letra de tolerancia: B ±0,1pF · C ±0,25pF · D ±0,5pF · F ±1% · G ±2% · J ±5% · K ±10% · M ±20% · Z +80/−20%\n\n" +
            "Electrolíticos SMD: la franja/borde negro marca el negativo.\n" +
            "Tantalio SMD: ¡la franja marca el POSITIVO!", 14f))
        return c
    }

    // ------------------------------------------------------------------
    // Calculadoras
    // ------------------------------------------------------------------

    private fun calcTab(): View {
        val c = Ui.vbox(this)
        c.addView(Ui.label(this, "Calculadoras rápidas", 22f))

        c.addView(Ui.title(this, "Resistencia para LED"))
        val vs = Ui.input(this, "Tensión de fuente (V)", true, "5")
        val vl = Ui.input(this, "Tensión del LED (V) (rojo 2 · blanco/azul 3)", true, "2")
        val il = Ui.input(this, "Corriente (mA)", true, "10")
        val ledOut = Ui.label(this, "", 16f, Ui.ACCENT)
        fun led() {
            val a = Ui.parseNumber(vs.text.toString()); val b = Ui.parseNumber(vl.text.toString()); val i = Ui.parseNumber(il.text.toString())
            ledOut.text = if (a == null || b == null || i == null || i <= 0 || a <= b) "Revisá los valores" else {
                val r = ElectronicsCalc.ledResistor(a, b, i)
                val pw = (a - b) * i / 1000
                "R = ${ElectronicsCalc.formatOhms(r)}  → comercial ${ElectronicsCalc.formatOhms(ElectronicsCalc.nearestE24(r))}  ·  Potencia ${Geo.fmt(pw * 1000, 0)} mW"
            }
        }
        listOf(vs, vl, il).forEach { c.addView(it, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3))); watch(it) { led() } }
        c.addView(ledOut); led()

        c.addView(Ui.title(this, "Divisor resistivo"))
        val vin = Ui.input(this, "Vin (V)", true, "12")
        val r1 = Ui.input(this, "R1 (arriba) ej 10k", false, "10k")
        val r2 = Ui.input(this, "R2 (abajo) ej 4k7", false, "4k7")
        val divOut = Ui.label(this, "", 16f, Ui.ACCENT)
        fun div() {
            val v = Ui.parseNumber(vin.text.toString())
            val a = ElectronicsCalc.parseOhms(r1.text.toString()); val b = ElectronicsCalc.parseOhms(r2.text.toString())
            divOut.text = if (v == null || a == null || b == null || a + b <= 0) "Revisá los valores" else {
                val i = v / (a + b)
                "Vout = ${Geo.fmt(ElectronicsCalc.divider(v, a, b), 3)} V  ·  Corriente ${Geo.fmt(i * 1000, 3)} mA"
            }
        }
        listOf(vin, r1, r2).forEach { c.addView(it, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3))); watch(it) { div() } }
        c.addView(divOut); div()

        c.addView(Ui.title(this, "Ley de Ohm (completá 2 de 3)"))
        val ov = Ui.input(this, "Tensión V", true)
        val oi = Ui.input(this, "Corriente mA", true)
        val or = Ui.input(this, "Resistencia (ej 1k)")
        val ohmOut = Ui.label(this, "", 16f, Ui.ACCENT)
        fun ohm() {
            val v = Ui.parseNumber(ov.text.toString()); val i = Ui.parseNumber(oi.text.toString())?.div(1000); val r = ElectronicsCalc.parseOhms(or.text.toString())
            ohmOut.text = when {
                v != null && r != null && r > 0 && i == null -> "I = ${Geo.fmt(v / r * 1000, 3)} mA  ·  P = ${Geo.fmt(v * v / r * 1000, 1)} mW"
                v != null && i != null && r == null && i > 0 -> "R = ${ElectronicsCalc.formatOhms(v / i)}  ·  P = ${Geo.fmt(v * i * 1000, 1)} mW"
                i != null && r != null && v == null -> "V = ${Geo.fmt(i * r, 3)} V  ·  P = ${Geo.fmt(i * i * r * 1000, 1)} mW"
                else -> "Dejá vacío el valor que querés calcular"
            }
        }
        listOf(ov, oi, or).forEach { c.addView(it, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3))); watch(it) { ohm() } }
        c.addView(ohmOut); ohm()

        c.addView(Ui.title(this, "Conversor mm ↔ mil ↔ pulgadas"))
        val mm = Ui.input(this, "Milímetros", true)
        val convOut = Ui.label(this, "", 16f, Ui.ACCENT)
        watch(mm) {
            val v = Ui.parseNumber(mm.text.toString())
            convOut.text = if (v == null) "" else "${Geo.fmt(v / Geo.MM_PER_MIL, 2)} mil  ·  ${Geo.fmt(v / 25.4, 4)} in  ·  ${Geo.fmt(v * 1000, 0)} µm"
        }
        c.addView(mm); c.addView(convOut)
        return c
    }

    // ------------------------------------------------------------------
    // Encapsulados
    // ------------------------------------------------------------------

    private fun packagesTab(): View {
        val c = Ui.vbox(this)
        c.addView(Ui.label(this, "Medidas típicas de encapsulados", 22f))
        c.addView(Ui.label(this, "Sirven también para calibrar: medí el largo de un 0805 (2,0 mm) o el paso de un SOIC (1,27 mm).", 14f, Ui.TEXT_DIM))
        ElectronicsCalc.PACKAGES.forEach { (name, size, note) ->
            val row = Ui.hbox(this).apply {
                background = Ui.rounded(Ui.PANEL, dp(8).toFloat())
                setPadding(dp(14), dp(10), dp(14), dp(10))
            }
            row.addView(Ui.label(this, name, 16f, Ui.ACCENT), Ui.lp(dp(130), Ui.WRAP))
            row.addView(Ui.label(this, size, 16f), Ui.lp(0, Ui.WRAP, 1f))
            row.addView(Ui.label(this, note, 13f, Ui.TEXT_DIM), Ui.lp(0, Ui.WRAP, 1f))
            c.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        }
        c.addView(Ui.label(this, "\nCódigo de tamaño imperial: 0805 = 0,08\" × 0,05\". El métrico va en décimas de mm: 2012 = 2,0 × 1,2 mm.", 13f, Ui.TEXT_DIM))
        return c
    }
}
