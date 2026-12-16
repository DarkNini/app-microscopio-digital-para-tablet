package ar.microscopio.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalcTest {
    private fun near(e: Double, a: Double?, tol: Double = 1e-9) = assertEquals(e, a!!, tol * maxOf(1.0, kotlin.math.abs(e)))

    @Test fun smdCodes() {
        near(10_000.0, ElectronicsCalc.decodeSmdResistor("103")?.first)
        near(4.7, ElectronicsCalc.decodeSmdResistor("4R7")?.first)
        near(0.47, ElectronicsCalc.decodeSmdResistor("R47")?.first)
        near(10_000.0, ElectronicsCalc.decodeSmdResistor("1002")?.first)
        near(10_000.0, ElectronicsCalc.decodeSmdResistor("01C")?.first)
        near(249.0, ElectronicsCalc.decodeSmdResistor("39A")?.first)
        near(47.0, ElectronicsCalc.decodeSmdResistor("47R")?.first)
        near(0.005,ElectronicsCalc.decodeSmdResistor("5M0")?.first)
        near(0.0, ElectronicsCalc.decodeSmdResistor("000")?.first)
        assertNull(ElectronicsCalc.decodeSmdResistor("abc"))
    }

    @Test fun capCodes() {
        near(100e-9, ElectronicsCalc.decodeCapacitor("104"), 1e-6)
        near(4.7e-9, ElectronicsCalc.decodeCapacitor("4n7"), 1e-6)
        near(2.2e-12, ElectronicsCalc.decodeCapacitor("2p2"), 1e-6)
        near(1e-6, ElectronicsCalc.decodeCapacitor("1u"), 1e-6)
        assertEquals("100 nF", ElectronicsCalc.formatFarads(ElectronicsCalc.decodeCapacitor("104")!!))
    }

    @Test fun bands() {
        assertEquals(listOf("Amarillo", "Violeta", "Rojo"), ElectronicsCalc.ohmsToBands(4700.0, 2))
        assertEquals(listOf("Marrón", "Negro", "Negro", "Rojo"), ElectronicsCalc.ohmsToBands(10_000.0, 3))
        assertEquals(listOf("Amarillo", "Violeta", "Dorado"), ElectronicsCalc.ohmsToBands(4.7, 2))
        near(4700.0, ElectronicsCalc.resistorValue(listOf(4, 7), 2))
        assertEquals("4,7 kΩ", ElectronicsCalc.formatOhms(4700.0))
    }

    @Test fun parse() {
        near(4700.0, ElectronicsCalc.parseOhms("4k7"))
        near(4700.0, ElectronicsCalc.parseOhms("4.7k"))
        near(220.0, ElectronicsCalc.parseOhms("220"))
        near(1e6, ElectronicsCalc.parseOhms("1M"))
        near(0.22, ElectronicsCalc.parseOhms("0R22"))
        near(150.0, ElectronicsCalc.ledResistor(5.0, 2.0, 20.0))
        near(4700.0, ElectronicsCalc.nearestE24(4650.0))
    }

    @Test fun geometry() {
        near(90.0, Geo.angleDeg(Pt(10.0, 0.0), Pt(0.0, 0.0), Pt(0.0, 10.0)))
        near(5.0, Geo.niceScaleMm(4.0))
        near(0.2, Geo.niceScaleMm(0.23))
        near(1.0, Geo.niceScaleMm(1.2))
        val cal = Calibration.from("x", Geo.pxPerMm(254.0, 2.54), 1280)
        near(100.0, cal.pxPerMm(1280))
        near(50.0, cal.pxPerMm(640))
        assertEquals("2,540 mm", Geo.formatLength(2.54, LengthUnit.MM))
        assertEquals("100,0 mil", Geo.formatLength(2.54, LengthUnit.MIL))
        assertEquals("350 µm", Geo.formatLength(0.35, LengthUnit.MM))
        val m = Measurement(Tool.LINE, mutableListOf(Pt(0.0, 0.0), Pt(100.0, 0.0)))
        assertEquals("1,000 mm", Geo.describe(m, 100.0, LengthUnit.MM))
        assertEquals("100 px", Geo.describe(m, null, LengthUnit.MM))
        assertEquals("5 mm", Geo.formatRound(5.0, LengthUnit.MM))
        assertEquals("200 µm", Geo.formatRound(0.2, LengthUnit.MM))
        assertEquals("77,00 mm²", Geo.formatArea(77.0, LengthUnit.MM))
    }
}
