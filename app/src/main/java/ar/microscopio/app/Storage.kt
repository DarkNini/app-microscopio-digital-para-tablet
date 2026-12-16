package ar.microscopio.app

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.herohan.uvcapp.VideoCapture
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Guarda fotos y videos en la galería del sistema, en la carpeta "Microscopio". */
object MediaSaver {
    const val FOLDER = "Microscopio"

    data class Item(val uri: Uri, val name: String, val isVideo: Boolean, val date: Long)

    fun timestampName(prefix: String, title: String?): String {
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val clean = title?.trim()?.replace(Regex("[^A-Za-z0-9áéíóúÁÉÍÓÚñÑ_-]+"), "_")?.take(40)
        return if (clean.isNullOrEmpty()) "${prefix}_$ts" else "${prefix}_${clean}_$ts"
    }

    /** Guarda un JPG. Devuelve la Uri o lanza excepción. */
    fun saveJpeg(ctx: Context, bmp: Bitmap, name: String, quality: Int = 95): Uri {
        val resolver = ctx.contentResolver
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, "$name.jpg")
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/$FOLDER")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("No se pudo crear el archivo")
            resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
                ?: error("No se pudo escribir el archivo")
            values.clear(); values.put(MediaStore.Images.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), FOLDER)
            dir.mkdirs()
            val f = File(dir, "$name.jpg")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }
            @Suppress("DEPRECATION")
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DATA, f.absolutePath)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.DISPLAY_NAME, f.name)
            }
            return resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: Uri.fromFile(f)
        }
    }

    fun videoOptions(ctx: Context, name: String): VideoCapture.OutputFileOptions {
        return if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "$name.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/$FOLDER")
            }
            VideoCapture.OutputFileOptions.Builder(ctx.contentResolver, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values).build()
        } else {
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), FOLDER)
            dir.mkdirs()
            VideoCapture.OutputFileOptions.Builder(File(dir, "$name.mp4")).build()
        }
    }

    /** Lista fotos y videos de la carpeta, del más nuevo al más viejo. */
    fun list(ctx: Context): List<Item> {
        val out = mutableListOf<Item>()
        query(ctx, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false, out)
        query(ctx, MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, out)
        return out.sortedByDescending { it.date }
    }

    @Suppress("DEPRECATION")
    private fun query(ctx: Context, collection: Uri, video: Boolean, out: MutableList<Item>) {
        val proj = arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.DATE_ADDED)
        val (sel, args) = if (Build.VERSION.SDK_INT >= 29) {
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?" to arrayOf("%/$FOLDER/%")
        } else {
            "${MediaStore.MediaColumns.DATA} LIKE ?" to arrayOf("%/$FOLDER/%")
        }
        try {
            ctx.contentResolver.query(collection, proj, sel, args, "${MediaStore.MediaColumns.DATE_ADDED} DESC")?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
                val dateCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
                while (c.moveToNext()) {
                    val uri = ContentUris.withAppendedId(collection, c.getLong(idCol))
                    out.add(Item(uri, c.getString(nameCol) ?: "", video, c.getLong(dateCol)))
                }
            }
        } catch (_: Exception) { }
    }

    fun delete(ctx: Context, uri: Uri): Boolean = try {
        ctx.contentResolver.delete(uri, null, null) > 0
    } catch (_: Exception) { false }
}

/** Calibraciones y preferencias guardadas. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("microscopio", Context.MODE_PRIVATE)

    fun calibrations(): MutableList<Calibration> {
        val arr = try { JSONArray(sp.getString("calibrations", "[]")) } catch (_: Exception) { JSONArray() }
        return (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Calibration(o.getString("name"), o.getDouble("k"))
        }.toMutableList()
    }

    fun saveCalibrations(list: List<Calibration>) {
        val arr = JSONArray()
        list.forEach { arr.put(JSONObject().put("name", it.name).put("k", it.pxPerMmPerWidth)) }
        sp.edit().putString("calibrations", arr.toString()).apply()
    }

    var activeCalibration: String?
        get() = sp.getString("activeCal", null)
        set(v) = sp.edit().putString("activeCal", v).apply()

    var unit: LengthUnit
        get() = try { LengthUnit.valueOf(sp.getString("unit", "MM")!!) } catch (_: Exception) { LengthUnit.MM }
        set(v) = sp.edit().putString("unit", v.name).apply()

    var saveClean: Boolean
        get() = sp.getBoolean("saveClean", true)
        set(v) = sp.edit().putBoolean("saveClean", v).apply()

    var recordAudio: Boolean
        get() = sp.getBoolean("audio", false)
        set(v) = sp.edit().putBoolean("audio", v).apply()

    var title: String
        get() = sp.getString("title", "") ?: ""
        set(v) = sp.edit().putString("title", v).apply()

    var showScaleBar: Boolean
        get() = sp.getBoolean("scaleBar", true)
        set(v) = sp.edit().putBoolean("scaleBar", v).apply()

    var gridMm: Float
        get() = sp.getFloat("gridMm", 1f)
        set(v) = sp.edit().putFloat("gridMm", v).apply()

    var combPitch: Float
        get() = sp.getFloat("combPitch", 1.27f)
        set(v) = sp.edit().putFloat("combPitch", v).apply()

    var preferredSize: String?
        get() = sp.getString("size", null)
        set(v) = sp.edit().putString("size", v).apply()

    var powerline: Int
        get() = sp.getInt("powerline", 1) // 1 = 50 Hz (red eléctrica argentina)
        set(v) = sp.edit().putInt("powerline", v).apply()
}
