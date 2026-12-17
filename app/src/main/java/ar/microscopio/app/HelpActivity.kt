package ar.microscopio.app

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ar.microscopio.app.Ui.dp

/** Ayuda dentro de la app: explicaciones paso a paso, con ejemplos y dibujos. */
class HelpActivity : Activity() {

    companion object {
        const val EXTRA_TAB = "tab"
        const val TAB_CALIBRAR = 1
    }

    private lateinit var content: FrameLayout
    private val tabs = mutableListOf<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = Ui.hbox(this).apply { setBackgroundColor(Ui.BG); gravity = Gravity.TOP }
        val side = Ui.vbox(this).apply { setBackgroundColor(Ui.PANEL); setPadding(dp(8), dp(8), dp(8), dp(8)) }
        side.addView(Ui.button(this, "← Volver", 14f) { finish() }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        side.addView(Ui.label(this, "AYUDA", 11f, Ui.TEXT_DIM).apply { setPadding(dp(6), dp(10), 0, dp(4)) })
        val sections = listOf(
            "Empezar" to ::startTab,
            "Calibrar\npaso a paso" to ::calibrateTab,
            "Medir" to ::measureTab,
            "Peine de paso" to ::combTab,
            "Ver mejor" to ::viewTab,
            "Fotos y videos" to ::photosTab,
            "Si algo falla" to ::problemsTab,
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
        val start = intent.getIntExtra(EXTRA_TAB, 0).coerceIn(0, sections.size - 1)
        show(tabs[start], sections[start].second())
    }

    private fun show(tab: View, v: View) {
        Ui.selectOnly(tabs, tab)
        content.removeAllViews()
        content.addView(ScrollView(this).apply {
            setPadding(dp(28), dp(16), dp(28), dp(32))
            addView(v)
        }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
    }

    // ------------------------------------------------------------------
    // Piezas de texto
    // ------------------------------------------------------------------

    private fun page(title: String, intro: String? = null): LinearLayout {
        val c = Ui.vbox(this)
        c.addView(Ui.label(this, title, 24f).apply { typeface = Typeface.DEFAULT_BOLD })
        if (intro != null) c.addView(Ui.label(this, intro, 16f, Ui.TEXT_DIM).apply { setPadding(0, dp(4), 0, dp(8)) })
        return c
    }

    private fun LinearLayout.h(text: String) = addView(Ui.title(this@HelpActivity, text).apply { textSize = 18f; setPadding(0, dp(18), 0, dp(6)) })

    private fun LinearLayout.p(text: String) = addView(Ui.label(this@HelpActivity, text, 16f).apply { setLineSpacing(0f, 1.15f) })

    /** Paso numerado: círculo con el número y el texto al lado. */
    private fun LinearLayout.step(n: Int, title: String, text: String) {
        val row = Ui.hbox(this@HelpActivity).apply { gravity = Gravity.TOP; setPadding(0, dp(8), 0, dp(4)) }
        val num = TextView(this@HelpActivity).apply {
            this.text = n.toString(); textSize = 18f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK); gravity = Gravity.CENTER
            background = Ui.rounded(Ui.ACCENT, dp(18).toFloat())
        }
        row.addView(num, LinearLayout.LayoutParams(dp(36), dp(36)).apply { rightMargin = dp(14) })
        val col = Ui.vbox(this@HelpActivity)
        col.addView(Ui.label(this@HelpActivity, title, 17f).apply { typeface = Typeface.DEFAULT_BOLD })
        col.addView(Ui.label(this@HelpActivity, text, 15f, Ui.TEXT_DIM).apply { setLineSpacing(0f, 1.15f) })
        row.addView(col, LinearLayout.LayoutParams(0, Ui.WRAP, 1f))
        addView(row)
    }

    private fun LinearLayout.box(text: String, color: Int, title: String) {
        val b = Ui.vbox(this@HelpActivity).apply {
            background = Ui.rounded((color and 0x00FFFFFF) or 0x22000000, dp(10).toFloat(), dp(2), color)
            setPadding(dp(16), dp(10), dp(16), dp(12))
        }
        b.addView(Ui.label(this@HelpActivity, title, 15f, color).apply { typeface = Typeface.DEFAULT_BOLD })
        b.addView(Ui.label(this@HelpActivity, text, 15f).apply { setLineSpacing(0f, 1.15f) })
        addView(b, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(6)))
    }

    private fun LinearLayout.tip(text: String) = box(text, Ui.ACCENT, "💡 Consejo")
    private fun LinearLayout.warn(text: String) = box(text, 0xFFFFB74D.toInt(), "⚠ Ojo")
    private fun LinearLayout.example(title: String, text: String) = box(text, 0xFF64B5F6.toInt(), "Ejemplo: $title")

    /** Imitación del cuadro "Calibrar escala" con los valores a escribir. */
    private fun LinearLayout.dialogMock(rows: List<Pair<String, String>>) {
        val b = Ui.vbox(this@HelpActivity).apply {
            background = Ui.rounded(0xFF2A2F35.toInt(), dp(10).toFloat())
            setPadding(dp(16), dp(10), dp(16), dp(12))
        }
        b.addView(Ui.label(this@HelpActivity, "Calibrar escala", 15f).apply { typeface = Typeface.DEFAULT_BOLD })
        rows.forEach { (k, v) ->
            val r = Ui.hbox(this@HelpActivity)
            r.addView(Ui.label(this@HelpActivity, k, 14f, Ui.TEXT_DIM), LinearLayout.LayoutParams(dp(190), Ui.WRAP))
            r.addView(Ui.label(this@HelpActivity, v, 15f, Ui.ACCENT).apply { typeface = Typeface.DEFAULT_BOLD })
            b.addView(r)
        }
        addView(b, LinearLayout.LayoutParams(dp(460), Ui.WRAP).apply { setMargins(0, dp(6), 0, dp(6)) })
    }

    private fun LinearLayout.diagram(kind: Diagram.Kind, heightDp: Int = 150) =
        addView(Diagram(this@HelpActivity, kind), LinearLayout.LayoutParams(Ui.MATCH, dp(heightDp)).apply { setMargins(0, dp(8), 0, dp(8)) })

    // ------------------------------------------------------------------
    // Secciones
    // ------------------------------------------------------------------

    private fun startTab(): View = page("Empezar", "Cómo está organizada la pantalla y qué hacer la primera vez.").apply {
        h("La pantalla")
        p("• Columna izquierda (MEDIR): herramientas para medir sobre la imagen.\n" +
          "• Centro: la imagen del microscopio. Pellizcá para acercar, arrastrá para mover, doble toque para 3×.\n" +
          "• Columna derecha: FOTO (verde), Video, Congelar, zoom, Rotar, Espejo, ajustes de Cámara y Vista, Galería, Herramientas y esta Ayuda.\n" +
          "• Arriba a la izquierda: la calibración que se está usando. Abajo a la izquierda: la barra de escala. Abajo a la derecha: resolución y cuadros por segundo.")
        h("La primera vez")
        step(1, "Enchufá el microscopio", "Con el adaptador OTG. Si Android pregunta, elegí esta app y marcá \"Usar siempre\".")
        step(2, "Enfocá", "Subí o bajá el microscopio y girá la rueda de foco hasta que la placa se vea nítida. Ajustá la luz con la ruedita de los LED.")
        step(3, "Calibrá", "Así la app sabe cuántos milímetros es cada punto de la imagen. Está explicado paso a paso en \"Calibrar\".")
        step(4, "Medí y sacá fotos", "Con las herramientas de la izquierda. La FOTO guarda la imagen con las medidas, la escala y la fecha.")
        tip("Si no calibrás, las medidas salen en \"px\" (puntos de la imagen), que no sirven para saber el tamaño real.")
    }

    private fun calibrateTab(): View = page(
        "Calibrar paso a paso",
        "Calibrar es decirle a la app cuánto mide algo que ya conocés. Con eso, la app calcula cuántos puntos de la imagen hay en cada milímetro y desde ahí puede medir cualquier otra cosa."
    ).apply {
        h("La idea, en una frase")
        p("Trazás una línea sobre algo de medida conocida (por ejemplo, de una pata a otra de un conector) y escribís cuánto mide de verdad. Listo: la app aprende la escala.")

        h("¿Qué uso de referencia?")
        p("Algo que esté a la misma altura que lo que querés medir y cuya medida sepas con certeza:")
        p("• Una regla con milímetros o papel milimetrado (lo más seguro).\n" +
          "• Los contactos de un conector SATA: están cada 1,27 mm.\n" +
          "• Las patas de un integrado SOIC: cada 1,27 mm. DIP / pines de header: cada 2,54 mm.\n" +
          "• El largo de una resistencia o capacitor SMD: 0805 = 2,0 mm, 0603 = 1,6 mm, 1206 = 3,2 mm.")

        h("Los pasos")
        step(1, "Enfocá y no muevas más el microscopio",
            "La escala depende de la altura del microscopio. Si después lo subís o bajás, hay que volver a calibrar.")
        step(2, "Tocá \"Calibrar\" (columna izquierda)",
            "Arriba aparece: \"Calibrar: trazá una línea sobre una medida conocida\".")
        step(3, "Trazá la línea",
            "Apoyá el dedo en el centro de la primera pata, arrastrá hasta el centro de la última y soltá. Podés hacer zoom con dos dedos antes, para ser más preciso. Si quedó corrida, arrastrá el puntito del extremo para corregirla.")
        diagram(Diagram.Kind.SATA)
        step(4, "Escribí la medida real",
            "Se abre el cuadro \"Calibrar escala\". En \"Medida real\" va la distancia entre DOS patas vecinas (el paso), y en \"Cantidad de pasos\" cuántos espacios hay entre la primera y la última pata que tocaste.")
        p("Para contar los pasos: contá los ESPACIOS, no las patas. De la pata 1 a la 7 hay 6 espacios. (Igual que entre los dedos de una mano: 5 dedos, 4 espacios.)")
        dialogMock(listOf("Medida real" to "1,27", "Unidad" to "mm", "Cantidad de pasos" to "6", "Nombre" to "SATA - foco cerca"))
        p("La app hace la cuenta: 6 × 1,27 = 7,62 mm.")
        step(5, "Ponele un nombre y tocá Guardar",
            "Un nombre que te recuerde la altura del microscopio: \"Foco cerca\", \"Aumento máximo\", \"Placa entera\". Aparece arriba a la izquierda y abajo se dibuja la barra de escala.")
        step(6, "Comprobá que quedó bien",
            "Medí algo que conozcas con \"Distancia\". Por ejemplo, de una pata a la de al lado: tiene que dar cerca de 1,27 mm. O poné el Peine en 1,27 mm: las líneas tienen que caer sobre las patas.")

        h("Otros ejemplos")
        example("con una regla",
            "Poné la regla bajo el microscopio. Trazá la línea de la marca de 0 a la de 5 mm. En el cuadro: Medida real 5, unidad mm, pasos 1.")
        diagram(Diagram.Kind.RULER, 120)
        example("con una resistencia 0805",
            "Trazá la línea de punta a punta del componente (incluyendo los extremos metálicos). En el cuadro: Medida real 2,0, unidad mm, pasos 1. Es menos preciso que la regla o las patas, porque los componentes varían un poco.")

        h("Las reglas de oro")
        tip("Cuanto más larga la línea, más precisa la calibración. Mejor de la pata 1 a la 7 que de la 1 a la 2.")
        tip("Una calibración por cada altura del microscopio. Guardalas con nombre y elegí la que corresponde tocando el botón de arriba a la izquierda.")
        tip("El zoom de la pantalla (pellizcar) y la resolución NO cambian la calibración: la app los tiene en cuenta sola.")
        warn("La escala vale para lo que está a la misma distancia del lente. Si calibrás sobre la placa y medís algo alto (un capacitor, un conector), la medida sale un poco más grande de lo real. Si es importante, calibrá a la altura de lo que vas a medir.")
        warn("Si la barra de escala ya no coincide con lo que ves (por ejemplo, el peine no cae sobre patas que sabés que son de 1,27 mm), probablemente se movió el microscopio: recalibrá.")
    }

    private fun measureTab(): View = page("Medir", "Primero calibrá (ver \"Calibrar paso a paso\"). Después elegí una herramienta en la columna izquierda.").apply {
        step(1, "↔ Distancia", "Arrastrá de un punto a otro. Ej.: ancho de una pista, separación entre dos patas, largo de un componente.")
        step(2, "∠ Ángulo", "Arrastrá desde el vértice por el primer lado, y después tocá donde termina el segundo lado. Ej.: cuánto está doblada una pata.")
        step(3, "◯ Círculo", "Arrastrá desde el centro hasta el borde. Muestra el diámetro (Ø). Ej.: un agujero, una vía, un pad redondo.")
        step(4, "▭ Rectángulo", "Arrastrá de una esquina a la opuesta. Muestra ancho × alto y el área. Ej.: el cuerpo de un integrado, un pad.")
        step(5, "✎ Nota", "Tocá donde querés una etiqueta y escribila. Ej.: \"soldadura fría\", \"C12\", \"pista cortada\".")
        h("Corregir y borrar")
        p("• Para ajustar una medida, arrastrá el puntito de su extremo.\n• \"Deshacer\" borra la última. \"Borrar\" borra todas.\n• Con dos dedos podés hacer zoom y moverte aunque estés con una herramienta.")
        tip("Para medir con precisión: acercá con zoom, poné los extremos con cuidado y, si la imagen tiembla, tocá \"Congelar\" y medí sobre la imagen quieta.")
        h("Unidades")
        p("En \"Vista › Unidad\" elegís milímetros (mm, y µm para cosas muy chicas: 1 mm = 1000 µm) o milésimas de pulgada (mil, usadas en placas: 1 mil = 0,0254 mm).")
        example("medir una pista", "Con Distancia, de un borde de la pista al otro, de forma perpendicular. Una pista típica de señal mide 0,15 a 0,3 mm.")
    }

    private fun combTab(): View = page(
        "Peine de paso",
        "El peine son líneas paralelas separadas por una distancia exacta. Sirve para comparar de un vistazo la separación de las patas de un chip o conector."
    ).apply {
        h("¿Para qué sirve?")
        p("• Saber qué encapsulado es un chip: probás pasos (0,5 / 0,65 / 1,27 / 2,54 mm…) hasta que las líneas coinciden con las patas.\n" +
          "• Ver si hay patas dobladas o corridas: quedan fuera de las líneas.\n" +
          "• Comprobar que la calibración está bien: sobre patas conocidas, las líneas tienen que coincidir.")
        diagram(Diagram.Kind.COMB, 190)
        h("Cómo se usa")
        step(1, "Calibrá primero", "Sin calibración el peine no sabe cuánto es un milímetro.")
        step(2, "Tocá \"Peine\"", "Aparece sobre la imagen.")
        step(3, "Elegí el paso", "En \"Vista › Paso del peine\". También podés cambiar la cantidad de líneas (patas).")
        step(4, "Ubicalo", "Arrastrá para moverlo. Para girarlo, arrastrá el círculo rosa de la punta, o usá los botones ↺ ↻ en Vista.")
        tip("No hace falta que cada línea caiga justo en el centro de una pata: lo que importa es que la separación entre líneas sea la misma que entre patas.")
    }

    private fun viewTab(): View = page("Ver mejor").apply {
        h("Mover la imagen")
        p("• Pellizcar: zoom (hasta 12×). Doble toque: 3× o volver.\n• Arrastrar con un dedo (herramienta Mover) o con dos dedos (cualquier herramienta).\n• Rotar 90° y Espejo: útil para ver la placa del lado de las soldaduras con la misma orientación que del lado de los componentes.\n• Vista 1:1: vuelve a la imagen entera.\n• Congelar: deja la imagen quieta para mirar o medir tranquilo.")
        h("Filtros (Vista › Filtro de imagen)")
        p("• Canal verde y Alto contraste: hacen resaltar pistas, puentes de estaño y fisuras.\n• Gris: quita el color, ayuda a ver el relieve.\n• Invertido: a veces deja leer mejor textos borrosos de los chips.")
        h("Guías")
        p("• Barra de escala: siempre a la vista si hay calibración.\n• Cruz central con marcas cada 0,5 mm.\n• Grilla con la separación que elijas.")
        h("Comparar con una foto de referencia")
        p("En Vista › Comparar: elegí una foto (por ejemplo, de una placa sana igual) y se superpone sobre la imagen en vivo, con la transparencia que quieras. Sirve para encontrar qué componente falta o está distinto.")
        h("Ajustes de la cámara (botón Cámara)")
        p("Brillo, contraste, nitidez, exposición, balance de blancos y antiparpadeo de 50 Hz. Si hay reflejos fuertes en el estaño, bajá la exposición o la luz de los LED.")
    }

    private fun photosTab(): View = page("Fotos y videos").apply {
        step(1, "FOTO (botón verde)", "Guarda la imagen. Si hay medidas o guías, sale con la barra de escala, la fecha y la etiqueta, y además se guarda una copia original sin dibujos.")
        step(2, "Etiqueta", "En Vista › Al guardar, escribí el trabajo (ej.: \"TV Philips - fuente\"). Sale en la foto y en el nombre del archivo.")
        step(3, "Video", "Graba lo que se ve. En Vista podés activar el audio para ir comentando.")
        step(4, "Galería", "Tocá una foto para verla grande, con zoom. Mantené apretado para seleccionar varias y Compartir (WhatsApp, mail) o Borrar.")
        step(5, "Comparar 2 (antes y después)", "Seleccioná dos fotos y tocá \"Comparar 2\": se ven lado a lado y el zoom se mueve en las dos a la vez.")
        tip("Todo queda también en la Galería de la tablet, carpeta \"Microscopio\".")
    }

    private fun problemsTab(): View = page("Si algo falla").apply {
        h("No aparece la imagen")
        p("• Tocá Reconectar. Si no, \"Dispositivos USB\" muestra lo que ve Android y deja elegir el microscopio a mano.\n• Probá otro adaptador OTG o cable. En algunas tablets hay que activar OTG en Ajustes.\n• Cerrá otras apps de cámara.")
        h("La imagen se corta o salen franjas de colores")
        p("• En Cámara, probá una resolución menor (320×240).\n• Bajá un poco la luz de los LED: consumen corriente del USB.\n• Un hub USB con alimentación ayuda si la tablet no da suficiente corriente.")
        h("La imagen se queda congelada")
        p("La app se recupera sola en unos segundos (aparece \"reconectando…\"). Si no vuelve, tocá Reconectar o desenchufá y enchufá el microscopio.")
        h("Las medidas no dan bien")
        p("• Revisá que esté elegida la calibración correcta (arriba a la izquierda).\n• Si moviste la altura del microscopio, recalibrá.\n• Calibrá con una línea larga y con zoom para poner bien los extremos.")
        h("La imagen está borrosa")
        p("Girá la rueda de foco y subí o bajá el microscopio. Cuanto más cerca, más aumento pero menos zona nítida.")
    }
}

/** Dibujos simples para la ayuda. */
class Diagram(ctx: Context, private val kind: Kind) : View(ctx) {
    enum class Kind { SATA, RULER, COMB }

    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 13 * d }
    private val line = 0xFFFF7043.toInt()

    override fun onDraw(c: Canvas) {
        when (kind) {
            Kind.SATA -> sata(c)
            Kind.RULER -> ruler(c)
            Kind.COMB -> comb(c)
        }
    }

    private fun centerText(c: Canvas, s: String, x: Float, y: Float, color: Int = Color.WHITE, size: Float = 13f) {
        t.color = color; t.textSize = size * d
        c.drawText(s, x - t.measureText(s) / 2, y, t)
    }

    private fun sata(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val n = 7
        val pitch = minOf(w * 0.8f / n, 70 * d)
        val x0 = (w - pitch * (n - 1)) / 2
        p.color = 0xFF2B2B2B.toInt()
        c.drawRoundRect(RectF(x0 - pitch * 0.8f, h * 0.18f, x0 + pitch * (n - 1) + pitch * 0.8f, h * 0.78f), 8 * d, 8 * d, p)
        for (i in 0 until n) {
            val x = x0 + i * pitch
            p.color = 0xFFD4AF37.toInt()
            c.drawRect(x - pitch * 0.22f, h * 0.24f, x + pitch * 0.22f, h * 0.72f, p)
            centerText(c, "${i + 1}", x, h * 0.14f, Ui.TEXT_DIM, 12f)
            if (i < n - 1) centerText(c, "${i + 1}", x + pitch / 2, h * 0.38f, 0xFF64B5F6.toInt(), 11f)
        }
        // línea de calibración
        val y = h * 0.55f
        p.color = line; p.strokeWidth = 3 * d
        c.drawLine(x0, y, x0 + pitch * (n - 1), y, p)
        c.drawLine(x0, y - 9 * d, x0, y + 9 * d, p)
        c.drawLine(x0 + pitch * (n - 1), y - 9 * d, x0 + pitch * (n - 1), y + 9 * d, p)
        centerText(c, "Línea de la pata 1 a la 7 = 6 pasos (espacios, en azul) × 1,27 mm = 7,62 mm", w / 2, h * 0.94f, Color.WHITE, 13f)
    }

    private fun ruler(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val mm = minOf(w * 0.8f / 10, 60 * d)
        val x0 = (w - mm * 10) / 2
        p.color = 0xFFF5E6B8.toInt()
        c.drawRect(x0 - 10 * d, h * 0.15f, x0 + mm * 10 + 10 * d, h * 0.62f, p)
        p.color = Color.BLACK; p.strokeWidth = 1.5f * d
        for (i in 0..10) {
            val x = x0 + i * mm
            c.drawLine(x, h * 0.15f, x, h * (if (i % 5 == 0) 0.45f else 0.32f), p)
            if (i % 5 == 0) { t.color = Color.BLACK; t.textSize = 12 * d; c.drawText("$i", x - t.measureText("$i") / 2, h * 0.58f, t) }
        }
        val y = h * 0.76f
        p.color = line; p.strokeWidth = 3 * d
        c.drawLine(x0, y, x0 + mm * 5, y, p)
        c.drawLine(x0, y - 8 * d, x0, y + 8 * d, p)
        c.drawLine(x0 + mm * 5, y - 8 * d, x0 + mm * 5, y + 8 * d, p)
        centerText(c, "De 0 a 5: Medida real 5 mm, pasos 1", x0 + mm * 5 + (w - x0 - mm * 5) / 2, y + 5 * d, Color.WHITE, 13f)
    }

    private fun comb(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        val n = 8
        val pitch = minOf(w * 0.55f / n, 50 * d)
        val x0 = 40 * d
        fun row(yTop: Float, combPitch: Float, ok: Boolean, label: String) {
            for (i in 0 until n) {
                p.color = 0xFFC8C8C8.toInt()
                val x = x0 + i * pitch
                c.drawRect(x - pitch * 0.2f, yTop, x + pitch * 0.2f, yTop + h * 0.3f, p)
            }
            p.color = 0xFFFF4081.toInt(); p.strokeWidth = 2 * d
            for (i in 0 until n) {
                val x = x0 + i * combPitch
                c.drawLine(x, yTop - 6 * d, x, yTop + h * 0.3f + 6 * d, p)
            }
            t.color = if (ok) Ui.ACCENT else 0xFFFFB74D.toInt(); t.textSize = 14 * d
            c.drawText(label, x0 + pitch * n + 10 * d, yTop + h * 0.18f, t)
        }
        row(h * 0.08f, pitch * 0.8f, false, "✗ No coincide: probá otro paso")
        row(h * 0.58f, pitch, true, "✔ Coincide: ese es el paso de las patas")
    }
}
