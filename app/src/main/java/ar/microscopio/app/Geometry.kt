package ar.microscopio.app

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.pow

/** Punto en coordenadas de imagen (píxeles de la cámara). */
data class Pt(val x: Double, val y: Double) {
    fun dist(o: Pt) = hypot(x - o.x, y - o.y)
}

enum class Tool { NAVIGATE, LINE, ANGLE, CIRCLE, RECT, CALIBRATE, COMB, TEXT }

/**
 * Una medición guardada. Los puntos están en coordenadas de imagen, así el zoom digital
 * y la rotación de la vista no alteran los valores.
 */
data class Measurement(val type: Tool, val pts: MutableList<Pt>, var text: String = "") {
    val complete: Boolean
        get() = when (type) {
            Tool.ANGLE -> pts.size >= 3
            Tool.TEXT -> pts.size >= 1
            else -> pts.size >= 2
        }
}

/** Unidades de longitud que se muestran. */
enum class LengthUnit(val label: String) { MM("mm"), MIL("mil") }

object Geo {
    const val MM_PER_MIL = 0.0254

    /** Ángulo en grados en el vértice b formado por a-b-c (0..180). */
    fun angleDeg(a: Pt, b: Pt, c: Pt): Double {
        val a1 = atan2(a.y - b.y, a.x - b.x)
        val a2 = atan2(c.y - b.y, c.x - b.x)
        var d = Math.toDegrees(abs(a1 - a2))
        if (d > 180) d = 360 - d
        return d
    }

    /** Ángulo de una línea respecto a la horizontal, en grados (-90..90]. */
    fun lineAngleDeg(a: Pt, b: Pt): Double {
        var d = Math.toDegrees(atan2(-(b.y - a.y), b.x - a.x))
        if (d > 90) d -= 180
        if (d <= -90) d += 180
        return d
    }

    /** Convierte milímetros a texto legible en la unidad elegida. */
    fun formatLength(mm: Double, unit: LengthUnit): String = when (unit) {
        LengthUnit.MM -> when {
            mm < 1.0 -> "${fmt(mm * 1000, if (mm < 0.1) 1 else 0)} µm"
            mm < 10 -> "${fmt(mm, 3)} mm"
            else -> "${fmt(mm, 2)} mm"
        }
        LengthUnit.MIL -> {
            val mil = mm / MM_PER_MIL
            if (mil >= 1000) "${fmt(mil / 1000, 3)} in" else "${fmt(mil, 1)} mil"
        }
    }

    fun formatArea(mm2: Double, unit: LengthUnit): String = when (unit) {
        LengthUnit.MM -> when {
            mm2 < 0.01 -> "${fmt(mm2 * 1e6, 0)} µm²"
            mm2 < 1 -> "${fmt(mm2, 3)} mm²"
            else -> "${fmt(mm2, 2)} mm²"
        }
        LengthUnit.MIL -> "${fmt(mm2 / (MM_PER_MIL * MM_PER_MIL), 0)} mil²"
    }

    /** Para valores redondos (barra de escala): sin ceros de más. 5,000 mm → "5 mm". */
    fun formatRound(mm: Double, unit: LengthUnit): String {
        fun trim(v: Double): String {
            val s = String.format(java.util.Locale.US, "%.4f", v).trimEnd('0').trimEnd('.')
            return s.replace('.', ',')
        }
        return when (unit) {
            LengthUnit.MM -> if (mm < 1.0) "${trim(mm * 1000)} µm" else "${trim(mm)} mm"
            LengthUnit.MIL -> "${trim(mm / MM_PER_MIL)} mil"
        }
    }

    fun fmt(v: Double, decimals: Int): String {
        val s = String.format(java.util.Locale.US, "%.${decimals}f", v)
        return s.replace('.', ',')
    }

    /**
     * Elige un largo "redondo" (1, 2, 5 × 10^n mm) para la barra de escala, cercano al
     * objetivo. Devuelve milímetros.
     */
    fun niceScaleMm(targetMm: Double): Double {
        if (targetMm <= 0) return 1.0
        val exp = floor(log10(targetMm))
        val base = 10.0.pow(exp)
        val f = targetMm / base
        val nice = when {
            f < 1.5 -> 1.0
            f < 3.5 -> 2.0
            f < 7.5 -> 5.0
            else -> 10.0
        }
        return nice * base
    }

    /**
     * Calibración: a partir de una distancia medida en píxeles de imagen y su valor real
     * en mm, devuelve píxeles por mm.
     */
    fun pxPerMm(pixelDistance: Double, realMm: Double): Double {
        require(realMm > 0) { "La distancia real tiene que ser mayor a cero" }
        require(pixelDistance > 0) { "La línea de calibración no puede tener largo cero" }
        return pixelDistance / realMm
    }

    /** Describe una medición en texto, según la calibración (px por mm o null). */
    fun describe(m: Measurement, pxPerMm: Double?, unit: LengthUnit): String {
        fun len(px: Double) = if (pxPerMm != null) formatLength(px / pxPerMm, unit) else "${fmt(px, 0)} px"
        val p = m.pts
        return when (m.type) {
            Tool.LINE, Tool.CALIBRATE -> if (p.size < 2) "" else len(p[0].dist(p[1]))
            Tool.ANGLE -> if (p.size < 3) (if (p.size == 2) len(p[0].dist(p[1])) else "")
                          else "${fmt(angleDeg(p[0], p[1], p[2]), 1)}°"
            Tool.CIRCLE -> if (p.size < 2) "" else "Ø " + len(2 * p[0].dist(p[1]))
            Tool.RECT -> {
                if (p.size < 2) "" else {
                    val w = abs(p[1].x - p[0].x)
                    val h = abs(p[1].y - p[0].y)
                    val area = if (pxPerMm != null) "  ·  " + formatArea(w * h / (pxPerMm * pxPerMm), unit) else ""
                    "${len(w)} × ${len(h)}$area"
                }
            }
            Tool.TEXT -> m.text
            else -> ""
        }
    }
}

/** Una calibración guardada, independiente de la resolución elegida. */
data class Calibration(val name: String, val pxPerMmPerWidth: Double) {
    /** px por mm para una imagen de [imageWidth] píxeles de ancho. */
    fun pxPerMm(imageWidth: Int) = pxPerMmPerWidth * imageWidth

    companion object {
        fun from(name: String, pxPerMm: Double, imageWidth: Int) =
            Calibration(name, pxPerMm / imageWidth)
    }
}
