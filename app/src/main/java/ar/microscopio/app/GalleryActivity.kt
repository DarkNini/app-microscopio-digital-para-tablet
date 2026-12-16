package ar.microscopio.app

import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.util.LruCache
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import ar.microscopio.app.Ui.dp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** Galería de fotos y videos tomados con el microscopio. */
class GalleryActivity : Activity() {

    private val io = Executors.newFixedThreadPool(3)
    private val cache = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private var items = listOf<MediaSaver.Item>()
    private val selected = linkedSetOf<Uri>()
    private lateinit var grid: GridView
    private lateinit var info: TextView
    private lateinit var compareBtn: TextView
    private lateinit var root: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        val col = Ui.vbox(this)
        root.addView(col, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))

        val top = Ui.hbox(this).apply { setBackgroundColor(Ui.PANEL); setPadding(dp(8), dp(6), dp(8), dp(6)) }
        top.addView(Ui.button(this, "← Volver", 14f) { finish() }, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(3)))
        info = Ui.label(this, "", 15f).apply { setPadding(dp(16), 0, 0, 0) }
        top.addView(info, Ui.lp(0, Ui.WRAP, 1f))
        compareBtn = Ui.button(this, "Comparar 2", 14f) { compare() }
        top.addView(compareBtn, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(3)))
        top.addView(Ui.button(this, "Compartir", 14f) { shareSelected() }, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(3)))
        top.addView(Ui.button(this, "Borrar", 14f) { deleteSelected() }, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(3)))
        col.addView(top)

        grid = GridView(this).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = dp(220)
            horizontalSpacing = dp(6)
            verticalSpacing = dp(6)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            setPadding(dp(6), dp(6), dp(6), dp(6))
            adapter = GridAdapter()
            setOnItemClickListener { _, _, pos, _ ->
                if (selected.isNotEmpty()) toggleSel(items[pos]) else open(items[pos])
            }
            setOnItemLongClickListener { _, _, pos, _ -> toggleSel(items[pos]); true }
        }
        col.addView(grid, LinearLayout.LayoutParams(Ui.MATCH, 0, 1f))
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        reload()
    }

    override fun onDestroy() {
        io.shutdownNow()
        super.onDestroy()
    }

    private fun reload() {
        io.execute {
            val list = MediaSaver.list(this)
            runOnUiThread {
                items = list
                selected.retainAll(list.map { it.uri }.toSet())
                updateInfo()
                (grid.adapter as BaseAdapter).notifyDataSetChanged()
            }
        }
    }

    private fun updateInfo() {
        info.text = when {
            selected.isNotEmpty() -> "${selected.size} seleccionada(s) — tocá otras para sumar"
            items.isEmpty() -> "Todavía no hay fotos. Mantené apretada una foto para seleccionarla."
            else -> "${items.size} archivos · mantené apretado para seleccionar"
        }
        compareBtn.isSelected = selected.size == 2
    }

    private fun toggleSel(it: MediaSaver.Item) {
        if (!selected.remove(it.uri)) selected.add(it.uri)
        updateInfo()
        (grid.adapter as BaseAdapter).notifyDataSetChanged()
    }

    private fun thumb(item: MediaSaver.Item, size: Int): Bitmap? {
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                contentResolver.loadThumbnail(item.uri, Size(size, size), null)
            } else if (item.isVideo) {
                @Suppress("DEPRECATION")
                MediaStore.Video.Thumbnails.getThumbnail(contentResolver, item.uri.lastPathSegment!!.toLong(), MediaStore.Video.Thumbnails.MINI_KIND, null)
            } else decodeSampled(item.uri, size)
        } catch (_: Exception) { null }
    }

    private fun decodeSampled(uri: Uri, maxSide: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, o) }
        var s = 1
        while (maxOf(o.outWidth, o.outHeight) / s > maxSide) s *= 2
        return contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = s }) }
    }

    private inner class GridAdapter : BaseAdapter() {
        override fun getCount() = items.size
        override fun getItem(p: Int) = items[p]
        override fun getItemId(p: Int) = p.toLong()

        override fun getView(pos: Int, convert: View?, parent: ViewGroup): View {
            val cell = (convert as? FrameLayout) ?: FrameLayout(this@GalleryActivity).apply {
                layoutParams = ViewGroup.LayoutParams(Ui.MATCH, dp(150))
                addView(ImageView(context).apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(Ui.PANEL) },
                    FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
                addView(TextView(context).apply {
                    setTextColor(Color.WHITE); textSize = 11f; setBackgroundColor(0xAA000000.toInt())
                    setPadding(dp(6), dp(3), dp(6), dp(3))
                }, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
                addView(TextView(context).apply {
                    setTextColor(Color.WHITE); textSize = 20f; gravity = Gravity.CENTER
                }, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
            }
            val item = items[pos]
            val img = cell.getChildAt(0) as ImageView
            val cap = cell.getChildAt(1) as TextView
            val badge = cell.getChildAt(2) as TextView
            cap.text = SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(Date(item.date * 1000)) + "  " + item.name
            badge.text = when {
                selected.contains(item.uri) -> "✔"
                item.isVideo -> "▶"
                else -> ""
            }
            cell.foreground = if (selected.contains(item.uri)) Ui.rounded(0x4400C2A8, 0f, dp(3), Ui.ACCENT) else null
            img.tag = item.uri
            val key = item.uri.toString()
            val cached = cache.get(key)
            if (cached != null) img.setImageBitmap(cached) else {
                img.setImageBitmap(null)
                io.execute {
                    val b = thumb(item, 320) ?: return@execute
                    cache.put(key, b)
                    runOnUiThread { if (img.tag == item.uri) img.setImageBitmap(b) }
                }
            }
            return cell
        }
    }

    // ---- Visor ----

    private fun open(item: MediaSaver.Item) {
        if (item.isVideo) {
            val i = Intent(Intent.ACTION_VIEW).setDataAndType(item.uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            try { startActivity(i) } catch (_: Exception) { toast("No hay reproductor de video instalado") }
            return
        }
        val viewer = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val zv = ZoomImageView(this)
        viewer.addView(zv, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        val bar = Ui.hbox(this).apply { setBackgroundColor(0xCC000000.toInt()); setPadding(dp(8), dp(6), dp(8), dp(6)) }
        bar.addView(Ui.button(this, "✕ Cerrar", 14f) { root.removeView(viewer) }, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(3)))
        bar.addView(Ui.label(this, item.name, 13f, Ui.TEXT_DIM).apply { setPadding(dp(12), 0, 0, 0) }, Ui.lp(0, Ui.WRAP, 1f))
        bar.addView(Ui.button(this, "Usar como referencia", 14f) {
            setResult(RESULT_OK, Intent().setData(item.uri)); finish()
        }, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(3)))
        bar.addView(Ui.button(this, "Compartir", 14f) { share(listOf(item.uri)) }, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(3)))
        bar.addView(Ui.button(this, "Borrar", 14f) {
            confirmDelete(listOf(item.uri)) { root.removeView(viewer) }
        }, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(3)))
        viewer.addView(bar, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP))
        root.addView(viewer, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        io.execute {
            val b = try { decodeSampled(item.uri, 4096) } catch (_: Exception) { null }
            runOnUiThread { if (b != null) zv.setBitmap(b) else toast("No se pudo abrir la foto") }
        }
    }

    private fun compare() {
        val sel = selected.toList()
        val photos = sel.filter { u -> items.firstOrNull { it.uri == u }?.isVideo == false }
        if (photos.size != 2) { toast("Mantené apretado para elegir exactamente 2 fotos (ej: antes y después)"); return }
        val viewer = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }
        val row = Ui.hbox(this)
        val a = ZoomImageView(this); val b = ZoomImageView(this)
        a.linked = b; b.linked = a
        row.addView(a, LinearLayout.LayoutParams(0, Ui.MATCH, 1f))
        row.addView(View(this).apply { setBackgroundColor(Ui.ACCENT) }, LinearLayout.LayoutParams(dp(2), Ui.MATCH))
        row.addView(b, LinearLayout.LayoutParams(0, Ui.MATCH, 1f))
        viewer.addView(row, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        val bar = Ui.hbox(this).apply { setBackgroundColor(0xCC000000.toInt()); setPadding(dp(8), dp(6), dp(8), dp(6)) }
        bar.addView(Ui.button(this, "✕ Cerrar", 14f) { root.removeView(viewer) }, Ui.lp(Ui.WRAP, Ui.WRAP, 0f, dp(3)))
        bar.addView(Ui.label(this, "Comparación lado a lado · el zoom se mueve en las dos fotos a la vez", 13f, Ui.TEXT_DIM).apply { setPadding(dp(12), 0, 0, 0) }, Ui.lp(0, Ui.WRAP, 1f))
        viewer.addView(bar, FrameLayout.LayoutParams(Ui.MATCH, Ui.WRAP, Gravity.TOP))
        root.addView(viewer, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        io.execute {
            val b1 = decodeSampled(photos[0], 3000); val b2 = decodeSampled(photos[1], 3000)
            runOnUiThread { b1?.let { a.setBitmap(it) }; b2?.let { b.setBitmap(it) } }
        }
    }

    private fun shareSelected() {
        if (selected.isEmpty()) { toast("Mantené apretado sobre las fotos para elegir cuáles compartir"); return }
        share(selected.toList())
    }

    private fun share(uris: List<Uri>) {
        val anyVideo = uris.any { u -> items.firstOrNull { it.uri == u }?.isVideo == true }
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        i.type = if (anyVideo) "*/*" else "image/jpeg"
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(i, "Compartir (WhatsApp, mail, Drive…)"))
    }

    private fun deleteSelected() {
        if (selected.isEmpty()) { toast("Mantené apretado sobre las fotos para elegir cuáles borrar"); return }
        confirmDelete(selected.toList()) {}
    }

    private fun confirmDelete(uris: List<Uri>, after: () -> Unit) {
        AlertDialog.Builder(this).setMessage("¿Borrar ${uris.size} archivo(s)? No se puede deshacer.")
            .setPositiveButton("Borrar") { _, _ ->
                var fails = 0
                uris.forEach { if (!MediaSaver.delete(this, it)) fails++ }
                if (fails > 0) toast("No se pudieron borrar $fails archivo(s) (borralos desde la Galería de la tablet)")
                selected.clear(); after(); reload()
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}

/** ImageView con pellizco para zoom y arrastre; se puede vincular a otra para comparar. */
@SuppressLint("ClickableViewAccessibility", "AppCompatCustomView")
class ZoomImageView(ctx: android.content.Context) : ImageView(ctx) {
    var linked: ZoomImageView? = null
    private var bmp: Bitmap? = null
    private var zoom = 1f
    private var tx = 0f // traslación absoluta en pantalla
    private var ty = 0f
    private var lastX = -1f
    private var lastY = 0f
    private var syncing = false

    private val scaler = ScaleGestureDetector(ctx, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(d: ScaleGestureDetector): Boolean {
            val nz = (zoom * d.scaleFactor).coerceIn(1f, 15f)
            val f = nz / zoom
            tx = d.focusX - (d.focusX - tx) * f
            ty = d.focusY - (d.focusY - ty) * f
            zoom = nz
            apply(); return true
        }
    })

    init { scaleType = ScaleType.MATRIX }

    private fun fit(b: Bitmap) = minOf(width.toFloat() / b.width, height.toFloat() / b.height)

    private fun center() {
        val b = bmp ?: return
        val f = fit(b)
        zoom = 1f
        tx = (width - b.width * f) / 2f
        ty = (height - b.height * f) / 2f
    }

    fun setBitmap(b: Bitmap) { bmp = b; setImageBitmap(b); post { center(); apply() } }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); center(); apply() }

    private fun apply() {
        val b = bmp ?: return
        if (width == 0) return
        if (zoom <= 1.001f) center()
        val m = Matrix()
        val s = fit(b) * zoom
        m.setScale(s, s)
        m.postTranslate(tx, ty)
        imageMatrix = m
        if (!syncing) linked?.let { o -> o.syncing = true; o.zoom = zoom; o.tx = tx; o.ty = ty; o.apply(); o.syncing = false }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaler.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; lastY = e.y }
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> { lastX = -1f }
            MotionEvent.ACTION_MOVE -> {
                if (e.pointerCount == 1 && !scaler.isInProgress) {
                    if (lastX >= 0 && zoom > 1.001f) { tx += e.x - lastX; ty += e.y - lastY; apply() }
                    lastX = e.x; lastY = e.y
                }
            }
        }
        return true
    }
}
