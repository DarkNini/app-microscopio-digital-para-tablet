package ar.microscopio.app

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** Cálculos de referencia rápida para el banco de electrónica. */
object ElectronicsCalc {

    data class BandColor(val name: String, val argb: Int, val digit: Int?, val multiplierExp: Int?, val tolerance: String?, val tempCo: String?)

    val COLORS = listOf(
        BandColor("Negro",   0xFF000000.toInt(), 0, 0, null, "250 ppm"),
        BandColor("Marrón",  0xFF7B3F00.toInt(), 1, 1, "±1%", "100 ppm"),
        BandColor("Rojo",    0xFFE53935.toInt(), 2, 2, "±2%", "50 ppm"),
        BandColor("Naranja", 0xFFFB8C00.toInt(), 3, 3, "±0,05%", "15 ppm"),
        BandColor("Amarillo",0xFFFDD835.toInt(), 4, 4, "±0,02%", "25 ppm"),
        BandColor("Verde",   0xFF43A047.toInt(), 5, 5, "±0,5%", "20 ppm"),
        BandColor("Azul",    0xFF1E88E5.toInt(), 6, 6, "±0,25%", "10 ppm"),
        BandColor("Violeta", 0xFF8E24AA.toInt(), 7, 7, "±0,1%", "5 ppm"),
        BandColor("Gris",    0xFF9E9E9E.toInt(), 8, 8, "±0,01%", "1 ppm"),
        BandColor("Blanco",  0xFFFFFFFF.toInt(), 9, 9, null, null),
        BandColor("Dorado",  0xFFC9A227.toInt(), null, -1, "±5%", null),
        BandColor("Plateado",0xFFB0B0B0.toInt(), null, -2, "±10%", null),
        BandColor("Ninguno", 0x00000000, null, null, "±20%", null),
    )

    fun color(name: String) = COLORS.first { it.name == name }

    /** Valor en ohms para las bandas de dígitos y la de multiplicador. */
    fun resistorValue(digits: List<Int>, multiplierExp: Int): Double {
        var v = 0.0
        for (d in digits) v = v * 10 + d
        return v * 10.0.pow(multiplierExp)
    }

    /** Formatea ohms como 4K7 → "4,7 kΩ". */
    fun formatOhms(ohms: Double): String {
        val (v, suf) = when {
            ohms >= 1e9 -> ohms / 1e9 to "GΩ"
            ohms >= 1e6 -> ohms / 1e6 to "MΩ"
            ohms >= 1e3 -> ohms / 1e3 to "kΩ"
            else -> ohms to "Ω"
        }
        return trimNum(v) + " " + suf
    }

    fun formatFarads(f: Double): String {
        val (v, suf) = when {
            f >= 1e-3 -> f * 1e3 to "mF"
            f >= 1e-6 -> f * 1e6 to "µF"
            f >= 1e-9 -> f * 1e9 to "nF"
            else -> f * 1e12 to "pF"
        }
        return trimNum(v) + " " + suf
    }

    private fun trimNum(v: Double): String {
        val r = (v * 1000).roundToInt() / 1000.0
        val s = if (r == floor(r)) r.toLong().toString() else r.toString()
        return s.replace('.', ',')
    }

    /**
     * Convierte un valor en ohms a colores (4 bandas: 2 dígitos, o 5 bandas: 3 dígitos).
     * Devuelve los nombres de las bandas de dígitos + multiplicador, o null si no se puede.
     */
    fun ohmsToBands(ohms: Double, digitCount: Int): List<String>? {
        if (ohms <= 0) return null
        val exp = floor(log10(ohms)).toInt() - (digitCount - 1)
        val mantissa = (ohms / 10.0.pow(exp)).roundToInt()
        if (mantissa >= 10.0.pow(digitCount).toInt()) return ohmsToBands(mantissa * 10.0.pow(exp), digitCount)
        if (exp < -2 || exp > 9) return null
        // Verificar que no se pierda precisión
        if (abs(mantissa * 10.0.pow(exp) - ohms) / ohms > 0.001) return null
        val digits = mantissa.toString().padStart(digitCount, '0').map { it - '0' }
        val names = digits.map { d -> COLORS.first { it.digit == d }.name }
        val mult = COLORS.first { it.multiplierExp == exp }.name
        return names + mult
    }

    /** Parsea texto tipo "4k7", "4.7k", "220", "1M", "0R22", "R47" a ohms. */
    fun parseOhms(text: String): Double? {
        val t = text.trim().replace(',', '.').replace("Ω", "").replace("ohm", "", true).trim()
        if (t.isEmpty()) return null
        val m = Regex("^([0-9]*)([.rRkKmMgG]?)([0-9]*)([rRkKmMgG]?)$").find(t) ?: return null
        val (a, sep, b, suffix) = m.destructured
        fun mult(c: String) = when (c.lowercase()) { "k" -> 1e3; "m" -> 1e6; "g" -> 1e9; else -> 1.0 }
        return try {
            if (sep.isNotEmpty() && sep != ".") {
                if (suffix.isNotEmpty()) return null
                ("${a.ifEmpty { "0" }}.${b.ifEmpty { "0" }}").toDouble() * mult(sep)
            } else {
                val num = (a + sep + b).ifEmpty { return null }
                num.toDouble() * mult(suffix)
            }
        } catch (e: NumberFormatException) { null }
    }

    // ---- Códigos SMD de resistencias ----

    private val EIA96 = intArrayOf(
        100, 102, 105, 107, 110, 113, 115, 118, 121, 124, 127, 130, 133, 137, 140, 143,
        147, 150, 154, 158, 162, 165, 169, 174, 178, 182, 187, 191, 196, 200, 205, 210,
        215, 221, 226, 232, 237, 243, 249, 255, 261, 267, 274, 280, 287, 294, 301, 309,
        316, 324, 332, 340, 348, 357, 365, 374, 383, 392, 402, 412, 422, 432, 442, 453,
        464, 475, 487, 499, 511, 523, 536, 549, 562, 576, 590, 604, 619, 634, 649, 665,
        681, 698, 715, 732, 750, 768, 787, 806, 825, 845, 866, 887, 909, 931, 953, 976
    )
    private val EIA96_MULT = mapOf(
        'Z' to -3, 'Y' to -2, 'R' to -2, 'X' to -1, 'S' to -1, 'A' to 0, 'B' to 1, 'H' to 1,
        'C' to 2, 'D' to 3, 'E' to 4, 'F' to 5
    )

    /** Decodifica el código impreso en una resistencia SMD. Devuelve ohms y el sistema usado. */
    fun decodeSmdResistor(code: String): Pair<Double, String>? {
        val c = code.trim().uppercase().replace(',', '.')
        if (c.isEmpty()) return null
        // Cero ohm
        if (c == "0" || c == "00" || c == "000" || c == "0000") return 0.0 to "Puente (0 Ω)"
        // EIA-96: 2 dígitos + letra (la R final se toma como notación "47R" = 47 Ω, más común)
        Regex("^([0-9]{2})([ZYXSABHCDEF])$").find(c)?.let {
            val idx = it.groupValues[1].toInt()
            if (idx in 1..96) {
                val exp = EIA96_MULT[it.groupValues[2][0]] ?: return null
                return EIA96[idx - 1] * 10.0.pow(exp) to "EIA-96 (1%)"
            }
        }
        // Con R como coma: 4R7, R47, 0R22
        if (c.contains('R')) {
            Regex("^([0-9]*)R([0-9]*)$").find(c)?.let {
                val v = "${it.groupValues[1].ifEmpty { "0" }}.${it.groupValues[2].ifEmpty { "0" }}".toDouble()
                return v to "Notación R"
            }
            return null
        }
        // Con M (miliohms) p.ej. 1M5? En SMD 'M' suele ser miliohm en shunts: 5M0 = 5 mΩ
        Regex("^([0-9]*)M([0-9]*)$").find(c)?.let {
            val v = "${it.groupValues[1].ifEmpty { "0" }}.${it.groupValues[2].ifEmpty { "0" }}".toDouble()
            return v / 1000 to "Shunt (M = miliohm)"
        }
        if (Regex("^[0-9]{3}$").matches(c)) {
            return c.substring(0, 2).toInt() * 10.0.pow(c[2] - '0') to "3 dígitos (5%)"
        }
        if (Regex("^[0-9]{4}$").matches(c)) {
            return c.substring(0, 3).toInt() * 10.0.pow(c[3] - '0') to "4 dígitos (1%)"
        }
        return null
    }

    /** Decodifica códigos de capacitores cerámicos: "104" → 100 nF, "4n7", "2p2", "1u". */
    fun decodeCapacitor(code: String): Double? {
        val c = code.trim().lowercase().replace(',', '.').replace("µ", "u")
        if (c.isEmpty()) return null
        Regex("^([0-9]{2})([0-9])$").find(c)?.let {
            val exp = it.groupValues[2].toInt()
            val m = when (exp) { 8 -> -2; 9 -> -1; else -> exp }
            return it.groupValues[1].toInt() * 10.0.pow(m) * 1e-12
        }
        Regex("^([0-9]*)([pnum])([0-9]*)$").find(c)?.let {
            val mult = when (it.groupValues[2]) { "p" -> 1e-12; "n" -> 1e-9; "u" -> 1e-6; else -> 1e-3 }
            val v = "${it.groupValues[1].ifEmpty { "0" }}.${it.groupValues[3].ifEmpty { "0" }}".toDouble()
            return v * mult
        }
        Regex("^[0-9]+(\\.[0-9]+)?$").find(c)?.let {
            val v = c.toDouble()
            // Valores con coma suelen estar en µF ("0.1", "2.2"), enteros chicos en pF ("47")
            return if (c.contains('.')) v * 1e-6 else v * 1e-12
        }
        return null
    }

    /** Divisor resistivo: Vout. */
    fun divider(vin: Double, r1: Double, r2: Double) = vin * r2 / (r1 + r2)

    /** Resistencia para un LED. */
    fun ledResistor(vSupply: Double, vLed: Double, iMa: Double) = (vSupply - vLed) / (iMa / 1000.0)

    /** Valor E24 más cercano. */
    fun nearestE24(ohms: Double): Double {
        if (ohms <= 0) return 0.0
        val e24 = doubleArrayOf(1.0, 1.1, 1.2, 1.3, 1.5, 1.6, 1.8, 2.0, 2.2, 2.4, 2.7, 3.0, 3.3, 3.6, 3.9, 4.3, 4.7, 5.1, 5.6, 6.2, 6.8, 7.5, 8.2, 9.1, 10.0)
        val exp = floor(log10(ohms))
        val base = 10.0.pow(exp)
        val n = ohms / base
        val best = e24.minBy { abs(it - n) }
        return best * base
    }

    /** Medidas típicas de encapsulados (largo × ancho en mm). */
    val PACKAGES = listOf(
        Triple("01005", "0,4 × 0,2 mm", "Imperial 01005 / métrico 0402"),
        Triple("0201", "0,6 × 0,3 mm", "Métrico 0603"),
        Triple("0402", "1,0 × 0,5 mm", "Métrico 1005"),
        Triple("0603", "1,6 × 0,8 mm", "Métrico 1608"),
        Triple("0805", "2,0 × 1,25 mm", "Métrico 2012"),
        Triple("1206", "3,2 × 1,6 mm", "Métrico 3216"),
        Triple("1210", "3,2 × 2,5 mm", "Métrico 3225"),
        Triple("2010", "5,0 × 2,5 mm", "Métrico 5025"),
        Triple("2512", "6,3 × 3,2 mm", "Métrico 6332"),
        Triple("SOT-23", "2,9 × 1,3 mm", "Paso 0,95 mm"),
        Triple("SOD-123", "2,7 × 1,6 mm", "Diodos"),
        Triple("SOIC", "Paso 1,27 mm", "Cuerpo 3,9 / 7,5 mm"),
        Triple("TSSOP", "Paso 0,65 mm", "Cuerpo 4,4 mm"),
        Triple("MSOP", "Paso 0,5 / 0,65 mm", ""),
        Triple("SSOP", "Paso 0,635 / 0,65 mm", ""),
        Triple("QFP/LQFP", "Paso 0,4 / 0,5 / 0,8 mm", ""),
        Triple("QFN", "Paso 0,4 / 0,5 / 0,65 mm", "Pad térmico central"),
        Triple("BGA", "Paso 0,5 / 0,8 / 1,0 / 1,27 mm", ""),
        Triple("DIP", "Paso 2,54 mm (100 mil)", "Filas a 7,62 mm"),
        Triple("Header", "Paso 2,54 / 2,0 / 1,27 mm", ""),
    )
}
