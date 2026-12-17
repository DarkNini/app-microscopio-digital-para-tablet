package ar.microscopio.app

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Paint
import android.graphics.SurfaceTexture
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import ar.microscopio.app.Ui.dp
import com.herohan.uvcapp.VideoCapture
import java.util.concurrent.Executors

class MainActivity : Activity(), CameraController.Listener, OverlayView.Listener {

    private lateinit var prefs: Prefs
    private lateinit var camera: CameraController
    private lateinit var stage: FrameLayout
    private lateinit var texture: TextureView
    private lateinit var overlay: OverlayView
    private lateinit var statusCard: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var calibChip: TextView
    private lateinit var recLabel: TextView
    private lateinit var fpsChip: TextView
    private lateinit var sidePanel: ScrollView
    private lateinit var freezeBtn: TextView
    private lateinit var recBtn: TextView
    private val toolButtons = mutableMapOf<Tool, TextView>()
    private var panelShown: String? = null

    private var surface: Surface? = null
    private var connected = false
    private var calibrations = mutableListOf<Calibration>()
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var recStart = 0L
    private var permissionsAsked = false
    private var triedPreferredSize = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        prefs = Prefs(this)
        camera = CameraController(this)
        buildUi()
        loadCalibrations()
        hideSystemBars()
        tickFps()
    }

    // =====================================================================
    // Interfaz
    // =====================================================================

    private fun buildUi() {
        val root = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(row, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        row.addView(buildLeftBar(), LinearLayout.LayoutParams(dp(92), Ui.MATCH))

        stage = FrameLayout(this).apply { setBackgroundColor(Color.BLACK); clipChildren = true }
        texture = TextureView(this)
        texture.surfaceTextureListener = surfaceListener
        stage.addView(texture, FrameLayout.LayoutParams(1280, 720, Gravity.CENTER))
        overlay = OverlayView(this).also { it.listener = this }
        stage.addView(overlay, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        // Indicador de calibración (arriba a la izquierda)
        calibChip = Ui.chip(this, "Sin calibrar") { showPanel("vista") }
        stage.addView(calibChip, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.START).apply { setMargins(dp(8), dp(8), 0, 0) })

        fpsChip = TextView(this).apply {
            setTextColor(Ui.TEXT_DIM); textSize = 12f; visibility = View.GONE
            background = Ui.rounded(0xAA000000.toInt(), dp(8).toFloat())
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        stage.addView(fpsChip, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(10), dp(10)) })

        recLabel = TextView(this).apply {
            setTextColor(Color.WHITE); textSize = 16f; visibility = View.GONE
            background = Ui.rounded(0xCCB71C1C.toInt(), dp(8).toFloat())
            setPadding(dp(12), dp(6), dp(12), dp(6))
        }
        stage.addView(recLabel, FrameLayout.LayoutParams(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(14) })

        statusCard = buildStatusCard()
        stage.addView(statusCard, FrameLayout.LayoutParams(dp(460), Ui.WRAP, Gravity.CENTER))

        row.addView(stage, LinearLayout.LayoutParams(0, Ui.MATCH, 1f))
        row.addView(buildRightBar(), LinearLayout.LayoutParams(dp(100), Ui.MATCH))

        sidePanel = ScrollView(this).apply {
            setBackgroundColor(0xF21B1E22.toInt())
            visibility = View.GONE
            setPadding(dp(16), dp(8), dp(16), dp(16))
            isFillViewport = true
        }
        root.addView(sidePanel, FrameLayout.LayoutParams(dp(360), Ui.MATCH, Gravity.END).apply { rightMargin = dp(100) })
        setContentView(root)
        selectTool(Tool.NAVIGATE)
    }

    private fun barScroll(content: LinearLayout): ScrollView = ScrollView(this).apply {
        setBackgroundColor(Ui.PANEL)
        isVerticalScrollBarEnabled = false
        addView(content)
    }

    private fun addBarButton(col: LinearLayout, b: View, big: Boolean = false) {
        col.addView(b, LinearLayout.LayoutParams(Ui.MATCH, if (big) dp(84) else Ui.WRAP).apply { setMargins(dp(6), dp(4), dp(6), dp(4)) })
    }

    private fun buildLeftBar(): View {
        val col = Ui.vbox(this).apply { setPadding(0, dp(6), 0, dp(6)) }
        col.addView(Ui.label(this, "MEDIR", 11f, Ui.TEXT_DIM).apply { gravity = Gravity.CENTER })
        val tools = listOf(
            Tool.NAVIGATE to "✋\nMover",
            Tool.LINE to "↔\nDistancia",
            Tool.ANGLE to "∠\nÁngulo",
            Tool.CIRCLE to "◯\nCírculo",
            Tool.RECT to "▭\nRectáng.",
            Tool.TEXT to "✎\nNota",
            Tool.CALIBRATE to "📏\nCalibrar",
            Tool.COMB to "⫼\nPeine",
        )
        for ((t, lbl) in tools) {
            val b = Ui.button(this, lbl, 12f) { selectTool(t) }
            toolButtons[t] = b
            addBarButton(col, b)
        }
        col.addView(Ui.spacer(this, 6))
        addBarButton(col, Ui.button(this, "↶\nDeshacer", 12f) { overlay.undo() })
        addBarButton(col, Ui.button(this, "🗑\nBorrar", 12f) {
            if (overlay.measurements.isEmpty()) return@button
            AlertDialog.Builder(this).setMessage("¿Borrar todas las mediciones?")
                .setPositiveButton("Borrar") { _, _ -> overlay.clearAll() }
                .setNegativeButton("Cancelar", null).show()
        })
        return barScroll(col)
    }

    private fun buildRightBar(): View {
        val col = Ui.vbox(this).apply { setPadding(0, dp(6), 0, dp(6)) }
        val shot = Ui.button(this, "📷\nFOTO", 15f) { takePhoto() }.apply {
            background = Ui.rounded(Ui.ACCENT, dp(14).toFloat())
            setTextColor(Color.BLACK)
        }
        addBarButton(col, shot, big = true)
        recBtn = Ui.button(this, "⏺\nVideo", 12f) { toggleRecording() }
        addBarButton(col, recBtn)
        freezeBtn = Ui.button(this, "❄\nCongelar", 12f) { toggleFreeze() }
        addBarButton(col, freezeBtn)
        val zoomRow = Ui.hbox(this)
        zoomRow.addView(Ui.button(this, "−", 18f) { overlay.setZoomLevel(overlay.zoom / 1.5f) }, Ui.lp(0, Ui.WRAP, 1f, dp(2)))
        zoomRow.addView(Ui.button(this, "+", 18f) { overlay.setZoomLevel(overlay.zoom * 1.5f) }, Ui.lp(0, Ui.WRAP, 1f, dp(2)))
        col.addView(zoomRow, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP).apply { setMargins(dp(4), dp(2), dp(4), dp(2)) })
        addBarButton(col, Ui.button(this, "⟲\nRotar 90°", 12f) { overlay.rotate90() })
        addBarButton(col, Ui.button(this, "⇋\nEspejo", 12f) { it.isSelected = !it.isSelected; overlay.toggleMirror() })
        addBarButton(col, Ui.button(this, "⌂\nVista 1:1", 12f) { overlay.resetView() })
        col.addView(Ui.spacer(this, 6))
        addBarButton(col, Ui.button(this, "🎛\nCámara", 12f) { showPanel("camara") })
        addBarButton(col, Ui.button(this, "👁\nVista", 12f) { showPanel("vista") })
        addBarButton(col, Ui.button(this, "🖼\nGalería", 12f) {
            startActivityForResult(Intent(this, GalleryActivity::class.java), REQ_GALLERY)
        })
        addBarButton(col, Ui.button(this, "🧮\nHerram.", 12f) { startActivity(Intent(this, ToolsActivity::class.java)) })
        addBarButton(col, Ui.button(this, "❓\nAyuda", 12f) { startActivity(Intent(this, HelpActivity::class.java)) })
        return barScroll(col)
    }

    private fun buildStatusCard(): LinearLayout {
        val card = Ui.vbox(this).apply {
            background = Ui.rounded(0xEE1B1E22.toInt(), dp(16).toFloat())
            setPadding(dp(20), dp(18), dp(20), dp(18))
            gravity = Gravity.CENTER_HORIZONTAL
        }
        card.addView(Ui.label(this, "🔬  Microscopio Electrónica", 20f, Ui.ACCENT).apply { gravity = Gravity.CENTER })
        statusText = Ui.label(this, "Iniciando…", 15f).apply { gravity = Gravity.CENTER; setPadding(0, dp(10), 0, dp(14)) }
        card.addView(statusText)
        val btns = Ui.hbox(this)
        btns.addView(Ui.button(this, "Reconectar", 14f) { reconnect() }, Ui.lp(0, Ui.WRAP, 1f, dp(4)))
        btns.addView(Ui.button(this, "Ayuda", 14f) { showHelp() }, Ui.lp(0, Ui.WRAP, 1f, dp(4)))
        btns.addView(Ui.button(this, "Dispositivos USB", 14f) { showUsbDevices() }, Ui.lp(0, Ui.WRAP, 1.3f, dp(4)))
        card.addView(btns, LinearLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
        return card
    }

    private fun selectTool(t: Tool) {
        if (t == Tool.COMB && overlay.pxPerMm == null) {
            toast("Para usar el peine de paso primero calibrá (botón Calibrar).")
        }
        if (t == Tool.COMB) overlay.showComb = true
        overlay.tool = t
        toolButtons.forEach { (k, v) -> v.isSelected = k == t }
    }

    private fun hideSystemBars() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    // =====================================================================
    // Ciclo de vida y permisos
    // =====================================================================

    override fun onStart() {
        super.onStart()
        if (hasCameraPermission()) camera.start() else askPermissions()
    }

    override fun onStop() {
        if (camera.isRecording) stopRecording()
        camera.stop()
        super.onStop()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Se enchufó el microscopio con la app abierta
        if (intent?.action == "android.hardware.usb.action.USB_DEVICE_ATTACHED" && !connected) {
            main.postDelayed({ reconnect() }, 500)
        }
    }

    private fun hasCameraPermission() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun askPermissions() {
        if (permissionsAsked) {
            onStatus("La app necesita el permiso de Cámara para usar el microscopio USB. Activalo en Ajustes › Apps › Microscopio Electrónica › Permisos.", false)
            return
        }
        permissionsAsked = true
        val perms = mutableListOf(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT < 29) perms += Manifest.permission.WRITE_EXTERNAL_STORAGE
        if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.READ_MEDIA_IMAGES
        else perms += Manifest.permission.READ_EXTERNAL_STORAGE
        ActivityCompat.requestPermissions(this, perms.toTypedArray(), REQ_PERMS)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_PERMS) {
            if (hasCameraPermission()) camera.start()
            else onStatus("Sin permiso de Cámara Android no deja leer el microscopio USB. Tocá Reconectar para volver a pedirlo.", false)
        }
        if (requestCode == REQ_AUDIO) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startRecording()
            else { prefs.recordAudio = false; toast("Sin permiso de micrófono: se graba sin audio"); startRecording() }
        }
    }

    private fun reconnect() {
        if (!hasCameraPermission()) { permissionsAsked = false; askPermissions(); return }
        camera.stop()
        camera.start()
    }

    // =====================================================================
    // Cámara
    // =====================================================================

    /*
     * La TextureView mide siempre exactamente la resolución de la cámara (en píxeles) y se
     * achica/agranda en pantalla sólo con escala. Así su búfer coincide con el cuadro, el
     * zoom digital no pierde detalle y el tamaño no cambia al hacer zoom, mover o rotar.
     * Cuando sí cambia (otra resolución), se reconecta la superficie: si no, la librería
     * dibuja con el tamaño viejo y aparecen rectángulos de cuadros anteriores.
     */
    private val surfaceListener = object : TextureView.SurfaceTextureListener {
        override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
            surface = Surface(st)
            attachedKey = null
            syncSurface()
        }
        override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
            attachedKey = null
            syncSurface()
        }
        override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
            camera.setSurface(null)
            attachedKey = null
            surface?.release(); surface = null
            return true
        }
        override fun onSurfaceTextureUpdated(st: SurfaceTexture) { frames++ }
    }

    private var attachedKey: String? = null
    private var frames = 0
    private var lastFpsAt = 0L

    /** Conecta la superficie a la cámara sólo si la vista ya tiene el tamaño del cuadro. */
    private fun syncSurface() {
        val ps = camera.previewSize ?: return
        val s = surface ?: return
        if (!camera.isOpen) return
        if (texture.width != ps.width || texture.height != ps.height) return
        val key = "${ps.width}x${ps.height}@${System.identityHashCode(s)}"
        if (key == attachedKey) return
        attachedKey = key
        camera.setSurface(s)
    }

    private fun setTextureSize(w: Int, h: Int) {
        val lp = texture.layoutParams as FrameLayout.LayoutParams
        if (lp.width != w || lp.height != h) {
            lp.width = w; lp.height = h; lp.gravity = Gravity.CENTER
            texture.layoutParams = lp
        }
        texture.post { syncSurface() }
    }

    private var stallTicks = 0

    /**
     * Si la imagen en vivo deja de llegar (cuadros = 0 durante varios segundos) la app se
     * recupera sola: primero reconecta la superficie y, si sigue igual, reinicia la imagen
     * de la cámara. No actúa con la imagen congelada a propósito, grabando ni con la app en
     * segundo plano.
     */
    private fun watchdog(framesLastSecond: Int) {
        val live = connected && overlay.frozen == null && camera.isOpen && !camera.isRecording
        if (!live || framesLastSecond > 0) { stallTicks = 0; return }
        stallTicks++
        when (stallTicks) {
            3 -> { attachedKey = null; syncSurface() }
            6 -> {
                toast("La imagen se cortó, reconectando…")
                camera.previewSize?.let { camera.changeSize(it) }
            }
            12 -> { stallTicks = 5 } // vuelve a intentar el reinicio cada pocos segundos
        }
    }

    /** Muestra resolución y cuadros por segundo reales (sirve para diagnosticar el USB). */
    private fun tickFps() {
        val now = SystemClock.elapsedRealtime()
        if (lastFpsAt != 0L && connected) {
            val fps = frames * 1000.0 / (now - lastFpsAt)
            val ps = camera.previewSize
            fpsChip.text = if (ps != null) "${CameraController.describeSize(ps)} · ${Geo.fmt(fps, 0)} fps" else ""
            fpsChip.visibility = if (overlay.frozen == null && ps != null) View.VISIBLE else View.GONE
        } else fpsChip.visibility = View.GONE
        watchdog(frames)
        frames = 0
        lastFpsAt = now
        main.postDelayed({ tickFps() }, 1000)
    }

    override fun onStatus(text: String, connected: Boolean) {
        this.connected = connected
        statusText.text = text
        statusCard.visibility = if (connected) View.GONE else View.VISIBLE
    }

    override fun onPreviewStarted(width: Int, height: Int) {
        overlay.setImageSize(width, height)
        applyActiveCalibration()
        attachedKey = null
        setTextureSize(width, height)
        // Red eléctrica 50 Hz por defecto, evita el parpadeo con luz artificial
        try { camera.control()?.let { if (it.isPowerlineFrequencyEnable) it.setPowerlineFrequency(prefs.powerline) } } catch (_: Exception) {}
        // Resolución: la que eligió el usuario o, si no, la recomendada (MJPEG).
        // Se intenta una sola vez por conexión para no entrar en un ciclo si la cámara no acepta.
        if (!triedPreferredSize) {
            triedPreferredSize = true
            val cur = camera.previewSize
            val sizes = camera.supportedSizes()
            val pref = prefs.preferredSize?.let { p -> sizes.firstOrNull { CameraController.sizeKey(it) == p } }
            val target = pref ?: if (cur != null && cur.type != CameraController.MJPEG) camera.recommendedSize() else null
            if (cur != null && target != null && CameraController.sizeKey(target) != CameraController.sizeKey(cur)) {
                main.post { camera.changeSize(target) }
            }
        }
    }

    override fun onCameraClosed() {
        triedPreferredSize = false
        attachedKey = null
        if (camera.isRecording) stopRecording()
    }

    override fun onTransform(baseW: Int, baseH: Int, scaleX: Float, scaleY: Float, rotation: Float, tx: Float, ty: Float) {
        // La vista mide imgW×imgH píxeles; se lleva al tamaño en pantalla con escala.
        val w = overlay.imgW; val h = overlay.imgH
        val lp = texture.layoutParams as FrameLayout.LayoutParams
        if (lp.width != w || lp.height != h) setTextureSize(w, h)
        val k = baseW.toFloat() / w
        texture.pivotX = w / 2f
        texture.pivotY = h / 2f
        texture.scaleX = scaleX * k
        texture.scaleY = scaleY * k
        texture.rotation = rotation
        texture.translationX = tx
        texture.translationY = ty
    }

    private fun currentFrame(): Bitmap? {
        overlay.frozen?.let { return it }
        if (!connected) return null
        return try { texture.getBitmap(overlay.imgW, overlay.imgH) } catch (_: Exception) { null }
    }

    private fun toggleFreeze() {
        if (overlay.frozen != null) {
            overlay.frozen = null
            texture.visibility = View.VISIBLE
            freezeBtn.isSelected = false
            freezeBtn.text = "❄\nCongelar"
        } else {
            val b = currentFrame() ?: run { toast("No hay imagen para congelar"); return }
            overlay.frozen = b
            texture.visibility = View.INVISIBLE
            freezeBtn.isSelected = true
            freezeBtn.text = "▶\nEn vivo"
        }
    }

    private fun takePhoto() {
        val frame = currentFrame() ?: run { toast("No hay imagen del microscopio"); return }
        flash()
        val annotate = overlay.hasAnnotations
        val title = prefs.title
        val saveClean = prefs.saveClean
        val composed = overlay.compose(frame, annotate, title)
        val clean = if (annotate && saveClean) overlay.compose(frame, false, null) else null
        io.execute {
            try {
                val base = MediaSaver.timestampName("micro", title)
                MediaSaver.saveJpeg(this, composed, base)
                clean?.let { MediaSaver.saveJpeg(this, it, base + "_original") }
                runOnUiThread { toast(if (clean != null) "Foto guardada (con mediciones y original)" else "Foto guardada en Galería › Microscopio") }
            } catch (e: Exception) {
                runOnUiThread { toast("Error al guardar: ${e.message}") }
            }
        }
    }

    private fun flash() {
        val v = View(this).apply { setBackgroundColor(Color.WHITE); alpha = 0.7f }
        stage.addView(v, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        v.animate().alpha(0f).setDuration(250).withEndAction { stage.removeView(v) }.start()
    }

    private fun toggleRecording() {
        if (camera.isRecording) stopRecording() else {
            if (!connected) { toast("Conectá el microscopio primero"); return }
            if (prefs.recordAudio && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), REQ_AUDIO)
                return
            }
            startRecording()
        }
    }

    private fun startRecording() {
        try {
            val opts = MediaSaver.videoOptions(this, MediaSaver.timestampName("video", prefs.title))
            camera.startRecording(opts, prefs.recordAudio, object : VideoCapture.OnVideoCaptureCallback {
                override fun onStart() {
                    runOnUiThread {
                        recStart = SystemClock.elapsedRealtime()
                        recBtn.isSelected = true
                        recBtn.text = "⏹\nDetener"
                        recLabel.visibility = View.VISIBLE
                        tickRec()
                    }
                }
                override fun onVideoSaved(results: VideoCapture.OutputFileResults) {
                    runOnUiThread { toast("Video guardado en Galería › Microscopio") }
                }
                override fun onError(code: Int, message: String, cause: Throwable?) {
                    runOnUiThread { toast("Error de video: $message"); recordingUiOff() }
                }
            })
        } catch (e: Exception) {
            toast("No se pudo grabar: ${e.message}")
        }
    }

    private fun stopRecording() {
        camera.stopRecording()
        recordingUiOff()
    }

    private fun recordingUiOff() {
        recBtn.isSelected = false
        recBtn.text = "⏺\nVideo"
        recLabel.visibility = View.GONE
    }

    private fun tickRec() {
        if (recLabel.visibility != View.VISIBLE) return
        val s = (SystemClock.elapsedRealtime() - recStart) / 1000
        recLabel.text = "●  REC  %02d:%02d".format(s / 60, s % 60)
        main.postDelayed({ tickRec() }, 500)
    }

    // =====================================================================
    // Mediciones y calibración
    // =====================================================================

    override fun onMeasurementsChanged() {}

    override fun onTextRequested(at: Pt) {
        val input = Ui.input(this, "Ej: soldadura fría, C12, pista cortada…")
        AlertDialog.Builder(this).setTitle("Agregar nota").setView(wrap(input))
            .setPositiveButton("Agregar") { _, _ -> overlay.addText(at, input.text.toString()) }
            .setNegativeButton("Cancelar", null).show()
    }

    override fun onCalibrationLine(pixelLength: Double) {
        val box = Ui.vbox(this).apply { setPadding(dp(20), dp(8), dp(20), dp(8)) }
        val top = Ui.hbox(this)
        top.addView(Ui.label(this, "La línea mide ${Geo.fmt(pixelLength, 1)} px. ¿Cuánto mide en la realidad?", 14f, Ui.TEXT_DIM), Ui.lp(0, Ui.WRAP, 1f))
        top.addView(Ui.button(this, "❓ ¿Cómo calibro?", 13f) {
            startActivity(Intent(this, HelpActivity::class.java).putExtra(HelpActivity.EXTRA_TAB, HelpActivity.TAB_CALIBRAR))
        }, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(2)))
        box.addView(top)
        fun fieldTitle(t: String) = Ui.label(this, t, 13f, Ui.ACCENT).apply { setPadding(0, dp(10), 0, 0) }
        val value = Ui.input(this, "Ej: 1,27", numeric = true)
        val steps = Ui.input(this, "1", numeric = true, initial = "1")
        var unitSel = "mm"
        val result = Ui.label(this, "", 15f, Ui.ACCENT).apply { setPadding(0, dp(10), 0, dp(2)) }
        fun update() {
            val v = Ui.parseNumber(value.text.toString())
            val n = Ui.parseNumber(steps.text.toString())?.takeIf { it > 0 } ?: 1.0
            result.text = if (v == null || v <= 0) "Escribí la medida real para ver el resultado." else {
                val mm = when (unitSel) { "µm" -> v / 1000; "mil" -> v * Geo.MM_PER_MIL; else -> v } * n
                val nTxt = if (n == 1.0) "" else "${Geo.fmt(n, if (n % 1.0 == 0.0) 0 else 2)} pasos × ${Geo.fmt(v, 3).trimEnd('0').trimEnd(',')} $unitSel = "
                "La línea mide: $nTxt${Geo.formatLength(mm, LengthUnit.MM)}  →  ${Geo.fmt(pixelLength / mm, 1)} px por mm"
            }
        }
        val unitChips = mutableListOf<View>()
        listOf("mm", "µm", "mil").forEach { u ->
            unitChips += Ui.chip(this, u, u == "mm") { unitSel = u; Ui.selectOnly(unitChips, it); update() }
        }
        box.addView(fieldTitle("1. Medida real (si mediste varias patas: la distancia entre DOS patas vecinas)"))
        box.addView(value, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(4)))
        box.addView(Ui.flow(this, unitChips, 3))
        box.addView(Ui.label(this, "Referencias rápidas (mm):", 13f, Ui.TEXT_DIM))
        val refs = listOf("2,54" to "DIP/header", "1,27" to "SOIC/SATA", "0,65" to "TSSOP", "0,5" to "QFP", "1,0" to "regla 1 mm", "2,0" to "0805 largo", "1,6" to "0603 largo", "3,2" to "1206 largo")
        box.addView(Ui.flow(this, refs.map { (v, n) ->
            Ui.chip(this, "$v\n$n") { value.setText(v); unitSel = "mm"; Ui.selectOnly(unitChips, unitChips[0]); update() }.apply { textSize = 11f }
        }, 4))
        box.addView(fieldTitle("2. Cantidad de pasos: los ESPACIOS entre la primera y la última pata (de la 1 a la 7 son 6). Si mediste una sola cosa, dejá 1."))
        box.addView(steps, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(4)))
        box.addView(result)
        box.addView(fieldTitle("3. Nombre (para acordarte de la altura del microscopio)"))
        val name = Ui.input(this, "Ej: Foco cerca, Aumento alto", initial = "Calibración ${calibrations.size + 1}")
        box.addView(name, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(4)))
        val watcher = object : android.text.TextWatcher {
            override fun afterTextChanged(e: android.text.Editable?) = update()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        value.addTextChangedListener(watcher)
        steps.addTextChangedListener(watcher)
        update()

        AlertDialog.Builder(this).setTitle("Calibrar escala").setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Guardar") { _, _ ->
                val v = Ui.parseNumber(value.text.toString())
                val n = Ui.parseNumber(steps.text.toString())?.takeIf { it > 0 } ?: 1.0
                if (v == null || v <= 0) { toast("Medida inválida"); return@setPositiveButton }
                val mm = when (unitSel) { "µm" -> v / 1000; "mil" -> v * Geo.MM_PER_MIL; else -> v } * n
                val ppm = Geo.pxPerMm(pixelLength, mm)
                val nm = name.text.toString().ifBlank { "Calibración ${calibrations.size + 1}" }
                calibrations.removeAll { it.name == nm }
                calibrations.add(Calibration.from(nm, ppm, overlay.imgW))
                prefs.saveCalibrations(calibrations)
                prefs.activeCalibration = nm
                applyActiveCalibration()
                overlay.removeCalibrationLine()
                selectTool(Tool.LINE)
                toast("Calibrado: ${Geo.fmt(ppm, 1)} px/mm. Ya podés medir.")
            }
            .setNegativeButton("Cancelar") { _, _ -> overlay.removeCalibrationLine() }
            .show()
    }

    private fun loadCalibrations() {
        calibrations = prefs.calibrations()
        overlay.unit = prefs.unit
        overlay.showScaleBar = prefs.showScaleBar
        overlay.gridMm = prefs.gridMm.toDouble()
        overlay.combPitchMm = prefs.combPitch.toDouble()
        applyActiveCalibration()
    }

    private fun applyActiveCalibration() {
        val cal = calibrations.firstOrNull { it.name == prefs.activeCalibration }
        overlay.pxPerMm = cal?.pxPerMm(overlay.imgW)
        overlay.calibrationName = cal?.name
        calibChip.text = if (cal != null) "📏 ${cal.name}" else "📏 Sin calibrar"
        calibChip.isSelected = cal != null
    }

    // =====================================================================
    // Paneles laterales
    // =====================================================================

    private fun showPanel(which: String) {
        if (panelShown == which) { sidePanel.visibility = View.GONE; panelShown = null; return }
        panelShown = which
        sidePanel.removeAllViews()
        val content = Ui.vbox(this)
        val header = Ui.hbox(this)
        header.addView(Ui.label(this, if (which == "camara") "Ajustes de cámara" else "Vista y medición", 18f), Ui.lp(0, Ui.WRAP, 1f))
        header.addView(Ui.button(this, "✕", 16f) { sidePanel.visibility = View.GONE; panelShown = null }, Ui.lp(dp(48), dp(44)))
        content.addView(header)
        if (which == "camara") buildCameraPanel(content) else buildViewPanel(content)
        sidePanel.addView(content)
        sidePanel.visibility = View.VISIBLE
    }

    private fun buildCameraPanel(c: LinearLayout) {
        val ctl = camera.control()
        if (!connected || ctl == null) {
            c.addView(Ui.label(this, "Conectá el microscopio para ver sus ajustes.", 14f, Ui.TEXT_DIM))
            return
        }
        camera.device?.let { c.addView(Ui.label(this, CameraController.describe(it), 12f, Ui.TEXT_DIM)) }

        // Resolución
        val sizes = camera.supportedSizes()
        if (sizes.isNotEmpty()) {
            c.addView(Ui.title(this, "Resolución"))
            val cur = camera.previewSize
            val chips = mutableListOf<View>()
            sizes.forEach { s ->
                val warn = if (s.type == CameraController.YUYV) " ⚠" else ""
                val label = "${s.width}×${s.height}\n${CameraController.formatName(s.type)}$warn · ${s.fps} fps"
                chips += Ui.chip(this, label, cur != null && CameraController.sizeKey(cur) == CameraController.sizeKey(s)) {
                    Ui.selectOnly(chips, it)
                    prefs.preferredSize = CameraController.sizeKey(s)
                    camera.changeSize(s)
                }.apply { textSize = 11f }
            }
            c.addView(Ui.flow(this, chips, 3))
            c.addView(Ui.label(this, "Usá MJPEG: es comprimido, usa poco USB y descarta los cuadros dañados. " +
                "YUYV (⚠) va sin comprimir: si ves cortes o franjas rosas/verdes, es por eso; bajá la resolución o pasá a MJPEG.", 12f, Ui.TEXT_DIM))
            c.addView(Ui.button(this, "Datos técnicos del microscopio", 13f) { showCameraInfo() }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        }

        c.addView(Ui.title(this, "Imagen"))
        fun sl(name: String, enabled: Boolean, get: () -> Int, set: (Int) -> Unit) {
            if (!enabled) return
            val v = try { get() } catch (_: Exception) { 50 }
            c.addView(Ui.slider(this, name, v) { p -> try { set(p) } catch (_: Exception) {} })
        }
        sl("Brillo", safe { ctl.isBrightnessEnable }, { ctl.brightnessPercent }, { ctl.brightnessPercent = it })
        sl("Contraste", safe { ctl.isContrastEnable }, { ctl.contrastPercent }, { ctl.contrastPercent = it })
        sl("Nitidez", safe { ctl.isSharpnessEnable }, { ctl.sharpnessPercent }, { ctl.sharpnessPercent = it })
        sl("Saturación", safe { ctl.isSaturationEnable }, { ctl.saturationPercent }, { ctl.saturationPercent = it })
        sl("Gamma", safe { ctl.isGammaEnable }, { ctl.gammaPercent }, { ctl.gammaPercent = it })
        sl("Ganancia", safe { ctl.isGainEnable }, { ctl.gainPercent }, { ctl.gainPercent = it })
        sl("Tono", safe { ctl.isHueEnable }, { ctl.huePercent }, { ctl.huePercent = it })

        if (safe { ctl.isWhiteBalanceEnable } || safe { ctl.isWhiteBalanceAutoEnable }) {
            c.addView(Ui.title(this, "Balance de blancos"))
            if (safe { ctl.isWhiteBalanceAutoEnable }) {
                c.addView(Ui.toggle(this, "Automático", safe { ctl.whiteBalanceAuto }) { on -> try { ctl.whiteBalanceAuto = on } catch (_: Exception) {} })
            }
            sl("Temperatura", safe { ctl.isWhiteBalanceEnable }, { ctl.whiteBalancePercent }, { try { ctl.whiteBalanceAuto = false } catch (_: Exception) {}; ctl.whiteBalancePercent = it })
        }

        if (safe { ctl.isExposureTimeAbsoluteEnable } || safe { ctl.isAutoExposureModeEnable }) {
            c.addView(Ui.title(this, "Exposición"))
            if (safe { ctl.isAutoExposureModeEnable }) {
                c.addView(Ui.toggle(this, "Automática", safe { ctl.isExposureTimeAuto }) { on -> try { ctl.setExposureTimeAuto(on) } catch (_: Exception) {} })
            }
            if (safe { ctl.isExposureTimeAbsoluteEnable }) {
                val lim = try { ctl.updateExposureTimeAbsoluteLimit() } catch (_: Exception) { null }
                if (lim != null && lim.size >= 2 && lim[1] > lim[0]) {
                    val (mn, mx) = lim[0] to lim[1]
                    val cur = try { ((ctl.exposureTimeAbsolute - mn) * 100.0 / (mx - mn)).toInt() } catch (_: Exception) { 50 }
                    c.addView(Ui.slider(this, "Tiempo de exposición", cur) { p ->
                        try { ctl.setExposureTimeAuto(false); ctl.exposureTimeAbsolute = mn + ((mx - mn) * p / 100.0).toInt() } catch (_: Exception) {}
                    })
                }
            }
            c.addView(Ui.label(this, "Con el aro de LEDs fuerte, bajá la exposición para ver mejor las soldaduras.", 12f, Ui.TEXT_DIM))
        }

        if (safe { ctl.isFocusAbsoluteEnable } || safe { ctl.isFocusAutoEnable }) {
            c.addView(Ui.title(this, "Enfoque"))
            if (safe { ctl.isFocusAutoEnable }) c.addView(Ui.toggle(this, "Autofoco", safe { ctl.focusAuto }) { on -> try { ctl.focusAuto = on } catch (_: Exception) {} })
            sl("Foco", safe { ctl.isFocusAbsoluteEnable }, { ctl.focusAbsolutePercent }, { try { ctl.focusAuto = false } catch (_: Exception) {}; ctl.focusAbsolutePercent = it })
        }

        if (safe { ctl.isPowerlineFrequencyEnable }) {
            c.addView(Ui.title(this, "Antiparpadeo (red eléctrica)"))
            val chips = mutableListOf<View>()
            listOf(1 to "50 Hz (Arg.)", 2 to "60 Hz", 0 to "Apagado").forEach { (v, n) ->
                chips += Ui.chip(this, n, prefs.powerline == v) {
                    Ui.selectOnly(chips, it); prefs.powerline = v
                    try { ctl.setPowerlineFrequency(v) } catch (_: Exception) {}
                }.apply { textSize = 12f }
            }
            c.addView(Ui.flow(this, chips, 3))
        }

        c.addView(Ui.spacer(this, 12))
        c.addView(Ui.button(this, "Restaurar valores de fábrica", 14f) {
            listOf<() -> Unit>(
                { ctl.resetBrightness() }, { ctl.resetContrast() }, { ctl.resetSharpness() }, { ctl.resetSaturation() },
                { ctl.resetGamma() }, { ctl.resetGain() }, { ctl.resetHue() }, { ctl.resetWhiteBalanceAuto() },
                { ctl.resetWhiteBalance() }, { ctl.resetAutoExposureMode() }, { ctl.resetFocusAuto() },
            ).forEach { try { it() } catch (_: Exception) {} }
            showPanel("camara"); showPanel("camara")
        })
    }

    /** Muestra formatos y resoluciones que informa el microscopio (para diagnosticar). */
    private fun showCameraInfo() {
        val cur = camera.previewSize
        val text = buildString {
            camera.device?.let { append(CameraController.describe(it)).append("\n\n") }
            append("Ahora: ").append(cur?.let { CameraController.describeSize(it) + " · " + it.fps + " fps" } ?: "—").append("\n")
            append("Recomendada: ").append(camera.recommendedSize()?.let { CameraController.describeSize(it) } ?: "—").append("\n\n")
            append("Ofrece:\n")
            camera.supportedSizes().forEach { s ->
                append("• ").append(CameraController.describeSize(s))
                val fl = s.fpsList?.takeIf { it.isNotEmpty() }?.joinToString("/") ?: s.fps.toString()
                append("  (").append(fl).append(" fps)\n")
            }
        }
        AlertDialog.Builder(this).setTitle("Datos técnicos").setMessage(text)
            .setPositiveButton("OK", null).show()
    }

    private fun safe(f: () -> Boolean): Boolean = try { f() } catch (_: Exception) { false }

    private fun buildViewPanel(c: LinearLayout) {
        // ---- Calibración ----
        c.addView(Ui.title(this, "Calibración (escala)"))
        c.addView(Ui.label(this, "Cada vez que cambies el foco/altura del microscopio cambia la escala. Guardá una calibración por cada posición que uses.", 12f, Ui.TEXT_DIM))
        val calChips = mutableListOf<View>()
        calibrations.forEach { cal ->
            val chip = Ui.chip(this, cal.name, cal.name == prefs.activeCalibration) {
                Ui.selectOnly(calChips, it); prefs.activeCalibration = cal.name; applyActiveCalibration()
            }
            chip.setOnLongClickListener {
                AlertDialog.Builder(this).setMessage("¿Borrar la calibración \"${cal.name}\"?")
                    .setPositiveButton("Borrar") { _, _ ->
                        calibrations.remove(cal); prefs.saveCalibrations(calibrations)
                        if (prefs.activeCalibration == cal.name) prefs.activeCalibration = null
                        applyActiveCalibration(); showPanel("vista"); showPanel("vista")
                    }.setNegativeButton("Cancelar", null).show()
                true
            }
            calChips += chip
        }
        calChips += Ui.chip(this, "Sin calibrar", prefs.activeCalibration == null || calibrations.none { it.name == prefs.activeCalibration }) {
            Ui.selectOnly(calChips, it); prefs.activeCalibration = null; applyActiveCalibration()
        }
        c.addView(Ui.flow(this, calChips, 2))
        c.addView(Ui.button(this, "📏  Nueva calibración", 14f) { showPanel("vista"); selectTool(Tool.CALIBRATE) }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        if (calibrations.isNotEmpty()) c.addView(Ui.label(this, "Mantené apretada una calibración para borrarla.", 11f, Ui.TEXT_DIM))

        c.addView(Ui.title(this, "Unidad"))
        val unitChips = mutableListOf<View>()
        LengthUnit.values().forEach { u ->
            unitChips += Ui.chip(this, if (u == LengthUnit.MM) "Milímetros (mm / µm)" else "Milésimas (mil)", overlay.unit == u) {
                Ui.selectOnly(unitChips, it); overlay.unit = u; prefs.unit = u
            }.apply { textSize = 12f }
        }
        c.addView(Ui.flow(this, unitChips, 2))

        // ---- Filtros ----
        c.addView(Ui.title(this, "Filtro de imagen"))
        val fChips = mutableListOf<View>()
        ImageFilter.values().forEach { f ->
            fChips += Ui.chip(this, f.label, overlay.filter == f) { Ui.selectOnly(fChips, it); setFilter(f) }.apply { textSize = 12f }
        }
        c.addView(Ui.flow(this, fChips, 3))
        c.addView(Ui.label(this, "\"Canal verde\" y \"Alto contraste\" ayudan a ver pistas, puentes de estaño y fisuras.", 12f, Ui.TEXT_DIM))

        // ---- Superposiciones ----
        c.addView(Ui.title(this, "Guías en pantalla"))
        c.addView(Ui.toggle(this, "Barra de escala", overlay.showScaleBar) { overlay.showScaleBar = it; prefs.showScaleBar = it }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        c.addView(Ui.toggle(this, "Cruz central con marcas cada 0,5 mm", overlay.showCross) { overlay.showCross = it }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        c.addView(Ui.toggle(this, "Grilla", overlay.showGrid) { overlay.showGrid = it }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        val gChips = mutableListOf<View>()
        listOf(0.1, 0.25, 0.5, 1.0, 1.27, 2.54).forEach { g ->
            gChips += Ui.chip(this, Geo.fmt(g, if (g < 1 || g != g.toInt().toDouble()) 2 else 0), overlay.gridMm == g) {
                Ui.selectOnly(gChips, it); overlay.gridMm = g; prefs.gridMm = g.toFloat()
            }.apply { textSize = 12f }
        }
        c.addView(Ui.label(this, "Separación de la grilla (mm, si está calibrado):", 12f, Ui.TEXT_DIM))
        c.addView(Ui.flow(this, gChips, 6))

        c.addView(Ui.toggle(this, "Peine de paso (patas de integrados)", overlay.showComb) { overlay.showComb = it }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        val pChips = mutableListOf<View>()
        listOf(0.4, 0.5, 0.65, 0.8, 0.95, 1.0, 1.27, 2.0, 2.54).forEach { p ->
            pChips += Ui.chip(this, Geo.fmt(p, 2), overlay.combPitchMm == p) {
                Ui.selectOnly(pChips, it); overlay.combPitchMm = p; prefs.combPitch = p.toFloat()
            }.apply { textSize = 12f }
        }
        c.addView(Ui.label(this, "Paso del peine (mm):", 12f, Ui.TEXT_DIM))
        c.addView(Ui.flow(this, pChips, 5))
        val combRow = Ui.hbox(this)
        val cnt = Ui.label(this, "${overlay.combCount} patas", 13f).apply { gravity = Gravity.CENTER }
        combRow.addView(Ui.button(this, "−", 16f) { overlay.combCount = (overlay.combCount - 1).coerceAtLeast(2); cnt.text = "${overlay.combCount} patas" }, Ui.lp(0, Ui.WRAP, 1f, dp(2)))
        combRow.addView(cnt, Ui.lp(0, Ui.WRAP, 1.4f))
        combRow.addView(Ui.button(this, "+", 16f) { overlay.combCount = (overlay.combCount + 1).coerceAtMost(64); cnt.text = "${overlay.combCount} patas" }, Ui.lp(0, Ui.WRAP, 1f, dp(2)))
        combRow.addView(Ui.button(this, "↺1°", 13f) { overlay.rotateComb(-1.0) }, Ui.lp(0, Ui.WRAP, 1f, dp(2)))
        combRow.addView(Ui.button(this, "↻1°", 13f) { overlay.rotateComb(1.0) }, Ui.lp(0, Ui.WRAP, 1f, dp(2)))
        combRow.addView(Ui.button(this, "90°", 13f) { overlay.rotateComb(90.0) }, Ui.lp(0, Ui.WRAP, 1f, dp(2)))
        c.addView(combRow)
        c.addView(Ui.label(this, "Con la herramienta Peine: arrastrá para moverlo y arrastrá el círculo rosa para girarlo.", 12f, Ui.TEXT_DIM))

        // ---- Referencia ----
        c.addView(Ui.title(this, "Comparar con foto de referencia"))
        c.addView(Ui.label(this, "Superpone una foto (por ejemplo de una placa sana) sobre la imagen en vivo para buscar diferencias.", 12f, Ui.TEXT_DIM))
        val refRow = Ui.hbox(this)
        refRow.addView(Ui.button(this, "Elegir foto", 13f) { pickReference() }, Ui.lp(0, Ui.WRAP, 1f, dp(2)))
        refRow.addView(Ui.button(this, "Quitar", 13f) { overlay.reference = null }, Ui.lp(0, Ui.WRAP, 1f, dp(2)))
        c.addView(refRow)
        c.addView(Ui.slider(this, "Transparencia de la referencia", (overlay.referenceAlpha * 100).toInt()) { overlay.referenceAlpha = it / 100f })

        // ---- Guardado ----
        c.addView(Ui.title(this, "Al guardar"))
        val titleIn = Ui.input(this, "Etiqueta / trabajo (ej: Placa TV Philips)", initial = prefs.title)
        titleIn.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { prefs.title = s?.toString() ?: "" }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        c.addView(titleIn, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        c.addView(Ui.toggle(this, "Guardar también la foto original sin dibujos", prefs.saveClean) { prefs.saveClean = it }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
        c.addView(Ui.toggle(this, "Grabar audio en los videos (para comentar)", prefs.recordAudio) { prefs.recordAudio = it }, Ui.lp(Ui.MATCH, Ui.WRAP, 0f, dp(3)))
    }

    private fun setFilter(f: ImageFilter) {
        overlay.filter = f
        val p = Paint().apply { colorFilter = f.colorFilter() }
        texture.setLayerPaint(if (f == ImageFilter.NORMAL) null else p)
    }

    private fun pickReference() {
        val i = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE) }
        try { startActivityForResult(Intent.createChooser(i, "Elegí la foto de referencia"), REQ_REF) } catch (_: Exception) { toast("No hay app para elegir fotos") }
    }

    private fun loadReference(uri: Uri) {
        io.execute {
            try {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                var sample = 1
                while (opts.outWidth / sample > overlay.imgW * 2) sample *= 2
                val b = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                }
                runOnUiThread {
                    if (b != null) { overlay.reference = b; toast("Referencia cargada. Ajustá la transparencia en Vista.") }
                    else toast("No se pudo abrir la foto")
                }
            } catch (e: Exception) {
                runOnUiThread { toast("No se pudo abrir la foto: ${e.message}") }
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        if (requestCode == REQ_REF || requestCode == REQ_GALLERY) loadReference(uri)
    }

    // =====================================================================
    // Ayuda y diagnóstico
    // =====================================================================

    @SuppressLint("SetTextI18n")
    private fun showUsbDevices() {
        val usb = getSystemService(USB_SERVICE) as android.hardware.usb.UsbManager
        val all = usb.deviceList.values.toList()
        val cams = camera.deviceList()
        if (all.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Dispositivos USB")
                .setMessage("Android no ve ningún dispositivo USB.\n\n• Probá otro cable o adaptador OTG.\n• En algunas tablets hay que activar \"OTG\" en Ajustes.\n• Desenchufá y volvé a enchufar el microscopio.")
                .setPositiveButton("OK", null).show()
            return
        }
        val names = all.map { d ->
            val cls = (0 until d.interfaceCount).map { d.getInterface(it).interfaceClass }.distinct()
            val isVideo = cls.contains(14)
            "${CameraController.describe(d)}\nClases: ${cls.joinToString()}${if (isVideo) "  ✔ video UVC" else ""}"
        }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Tocá el microscopio para conectarlo")
            .setItems(names) { _, i ->
                val d = all[i]
                if (cams.none { it.deviceId == d.deviceId }) toast("Ese dispositivo no parece cámara UVC, pruebo igual…")
                camera.select(d)
            }
            .setNegativeButton("Cerrar", null).show()
    }

    private fun showHelp() {
        AlertDialog.Builder(this).setTitle("Cómo conectar el microscopio")
            .setMessage(
                "1. Enchufá el microscopio a la tablet con un adaptador OTG (USB-C o micro-USB a USB-A).\n\n" +
                "2. Android pregunta si querés abrir \"Microscopio Electrónica\": marcá \"Usar siempre\" y aceptá.\n\n" +
                "3. Si no aparece nada: algunas tablets tienen la opción OTG apagada (Ajustes › Conexiones/Sistema › OTG).\n\n" +
                "4. Si se corta la imagen, puede faltar energía: probá un hub USB con alimentación o bajá la resolución en Cámara.\n\n" +
                "5. Cerrá otras apps de cámara/microscopio (ej. DLScope) antes de abrir esta.\n\n" +
                "Uso rápido:\n• Pellizcá para hacer zoom, doble toque para 3×.\n• Calibrá una vez por cada altura/foco y guardala con un nombre.\n• Las fotos con mediciones se guardan con barra de escala y fecha."
            )
            .setPositiveButton("Entendido", null).show()
    }

    private fun wrap(v: View): View = FrameLayout(this).apply {
        setPadding(dp(20), dp(8), dp(20), 0)
        addView(v, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP))
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    companion object {
        const val REQ_PERMS = 1
        const val REQ_AUDIO = 2
        const val REQ_REF = 3
        const val REQ_GALLERY = 4
    }
}
