package ar.microscopio.app

import android.Manifest
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class ScreensTest {
    private val out = File(System.getProperty("shots.dir") ?: "build/shots").apply { mkdirs() }

    private fun shot(a: Activity, name: String) {
        shadowOf(Looper.getMainLooper()).idle()
        val root = a.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1280, 800)
        val b = Bitmap.createBitmap(1280, 800, Bitmap.Config.ARGB_8888)
        root.draw(Canvas(b))
        File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /** Imagen falsa de una placa con un integrado SOIC: patas cada 1,27 mm a 40 px/mm. */
    private fun fakeBoard(w: Int, h: Int): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(0xFF1F5E2E.toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0xFF2B2B2B.toInt(); c.drawRect(420f, 220f, 860f, 500f, p)
        p.color = 0xFFC8C8C8.toInt()
        for (i in 0 until 8) {
            val x = 450f + i * 1.27f * 40
            c.drawRect(x, 160f, x + 24f, 220f, p); c.drawRect(x, 500f, x + 24f, 560f, p)
        }
        p.color = Color.WHITE; p.textSize = 30f; c.drawText("LM358", 560f, 370f, p)
        p.color = 0xFFB87333.toInt(); p.strokeWidth = 10f; c.drawLine(0f, 640f, 1280f, 600f, p)
        return b
    }

    private fun findByText(v: View, t: String): TextView? {
        if (v is TextView && v.text.toString() == t) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) findByText(v.getChildAt(i), t)?.let { return it }
        return null
    }

    private fun drag(v: View, x1: Float, y1: Float, x2: Float, y2: Float) {
        val t = 0L
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x1, y1, 0))
        for (k in 1..5) v.dispatchTouchEvent(MotionEvent.obtain(t, t + k * 10, MotionEvent.ACTION_MOVE, x1 + (x2 - x1) * k / 5, y1 + (y2 - y1) * k / 5, 0))
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 60, MotionEvent.ACTION_UP, x2, y2, 0))
    }

    private fun overlayOf(a: Activity): OverlayView {
        fun find(v: View): OverlayView? {
            if (v is OverlayView) return v
            if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
            return null
        }
        return find(a.window.decorView)!!
    }

    @Test fun mainScreens() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        val ctl = Robolectric.buildActivity(MainActivity::class.java).setup()
        val a = ctl.get()
        shot(a, "1_sin_microscopio")

        // Simular microscopio conectado mostrando una imagen 1280x720 congelada
        a.onStatus("Conectado", true)
        val ov = overlayOf(a)
        ov.setImageSize(1280, 720)
        ov.frozen = fakeBoard(1280, 720)
        shadowOf(Looper.getMainLooper()).idle()

        // Calibrar: 5 pasos SOIC = 6,35 mm = 254 px de imagen
        val prefs = Prefs(a)
        prefs.saveCalibrations(listOf(Calibration.from("Foco cerca", 40.0, 1280)))
        prefs.activeCalibration = "Foco cerca"
        // recargar calibraciones vía reflexión del método privado
        MainActivity::class.java.getDeclaredMethod("loadCalibrations").apply { isAccessible = true }.invoke(a)

        // Medir: herramienta distancia, arrastrar sobre la pantalla
        findByText(a.window.decorView, "↔\nDistancia")!!.performClick()
        val loc = IntArray(2); ov.getLocationInWindow(loc)
        // Mapear puntos de imagen a pantalla: la imagen ocupa el escenario con letterbox
        val s = minOf(ov.width / 1280f, ov.height / 720f)
        val ox = (ov.width - 1280 * s) / 2; val oy = (ov.height - 720 * s) / 2
        fun sx(x: Float) = ox + x * s
        fun sy(y: Float) = oy + y * s
        drag(ov, sx(462f), sy(150f), sx(462f + 5 * 1.27f * 40), sy(150f))
        findByText(a.window.decorView, "◯\nCírculo")!!.performClick()
        drag(ov, sx(640f), sy(360f), sx(700f), sy(360f))
        findByText(a.window.decorView, "▭\nRectáng.")!!.performClick()
        drag(ov, sx(420f), sy(220f), sx(860f), sy(500f))
        findByText(a.window.decorView, "∠\nÁngulo")!!.performClick()
        drag(ov, sx(200f), sy(620f), sx(500f), sy(610f))
        drag(ov, sx(200f), sy(500f), sx(200f), sy(500f))
        ov.showComb = true; ov.combCenter = Pt(608.0, 130.0); ov.combPitchMm = 1.27
        ov.showCross = true
        shot(a, "2_mediciones")
        println("MEDICIONES: " + ov.measurements.map { Geo.describe(it, ov.pxPerMm, ov.unit) })

        // Foto compuesta a resolución completa
        val composed = ov.compose(ov.frozen!!, true, "Placa de prueba")
        File(out, "3_foto_guardada.png").outputStream().use { composed.compress(Bitmap.CompressFormat.PNG, 100, it) }

        // Paneles
        findByText(a.window.decorView, "👁\nVista")!!.performClick()
        shot(a, "4_panel_vista")
        findByText(a.window.decorView, "🎛\nCámara")!!.performClick()
        shot(a, "5_panel_camara")

        // Zoom y rotación
        findByText(a.window.decorView, "🎛\nCámara")!!.performClick()
        ov.setZoomLevel(2.5f); ov.rotate90()
        shot(a, "6_zoom_rotado")
        ctl.pause().stop().destroy()
    }

    /** La vista de video debe medir exactamente la resolución de la cámara y entrar en pantalla con escala. */
    @Test fun textureMatchesCameraResolution() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        a.onStatus("Conectado", true)
        for ((w, h) in listOf(1920 to 1440, 640 to 480, 1280 to 720)) {
            a.onPreviewStarted(w, h)
            shot(a, "tex_${w}x$h")
            val ov = overlayOf(a)
            fun find(v: View): android.view.TextureView? {
                if (v is android.view.TextureView) return v
                if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
                return null
            }
            val tv = find(a.window.decorView)!!
            org.junit.Assert.assertEquals(w, tv.width)
            org.junit.Assert.assertEquals(h, tv.height)
            for (step in 0..2) {
                if (step == 1) ov.setZoomLevel(3f)
                if (step == 2) ov.rotate90()
                shadowOf(Looper.getMainLooper()).idle()
                // Las esquinas de la vista transformada deben coincidir con las de la imagen según el overlay
                val m = tv.matrix
                val pts = floatArrayOf(0f, 0f, w.toFloat(), h.toFloat())
                m.mapPoints(pts)
                val ox = tv.left.toFloat(); val oy = tv.top.toFloat()
                val im = android.graphics.Matrix()
                val f = OverlayView::class.java.getDeclaredField("m").apply { isAccessible = true }.get(ov) as android.graphics.Matrix
                im.set(f)
                val exp = floatArrayOf(0f, 0f, w.toFloat(), h.toFloat())
                im.mapPoints(exp)
                for (i in 0..3) org.junit.Assert.assertEquals("$w×$h paso $step coord $i", exp[i], pts[i] + (if (i % 2 == 0) ox else oy), 1.5f)
            }
            ov.resetView(); if (ov.rotationDeg != 0) repeat((360 - ov.rotationDeg) / 90) { ov.rotate90() }
        }
    }

    @Test fun toolsScreens() {
        val a = Robolectric.buildActivity(ToolsActivity::class.java).setup().get()
        shot(a, "7_herramientas_colores")
        findByText(a.window.decorView, "Código SMD\nresistencias")!!.performClick()
        shot(a, "8_herramientas_smd")
        findByText(a.window.decorView, "Calculadoras")!!.performClick()
        shot(a, "9_calculadoras")
        findByText(a.window.decorView, "Medidas de\nencapsulados")!!.performClick()
        shot(a, "10_encapsulados")
    }

    @Test fun helpScreens() {
        val a = Robolectric.buildActivity(HelpActivity::class.java,
            android.content.Intent().putExtra(HelpActivity.EXTRA_TAB, HelpActivity.TAB_CALIBRAR)).setup().get()
        // Pantalla alta para ver toda la sección de calibrar
        shadowOf(Looper.getMainLooper()).idle()
        val root = a.window.decorView
        for ((name, h) in listOf("12_ayuda_calibrar" to 800, "13_ayuda_calibrar_larga" to 3400)) {
            root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1280, h)
            fun sv(v: View): android.widget.ScrollView? {
                if (v is android.widget.ScrollView && v.getChildAt(0) is android.widget.LinearLayout && (v.getChildAt(0) as ViewGroup).childCount > 10) return v
                if (v is ViewGroup) for (i in 0 until v.childCount) sv(v.getChildAt(i))?.let { return it }
                return null
            }
            val content = sv(root)!!.getChildAt(0)
            val ch = if (h > 800) content.measuredHeight + 80 else h
            root.measure(View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(ch, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, 1280, ch)
            val b = Bitmap.createBitmap(1280, ch, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(b))
            File(out, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        findByText(a.window.decorView, "Peine de paso")!!.performClick()
        shot(a, "14_ayuda_peine")
        findByText(a.window.decorView, "Empezar")!!.performClick()
        shot(a, "15_ayuda_empezar")
    }

    @Test fun calibrationDialog() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        shadowOf(app).grantPermissions(Manifest.permission.CAMERA)
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        a.onCalibrationLine(379.6)
        shadowOf(Looper.getMainLooper()).idle()
        val dlg = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog()!!
        val win = dlg.window!!.decorView
        fun edits(v: View, out: MutableList<android.widget.EditText>) {
            if (v is android.widget.EditText) out += v
            if (v is ViewGroup) for (i in 0 until v.childCount) edits(v.getChildAt(i), out)
        }
        val e = mutableListOf<android.widget.EditText>(); edits(win, e)
        e[0].setText("1,27"); e[1].setText("6")
        shadowOf(Looper.getMainLooper()).idle()
        fun texts(v: View, out: MutableList<String>) {
            if (v is TextView) out += v.text.toString()
            if (v is ViewGroup) for (i in 0 until v.childCount) texts(v.getChildAt(i), out)
        }
        val t = mutableListOf<String>(); texts(win, t)
        val res = t.first { it.startsWith("La línea mide:") }
        println("RESULTADO: $res")
        org.junit.Assert.assertTrue(res, res.contains("6 pasos × 1,27 mm = 7,620 mm") && res.contains("49,8 px por mm"))
        win.measure(View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
        win.layout(0, 0, 900, win.measuredHeight)
        val b = Bitmap.createBitmap(900, win.measuredHeight, Bitmap.Config.ARGB_8888)
        win.draw(Canvas(b))
        File(out, "16_cuadro_calibrar.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun galleryScreen() {
        val a = Robolectric.buildActivity(GalleryActivity::class.java).setup().get()
        shot(a, "11_galeria")
    }
}
