package ar.microscopio.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Filtros de imagen para inspección. */
enum class ImageFilter(val label: String) {
    NORMAL("Normal"), GRAY("Gris"), CONTRAST("Alto contraste"), INVERT("Invertido"),
    GREEN("Canal verde"), RED("Canal rojo"), VIVID("Realce");

    fun colorFilter(): ColorMatrixColorFilter? {
        val m = when (this) {
            NORMAL -> return null
            GRAY -> ColorMatrix().apply { setSaturation(0f) }
            CONTRAST -> contrast(1.8f)
            INVERT -> ColorMatrix(floatArrayOf(-1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
            GREEN -> ColorMatrix(floatArrayOf(0f, 1.2f, 0f, 0f, 0f, 0f, 1.2f, 0f, 0f, 0f, 0f, 1.2f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
            RED -> ColorMatrix(floatArrayOf(1.2f, 0f, 0f, 0f, 0f, 1.2f, 0f, 0f, 0f, 0f, 1.2f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
            VIVID -> contrast(1.3f).apply { postConcat(ColorMatrix().apply { setSaturation(1.8f) }) }
        }
        return ColorMatrixColorFilter(m)
    }

    private fun contrast(c: Float): ColorMatrix {
        val t = 128f * (1 - c)
        return ColorMatrix(floatArrayOf(c, 0f, 0f, 0f, t, 0f, c, 0f, 0f, t, 0f, 0f, c, 0f, t, 0f, 0f, 0f, 1f, 0f))
    }
}

@SuppressLint("ClickableViewAccessibility")
class OverlayView(context: Context) : View(context) {

    interface Listener {
        /** La vista cambió: aplicar a la TextureView (tamaño base y transformación). */
        fun onTransform(baseW: Int, baseH: Int, scaleX: Float, scaleY: Float, rotation: Float, tx: Float, ty: Float)
        fun onCalibrationLine(pixelLength: Double)
        fun onTextRequested(at: Pt)
        fun onMeasurementsChanged()
    }

    var listener: Listener? = null
    private val dp = resources.displayMetrics.density

    // ---- Imagen y transformación ----
    var imgW = 1280; private set
    var imgH = 720; private set
    var zoom = 1f; private set
    private var panX = 0f
    private var panY = 0f
    var rotationDeg = 0; private set
    var mirror = false; private set
    private val m = Matrix()
    private val inv = Matrix()
    private var baseW = 0
    private var baseH = 0

    // ---- Herramientas y mediciones ----
    var tool = Tool.NAVIGATE
        set(v) {
            field = v; pending = null
            hintUntil = android.os.SystemClock.uptimeMillis() + 6000
            postInvalidateDelayed(6100)
            invalidate()
        }
    private var hintUntil = 0L
    val measurements = mutableListOf<Measurement>()
    private var pending: Measurement? = null
    private var dragPoint: Pair<Measurement, Int>? = null
    var pxPerMm: Double? = null
        set(v) { field = v; invalidate() }
    var calibrationName: String? = null
    var unit = LengthUnit.MM
        set(v) { field = v; invalidate() }

    // ---- Superposiciones ----
    var showGrid = false; set(v) { field = v; invalidate() }
    var gridMm = 1.0; set(v) { field = v; invalidate() }
    var showCross = false; set(v) { field = v; invalidate() }
    var showScaleBar = true; set(v) { field = v; invalidate() }
    var showComb = false; set(v) { field = v; invalidate() }
    var combPitchMm = 1.27; set(v) { field = v; invalidate() }
    var combCount = 8; set(v) { field = v; invalidate() }
    var combCenter: Pt? = null
    var combAngleDeg = 0.0; set(v) { field = v; invalidate() }
    private var combDrag = 0 // 0 nada, 1 mover, 2 rotar

    var frozen: Bitmap? = null; set(v) { field = v; invalidate() }
    var reference: Bitmap? = null; set(v) { field = v; invalidate() }
    var referenceAlpha = 0.5f; set(v) { field = v; invalidate() }
    var filter = ImageFilter.NORMAL
        set(v) { field = v; bmpPaint.colorFilter = v.colorFilter(); invalidate() }

    // ---- Pinturas ----
    private val bmpPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val refPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = 0xAA000000.toInt(); strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; isFakeBoldText = true }
    private val labelBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCC000000.toInt() }

    private val colMeasure = 0xFFFFEB3B.toInt()
    private val colPending = 0xFF4FC3F7.toInt()
    private val colCalib = 0xFFFF7043.toInt()
    private val colGrid = 0x7700E5FF
    private val colComb = 0xFFFF4081.toInt()

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoomAt(d.scaleFactor, d.focusX, d.focusY)
            return true
        }
    })
    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (tool != Tool.NAVIGATE) return false
            if (zoom > 1.05f) resetView() else zoomAt(3f, e.x, e.y)
            return true
        }
    })

    init {
        isFocusable = true
    }

    // =====================================================================
    // Transformación
    // =====================================================================

    fun setImageSize(w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val changed = w != imgW || h != imgH
        imgW = w; imgH = h
        if (changed) {
            // Las mediciones en píxeles dejan de corresponder a la nueva resolución
            measurements.clear(); pending = null; combCenter = null
            listener?.onMeasurementsChanged()
        }
        updateMatrix()
    }

    fun rotate90() { rotationDeg = (rotationDeg + 90) % 360; panX = 0f; panY = 0f; updateMatrix() }
    fun toggleMirror() { mirror = !mirror; updateMatrix() }
    fun resetView() { zoom = 1f; panX = 0f; panY = 0f; updateMatrix() }
    fun setZoomLevel(z: Float) { zoomAt(z / zoom, width / 2f, height / 2f) }

    private fun zoomAt(factor: Float, fx: Float, fy: Float) {
        val newZoom = (zoom * factor).coerceIn(1f, 12f)
        val f = newZoom / zoom
        // Mantener fijo el punto bajo los dedos
        val cx = width / 2f + panX
        val cy = height / 2f + panY
        panX += (fx - cx) * (1 - f)
        panY += (fy - cy) * (1 - f)
        zoom = newZoom
        updateMatrix()
    }

    private fun clampPan() {
        val rot = rotationDeg % 180 != 0
        val w = (if (rot) baseH else baseW) * zoom
        val h = (if (rot) baseW else baseH) * zoom
        val mx = max(0f, (w - width) / 2f) + width * 0.25f
        val my = max(0f, (h - height) / 2f) + height * 0.25f
        panX = panX.coerceIn(-mx, mx)
        panY = panY.coerceIn(-my, my)
        if (zoom <= 1.001f) { panX = 0f; panY = 0f }
    }

    private fun updateMatrix() {
        if (width == 0 || height == 0) return
        val rot = rotationDeg % 180 != 0
        val availW = if (rot) height else width
        val availH = if (rot) width else height
        val s = min(availW.toFloat() / imgW, availH.toFloat() / imgH)
        baseW = (imgW * s).toInt().coerceAtLeast(1)
        baseH = (imgH * s).toInt().coerceAtLeast(1)
        clampPan()
        val sx = zoom * (if (mirror) -1f else 1f)
        m.reset()
        m.setScale(baseW.toFloat() / imgW, baseH.toFloat() / imgH)
        m.postTranslate(-baseW / 2f, -baseH / 2f)
        m.postScale(sx, zoom)
        m.postRotate(rotationDeg.toFloat())
        m.postTranslate(width / 2f + panX, height / 2f + panY)
        m.invert(inv)
        listener?.onTransform(baseW, baseH, sx, zoom, rotationDeg.toFloat(), panX, panY)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateMatrix()
    }

    /** Escala de pantalla: píxeles de pantalla por píxel de imagen. */
    private fun screenScale() = baseW.toFloat() / imgW * zoom

    private fun toImage(x: Float, y: Float): Pt {
        val a = floatArrayOf(x, y)
        inv.mapPoints(a)
        return Pt(a[0].toDouble().coerceIn(0.0, imgW.toDouble()), a[1].toDouble().coerceIn(0.0, imgH.toDouble()))
    }

    // =====================================================================
    // Toques
    // =====================================================================

    private var lastX = 0f
    private var lastY = 0f
    private var multiTouch = false

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(e)
        gestureDetector.onTouchEvent(e)

        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                multiTouch = false
                lastX = e.x; lastY = e.y
                if (tool != Tool.NAVIGATE) singleDown(e.x, e.y)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                multiTouch = true
                // Cancelar lo que estaba dibujando con un dedo
                val pd = pending
                if (pd != null) {
                    if (tool != Tool.ANGLE || pd.pts.size == 2) pending = null
                    else if (pd.pts.size >= 3) pd.pts.removeAt(pd.pts.size - 1) // vuelve a esperar el 3er punto
                }
                dragPoint = null; combDrag = 0
                lastX = avgX(e); lastY = avgY(e)
            }
            MotionEvent.ACTION_MOVE -> {
                if (multiTouch || e.pointerCount > 1) {
                    val ax = avgX(e); val ay = avgY(e)
                    panX += ax - lastX; panY += ay - lastY
                    lastX = ax; lastY = ay
                    updateMatrix()
                } else if (tool == Tool.NAVIGATE) {
                    panX += e.x - lastX; panY += e.y - lastY
                    lastX = e.x; lastY = e.y
                    updateMatrix()
                } else {
                    singleMove(e.x, e.y)
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                // Recalcular el promedio sin el dedo que se levanta
                val idx = e.actionIndex
                var sx = 0f; var sy = 0f; var n = 0
                for (i in 0 until e.pointerCount) if (i != idx) { sx += e.getX(i); sy += e.getY(i); n++ }
                if (n > 0) { lastX = sx / n; lastY = sy / n }
            }
            MotionEvent.ACTION_UP -> {
                if (!multiTouch && tool != Tool.NAVIGATE) singleUp(e.x, e.y)
                multiTouch = false
            }
            MotionEvent.ACTION_CANCEL -> {
                multiTouch = false; dragPoint = null; combDrag = 0
                if (tool != Tool.ANGLE) pending = null
            }
        }
        return true
    }

    private fun avgX(e: MotionEvent): Float { var s = 0f; for (i in 0 until e.pointerCount) s += e.getX(i); return s / e.pointerCount }
    private fun avgY(e: MotionEvent): Float { var s = 0f; for (i in 0 until e.pointerCount) s += e.getY(i); return s / e.pointerCount }

    private fun hitHandle(x: Float, y: Float): Pair<Measurement, Int>? {
        val r = 26 * dp
        var best: Pair<Measurement, Int>? = null
        var bestD = r
        for (ms in measurements) {
            ms.pts.forEachIndexed { i, p ->
                val s = mapPt(p)
                val d = hypot(s[0] - x, s[1] - y)
                if (d < bestD) { bestD = d; best = ms to i }
            }
        }
        return best
    }

    private fun singleDown(x: Float, y: Float) {
        val p = toImage(x, y)
        if (tool == Tool.COMB) {
            if (combCenter == null) combCenter = Pt(imgW / 2.0, imgH / 2.0)
            val h = combHandleScreen()
            combDrag = if (h != null && hypot(h[0] - x, h[1] - y) < 30 * dp) 2 else 1
            if (combDrag == 1) combCenter = p
            invalidate(); return
        }
        if (tool == Tool.TEXT) return
        // ¿Está tocando el extremo de una medición existente? Entonces se arrastra.
        if (pending == null) {
            hitHandle(x, y)?.let { dragPoint = it; return }
        }
        val pd = pending
        if (tool == Tool.ANGLE && pd != null && pd.pts.size == 2) {
            pd.pts.add(p); invalidate(); return
        }
        pending = Measurement(tool, mutableListOf(p, p))
        invalidate()
    }

    private fun singleMove(x: Float, y: Float) {
        val p = toImage(x, y)
        dragPoint?.let { (ms, i) ->
            ms.pts[i] = p; invalidate(); return
        }
        if (tool == Tool.COMB) {
            when (combDrag) {
                1 -> combCenter = p
                2 -> combCenter?.let { c -> combAngleDeg = Math.toDegrees(atan2(p.y - c.y, p.x - c.x)) }
            }
            invalidate(); return
        }
        val pd = pending ?: return
        pd.pts[pd.pts.size - 1] = p
        invalidate()
    }

    private fun singleUp(x: Float, y: Float) {
        if (dragPoint != null) {
            val (ms, _) = dragPoint!!
            dragPoint = null
            if (ms.type == Tool.CALIBRATE) listener?.onCalibrationLine(ms.pts[0].dist(ms.pts[1]))
            listener?.onMeasurementsChanged()
            invalidate(); return
        }
        if (tool == Tool.COMB) { combDrag = 0; return }
        if (tool == Tool.TEXT) { listener?.onTextRequested(toImage(x, y)); return }
        val pd = pending ?: return
        val minPx = 8 * dp / screenScale()
        when (tool) {
            Tool.ANGLE -> {
                if (pd.pts.size == 2) {
                    if (pd.pts[0].dist(pd.pts[1]) < minPx) { pending = null } // muy corto: descartar
                    // Si no, espera el tercer punto (próximo toque)
                } else if (pd.pts.size >= 3) {
                    measurements.add(pd); pending = null
                    listener?.onMeasurementsChanged()
                }
            }
            else -> {
                if (pd.pts[0].dist(pd.pts[1]) >= minPx) {
                    if (tool == Tool.CALIBRATE) {
                        measurements.removeAll { it.type == Tool.CALIBRATE }
                        measurements.add(pd)
                        listener?.onCalibrationLine(pd.pts[0].dist(pd.pts[1]))
                    } else {
                        measurements.add(pd)
                    }
                    listener?.onMeasurementsChanged()
                }
                pending = null
            }
        }
        invalidate()
    }

    fun addText(at: Pt, text: String) {
        if (text.isBlank()) return
        measurements.add(Measurement(Tool.TEXT, mutableListOf(at), text.trim()))
        listener?.onMeasurementsChanged(); invalidate()
    }

    fun undo() {
        if (pending != null) { pending = null } else if (measurements.isNotEmpty()) measurements.removeAt(measurements.size - 1)
        listener?.onMeasurementsChanged(); invalidate()
    }

    fun clearAll() {
        measurements.clear(); pending = null
        listener?.onMeasurementsChanged(); invalidate()
    }

    fun removeCalibrationLine() {
        measurements.removeAll { it.type == Tool.CALIBRATE }
        invalidate()
    }

    fun rotateComb(delta: Double) { combAngleDeg += delta }

    // =====================================================================
    // Dibujo
    // =====================================================================

    private fun mapPt(p: Pt, mat: Matrix = m): FloatArray {
        val a = floatArrayOf(p.x.toFloat(), p.y.toFloat())
        mat.mapPoints(a)
        return a
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (baseW == 0) return
        frozen?.let { canvas.drawBitmap(it, m, bmpPaint) }
        reference?.let { ref ->
            val rm = Matrix(m)
            rm.preScale(imgW.toFloat() / ref.width, imgH.toFloat() / ref.height)
            refPaint.alpha = (referenceAlpha * 255).toInt()
            canvas.drawBitmap(ref, rm, refPaint)
        }
        drawAnnotations(canvas, m, dp, screenScale(), includePending = true)
        if (showScaleBar) drawScaleBar(canvas, screenScale(), dp, 16 * dp, height - 16 * dp)
        // Indicador de zoom
        if (zoom > 1.01f) {
            drawLabel(canvas, "${Geo.fmt(zoom.toDouble(), 1)}×", width - 12 * dp, 14 * dp, dp, alignRight = true, top = true)
        }
        val hint = if (android.os.SystemClock.uptimeMillis() < hintUntil || (tool == Tool.ANGLE && pending?.pts?.size == 2)) hintText() else null
        if (hint != null) drawLabel(canvas, hint, width / 2f, 14 * dp, dp, center = true, top = true)
    }

    private fun hintText(): String? = when (tool) {
        Tool.NAVIGATE -> null
        Tool.LINE -> "Distancia: arrastrá de un punto a otro"
        Tool.ANGLE -> if (pending?.pts?.size == 2) "Ángulo: ahora tocá el tercer punto" else "Ángulo: arrastrá desde el vértice por el primer lado"
        Tool.CIRCLE -> "Círculo: arrastrá desde el centro hasta el borde"
        Tool.RECT -> "Rectángulo: arrastrá de una esquina a la opuesta"
        Tool.CALIBRATE -> "Calibrar: trazá una línea sobre una medida conocida"
        Tool.COMB -> if (pxPerMm == null) "Peine: primero calibrá" else "Peine: arrastrá para mover · arrastrá el círculo para girar"
        Tool.TEXT -> "Nota: tocá donde va la etiqueta"
    }

    /**
     * Dibuja grilla, cruz, peine y mediciones. [mat] mapea imagen → destino, [u] es la
     * unidad de tamaño (dp en pantalla), [s] es la escala destino/imagen.
     */
    fun drawAnnotations(canvas: Canvas, mat: Matrix, u: Float, s: Float, includePending: Boolean) {
        linePaint.strokeWidth = 2.5f * u
        shadowPaint.strokeWidth = 5f * u
        textPaint.textSize = 15f * u

        if (showGrid) drawGrid(canvas, mat, u, s)
        if (showCross) drawCross(canvas, mat, u)
        if (showComb) drawComb(canvas, mat, u)

        for (ms in measurements) drawMeasurement(canvas, ms, mat, u, s, if (ms.type == Tool.CALIBRATE) colCalib else colMeasure)
        if (includePending) pending?.let { drawMeasurement(canvas, it, mat, u, s, colPending) }
    }

    private fun strokeLine(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int) {
        c.drawLine(x1, y1, x2, y2, shadowPaint)
        linePaint.color = color
        c.drawLine(x1, y1, x2, y2, linePaint)
    }

    private fun strokePath(c: Canvas, p: Path, color: Int) {
        c.drawPath(p, shadowPaint)
        linePaint.color = color
        c.drawPath(p, linePaint)
    }

    private fun dot(c: Canvas, x: Float, y: Float, u: Float, color: Int) {
        fillPaint.color = 0xAA000000.toInt(); c.drawCircle(x, y, 6f * u, fillPaint)
        fillPaint.color = color; c.drawCircle(x, y, 4f * u, fillPaint)
    }

    private fun drawMeasurement(c: Canvas, ms: Measurement, mat: Matrix, u: Float, s: Float, color: Int) {
        val pts = ms.pts.map { mapPt(it, mat) }
        val label = Geo.describe(ms, pxPerMm, unit)
        when (ms.type) {
            Tool.LINE, Tool.CALIBRATE -> {
                if (pts.size < 2) return
                val (a, b) = pts[0] to pts[1]
                strokeLine(c, a[0], a[1], b[0], b[1], color)
                // marcas perpendiculares en los extremos
                val ang = atan2(b[1] - a[1], b[0] - a[0])
                val nx = -sin(ang) * 8 * u; val ny = cos(ang) * 8 * u
                for (q in listOf(a, b)) strokeLine(c, q[0] - nx, q[1] - ny, q[0] + nx, q[1] + ny, color)
                val prefix = if (ms.type == Tool.CALIBRATE) "Calibración: " else ""
                if (ms.pts[0].dist(ms.pts[1]) > 0.5) drawLabel(c, prefix + label, (a[0] + b[0]) / 2, (a[1] + b[1]) / 2 - 14 * u, u, center = true, color = color)
            }
            Tool.ANGLE -> {
                if (pts.size < 2) return
                strokeLine(c, pts[0][0], pts[0][1], pts[1][0], pts[1][1], color)
                if (pts.size >= 3) {
                    strokeLine(c, pts[1][0], pts[1][1], pts[2][0], pts[2][1], color)
                    val a1 = Math.toDegrees(atan2((pts[0][1] - pts[1][1]).toDouble(), (pts[0][0] - pts[1][0]).toDouble())).toFloat()
                    val a2 = Math.toDegrees(atan2((pts[2][1] - pts[1][1]).toDouble(), (pts[2][0] - pts[1][0]).toDouble())).toFloat()
                    var sweep = a2 - a1
                    while (sweep > 180) sweep -= 360
                    while (sweep < -180) sweep += 360
                    val r = 28 * u
                    val oval = RectF(pts[1][0] - r, pts[1][1] - r, pts[1][0] + r, pts[1][1] + r)
                    linePaint.color = color
                    c.drawArc(oval, a1, sweep, false, linePaint)
                    drawLabel(c, label, pts[1][0] + 34 * u, pts[1][1] + 6 * u, u, color = color)
                }
                pts.forEach { dot(c, it[0], it[1], u, color) }
            }
            Tool.CIRCLE -> {
                if (pts.size < 2) return
                val r = hypot(pts[1][0] - pts[0][0], pts[1][1] - pts[0][1])
                c.drawCircle(pts[0][0], pts[0][1], r, shadowPaint)
                linePaint.color = color
                c.drawCircle(pts[0][0], pts[0][1], r, linePaint)
                strokeLine(c, pts[0][0] - 6 * u, pts[0][1], pts[0][0] + 6 * u, pts[0][1], color)
                strokeLine(c, pts[0][0], pts[0][1] - 6 * u, pts[0][0], pts[0][1] + 6 * u, color)
                dot(c, pts[1][0], pts[1][1], u, color)
                drawLabel(c, label, pts[0][0], pts[0][1] - r - 14 * u, u, center = true, color = color)
            }
            Tool.RECT -> {
                if (pts.size < 2) return
                val p0 = ms.pts[0]; val p1 = ms.pts[1]
                val corners = listOf(p0, Pt(p1.x, p0.y), p1, Pt(p0.x, p1.y)).map { mapPt(it, mat) }
                val path = Path().apply {
                    moveTo(corners[0][0], corners[0][1])
                    for (i in 1..3) lineTo(corners[i][0], corners[i][1])
                    close()
                }
                strokePath(c, path, color)
                val cx = corners.sumOf { it[0].toDouble() }.toFloat() / 4
                val top = corners.minOf { it[1] }
                drawLabel(c, label, cx, top - 14 * u, u, center = true, color = color)
            }
            Tool.TEXT -> {
                if (pts.isEmpty()) return
                dot(c, pts[0][0], pts[0][1], u, color)
                drawLabel(c, ms.text, pts[0][0] + 10 * u, pts[0][1], u, color = Color.WHITE)
            }
            else -> {}
        }
    }

    private fun drawLabel(
        c: Canvas, text: String, x: Float, y: Float, u: Float,
        center: Boolean = false, alignRight: Boolean = false, top: Boolean = false, color: Int = Color.WHITE
    ) {
        if (text.isEmpty()) return
        textPaint.textSize = 15f * u
        val w = textPaint.measureText(text)
        val pad = 5f * u
        val fm = textPaint.fontMetrics
        val h = fm.descent - fm.ascent
        val left = when { center -> x - w / 2; alignRight -> x - w; else -> x }
        val baseline = if (top) y - fm.ascent + pad else y + h / 2 - fm.descent
        val rect = RectF(left - pad, baseline + fm.ascent - pad, left + w + pad, baseline + fm.descent + pad)
        c.drawRoundRect(rect, 6 * u, 6 * u, labelBg)
        textPaint.color = color
        c.drawText(text, left, baseline, textPaint)
        textPaint.color = Color.WHITE
    }

    private fun drawGrid(c: Canvas, mat: Matrix, u: Float, s: Float) {
        val ppm = pxPerMm
        val step: Double = if (ppm != null) gridMm * ppm else imgW / 10.0
        if (step * s < 6 * u) return // demasiado denso para ver
        val p = Paint(linePaint).apply { color = colGrid; strokeWidth = 1f * u }
        val cx = imgW / 2.0; val cy = imgH / 2.0
        var k = 0
        while (true) {
            var any = false
            for (sign in if (k == 0) listOf(1) else listOf(-1, 1)) {
                val x = cx + sign * k * step
                if (x in 0.0..imgW.toDouble()) {
                    any = true
                    val a = mapPt(Pt(x, 0.0), mat); val b = mapPt(Pt(x, imgH.toDouble()), mat)
                    c.drawLine(a[0], a[1], b[0], b[1], p)
                }
                val y = cy + sign * k * step
                if (y in 0.0..imgH.toDouble()) {
                    any = true
                    val a = mapPt(Pt(0.0, y), mat); val b = mapPt(Pt(imgW.toDouble(), y), mat)
                    c.drawLine(a[0], a[1], b[0], b[1], p)
                }
            }
            if (!any || k > 2000) break
            k++
        }
    }

    private fun drawCross(c: Canvas, mat: Matrix, u: Float) {
        val cx = imgW / 2.0; val cy = imgH / 2.0
        val col = 0xFFFF5252.toInt()
        val l = mapPt(Pt(0.0, cy), mat); val r = mapPt(Pt(imgW.toDouble(), cy), mat)
        val t = mapPt(Pt(cx, 0.0), mat); val b = mapPt(Pt(cx, imgH.toDouble()), mat)
        val p = Paint(linePaint).apply { color = col; strokeWidth = 1.2f * u }
        c.drawLine(l[0], l[1], r[0], r[1], p)
        c.drawLine(t[0], t[1], b[0], b[1], p)
        val ctr = mapPt(Pt(cx, cy), mat)
        p.strokeWidth = 2f * u
        c.drawCircle(ctr[0], ctr[1], 18 * u, p)
        // Marcas calibradas cada 0,5 mm sobre los ejes
        val ppm = pxPerMm ?: return
        val stepImg = 0.5 * ppm
        val tick = 5 * u
        var i = 1
        while (i < 400) {
            var drawn = false
            for (sg in listOf(-1, 1)) {
                val x = cx + sg * i * stepImg
                if (x in 0.0..imgW.toDouble()) {
                    drawn = true
                    val q = mapPt(Pt(x, cy), mat)
                    val len = if (i % 2 == 0) tick * 2 else tick
                    c.drawLine(q[0], q[1] - len, q[0], q[1] + len, p)
                }
                val y = cy + sg * i * stepImg
                if (y in 0.0..imgH.toDouble()) {
                    drawn = true
                    val q = mapPt(Pt(cx, y), mat)
                    val len = if (i % 2 == 0) tick * 2 else tick
                    c.drawLine(q[0] - len, q[1], q[0] + len, q[1], p)
                }
            }
            if (!drawn) break
            i++
        }
    }

    private fun combHandleScreen(mat: Matrix = m): FloatArray? {
        val ppm = pxPerMm ?: return null
        val c = combCenter ?: return null
        val a = Math.toRadians(combAngleDeg)
        val half = combPitchMm * ppm * (combCount - 1) / 2.0
        val ext = half + combPitchMm * ppm * 0.9
        return mapPt(Pt(c.x + cos(a) * ext, c.y + sin(a) * ext), mat)
    }

    /** Peine de paso: líneas paralelas cada [combPitchMm], para comparar con patas de integrados. */
    private fun drawComb(c: Canvas, mat: Matrix, u: Float) {
        val ppm = pxPerMm ?: return
        if (combCenter == null) combCenter = Pt(imgW / 2.0, imgH / 2.0)
        val ctr = combCenter!!
        val a = Math.toRadians(combAngleDeg)
        val dir = Pt(cos(a), sin(a))
        val nrm = Pt(-sin(a), cos(a))
        val pitch = combPitchMm * ppm
        val half = pitch * (combCount - 1) / 2.0
        val toothLen = pitch * 1.6
        val p = Paint(linePaint).apply { color = colComb; strokeWidth = 1.6f * u }
        // eje
        val e1 = mapPt(Pt(ctr.x - dir.x * half, ctr.y - dir.y * half), mat)
        val e2 = mapPt(Pt(ctr.x + dir.x * half, ctr.y + dir.y * half), mat)
        c.drawLine(e1[0], e1[1], e2[0], e2[1], p)
        for (i in 0 until combCount) {
            val off = -half + i * pitch
            val bx = ctr.x + dir.x * off; val by = ctr.y + dir.y * off
            val q1 = mapPt(Pt(bx - nrm.x * toothLen / 2, by - nrm.y * toothLen / 2), mat)
            val q2 = mapPt(Pt(bx + nrm.x * toothLen / 2, by + nrm.y * toothLen / 2), mat)
            c.drawLine(q1[0], q1[1], q2[0], q2[1], p)
        }
        combHandleScreen(mat)?.let { h ->
            fillPaint.color = colComb; fillPaint.alpha = 150
            c.drawCircle(h[0], h[1], 10 * u, fillPaint)
            fillPaint.alpha = 255
        }
        val lbl = "Paso ${Geo.formatLength(combPitchMm, unit)}"
        drawLabel(c, lbl, e2[0] + 10 * u, e2[1], u, color = colComb)
    }

    /** Barra de escala en la esquina; [s] = destino px por px de imagen. */
    private fun drawScaleBar(c: Canvas, s: Float, u: Float, x: Float, yBottom: Float) {
        val ppm = pxPerMm ?: return
        val pxPerMmDest = ppm * s
        val targetPx = c.width * 0.18
        val mm = if (unit == LengthUnit.MIL) Geo.niceScaleMm(targetPx / pxPerMmDest / Geo.MM_PER_MIL) * Geo.MM_PER_MIL
                 else Geo.niceScaleMm(targetPx / pxPerMmDest)
        val len = (mm * pxPerMmDest).toFloat()
        val y = yBottom - 8 * u
        val p = Paint(linePaint).apply { color = Color.WHITE; strokeWidth = 4f * u; strokeCap = Paint.Cap.BUTT }
        val bg = RectF(x - 8 * u, y - 34 * u, x + len + 8 * u, y + 10 * u)
        c.drawRoundRect(bg, 6 * u, 6 * u, labelBg)
        c.drawLine(x, y, x + len, y, p)
        p.strokeWidth = 2f * u
        c.drawLine(x, y - 7 * u, x, y + 5 * u, p)
        c.drawLine(x + len, y - 7 * u, x + len, y + 5 * u, p)
        textPaint.textSize = 14f * u
        val label = Geo.formatRound(mm, unit)
        val tw = textPaint.measureText(label)
        c.drawText(label, x + len / 2 - tw / 2, y - 13 * u, textPaint)
    }

    // =====================================================================
    // Exportar
    // =====================================================================

    /**
     * Arma la imagen final a resolución completa: cuadro + filtro + (opcional) anotaciones,
     * barra de escala y sello con fecha y título.
     */
    fun compose(source: Bitmap, annotate: Boolean, title: String?): Bitmap {
        val out = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawBitmap(source, 0f, 0f, bmpPaint)
        if (!annotate) return out
        val sx = source.width.toFloat() / imgW
        val mat = Matrix().apply { setScale(sx, source.height.toFloat() / imgH) }
        val u = max(source.width, source.height) / 900f
        drawAnnotations(c, mat, u, sx, includePending = false)
        if (pxPerMm != null) drawScaleBar(c, sx, u, 14 * u, source.height - 12 * u)
        val stamp = buildString {
            if (!title.isNullOrBlank()) append(title.trim()).append("  ·  ")
            append(SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(Date()))
            calibrationName?.let { if (pxPerMm != null) append("  ·  Cal: ").append(it) }
        }
        drawLabel(c, stamp, source.width - 12 * u, source.height - 22 * u, u, alignRight = true)
        return out
    }

    val hasAnnotations get() = measurements.isNotEmpty() || showGrid || showCross || showComb || (showScaleBar && pxPerMm != null)

    /** Distancia de una medición, en mm, para mostrar en listas. */
    fun lastMeasurementText(): String? = measurements.lastOrNull()?.let { Geo.describe(it, pxPerMm, unit) }
}
