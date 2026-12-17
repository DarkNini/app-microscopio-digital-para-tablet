package ar.microscopio.app

import android.hardware.usb.UsbDevice
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Surface
import com.herohan.uvcapp.CameraException
import com.herohan.uvcapp.CameraHelper
import com.herohan.uvcapp.ICameraHelper
import com.herohan.uvcapp.VideoCapture
import com.serenegiant.usb.Size
import com.serenegiant.usb.UVCControl

/**
 * Envuelve la librería UVC: detecta el microscopio por USB, pide permiso, abre la cámara
 * y manda la imagen a la superficie de la vista previa.
 */
class CameraController(private val listener: Listener) {

    interface Listener {
        fun onStatus(text: String, connected: Boolean)
        fun onPreviewStarted(width: Int, height: Int)
        fun onCameraClosed()
    }

    private val main = Handler(Looper.getMainLooper())
    private var helper: CameraHelper? = null
    private var surface: Surface? = null
    private var surfaceAdded = false
    var device: UsbDevice? = null
        private set
    var previewSize: Size? = null
        private set
    val isOpen get() = helper?.isCameraOpened == true

    private val callback = object : ICameraHelper.StateCallback {
        override fun onAttach(device: UsbDevice) {
            Log.i(TAG, "onAttach ${describe(device)}")
            post { listener.onStatus("Microscopio detectado: ${describe(device)}. Pidiendo permiso…", false) }
            // Elegir el primero que se conecta (si no hay uno abierto ya)
            if (this@CameraController.device == null) select(device)
        }

        override fun onDeviceOpen(device: UsbDevice, isFirstOpen: Boolean) {
            Log.i(TAG, "onDeviceOpen")
            post { listener.onStatus("Abriendo cámara…", false) }
            try {
                helper?.openCamera()
            } catch (e: Exception) {
                post { listener.onStatus("No se pudo abrir la cámara: ${e.message}", false) }
            }
        }

        override fun onCameraOpen(device: UsbDevice) {
            Log.i(TAG, "onCameraOpen")
            val h = helper ?: return
            try {
                h.startPreview()
                val size = h.previewSize
                previewSize = size
                // La superficie la conecta la pantalla cuando la vista ya tiene el tamaño
                // exacto del cuadro (ver MainActivity.syncSurface).
                post {
                    listener.onStatus("Conectado: ${describe(device)}  ·  ${describeSize(size)}", true)
                    listener.onPreviewStarted(size.width, size.height)
                }
            } catch (e: Exception) {
                Log.e(TAG, "startPreview", e)
                post { listener.onStatus("Error al iniciar la imagen: ${e.message}", false) }
            }
        }

        override fun onCameraClose(device: UsbDevice) {
            Log.i(TAG, "onCameraClose")
            if (surfaceAdded) try { surface?.let { helper?.removeSurface(it) } } catch (_: Exception) {}
            surfaceAdded = false
            post { listener.onCameraClosed() }
        }

        override fun onDeviceClose(device: UsbDevice) {}

        override fun onDetach(device: UsbDevice) {
            Log.i(TAG, "onDetach")
            if (device == this@CameraController.device) {
                this@CameraController.device = null
                surfaceAdded = false
                post {
                    listener.onStatus("Microscopio desconectado. Enchufalo de nuevo.", false)
                    listener.onCameraClosed()
                }
            }
        }

        override fun onCancel(device: UsbDevice) {
            Log.i(TAG, "onCancel")
            this@CameraController.device = null
            post { listener.onStatus("Permiso USB rechazado. Tocá \"Reconectar\" y aceptá el permiso.", false) }
        }

        override fun onError(device: UsbDevice?, e: CameraException?) {
            Log.e(TAG, "onError", e)
            post { listener.onStatus("Error de la cámara: ${e?.message ?: "desconocido"}", false) }
        }
    }

    fun start() {
        if (helper != null) return
        helper = CameraHelper().also { it.setStateCallback(callback) }
        post { listener.onStatus("Esperando el microscopio por USB…", false) }
        // Si ya estaba enchufado, onAttach llega solo; igual buscamos por las dudas.
        main.postDelayed({ if (device == null) reconnect() }, 1200)
    }

    fun stop() {
        if (surfaceAdded) try { helper?.removeSurface(surface) } catch (_: Exception) {}
        try {
            helper?.release()
        } catch (_: Exception) {}
        helper = null
        device = null
        surfaceAdded = false
    }

    /** Lista de dispositivos USB de video vistos por la librería. */
    fun deviceList(): List<UsbDevice> = try { helper?.deviceList ?: emptyList() } catch (_: Exception) { emptyList() }

    fun reconnect() {
        val list = deviceList()
        if (list.isEmpty()) {
            post { listener.onStatus("No se detecta ningún microscopio USB. Revisá el cable/adaptador OTG.", false) }
            return
        }
        select(list.first())
    }

    fun select(d: UsbDevice) {
        device = d
        try {
            helper?.selectDevice(d)
        } catch (e: Exception) {
            post { listener.onStatus("No se pudo seleccionar el dispositivo: ${e.message}", false) }
        }
    }

    /**
     * Conecta [s] como destino de la imagen. Siempre quita la anterior y vuelve a agregarla,
     * aunque sea la misma: así el renderizador de la librería toma el tamaño actual del
     * búfer (si no, dibuja con el tamaño viejo y quedan pedazos de cuadros anteriores).
     */
    fun setSurface(s: Surface?) {
        val h = helper
        val old = surface
        if (old != null && surfaceAdded && h != null) try { h.removeSurface(old) } catch (_: Exception) {}
        surfaceAdded = false
        surface = s
        if (s != null) attachSurfaceIfReady()
    }

    private fun attachSurfaceIfReady() {
        val h = helper ?: return
        val s = surface ?: return
        if (surfaceAdded || !h.isCameraOpened) return
        try {
            h.addSurface(s, false)
            surfaceAdded = true
        } catch (e: Exception) {
            Log.e(TAG, "addSurface", e)
        }
    }

    /**
     * Resoluciones que ofrece el microscopio, separadas por formato. Primero MJPEG
     * (comprimido: usa poco USB y la librería descarta los cuadros dañados), después YUYV.
     */
    fun supportedSizes(): List<Size> = try {
        (helper?.supportedSizeList ?: emptyList())
            .distinctBy { sizeKey(it) }
            .sortedWith(compareBy<Size> { if (it.type == MJPEG) 0 else 1 }.thenByDescending { it.width * it.height })
    } catch (_: Exception) { emptyList() }

    /**
     * La resolución recomendada: la MJPEG más grande. Si el microscopio sólo tiene YUYV
     * (sin comprimir), una que entre en el ancho de banda del USB (hasta 640×480): en YUYV
     * la librería muestra los cuadros incompletos, con cortes y franjas rosas/verdes.
     */
    fun recommendedSize(): Size? {
        val all = supportedSizes()
        all.firstOrNull { it.type == MJPEG }?.let { return it }
        return all.filter { it.width * it.height <= 640 * 480 }.maxByOrNull { it.width * it.height }
            ?: all.minByOrNull { it.width * it.height }
    }

    fun changeSize(size: Size) {
        val h = helper ?: return
        if (surfaceAdded) try { h.removeSurface(surface) } catch (_: Exception) {}
        surfaceAdded = false
        try {
            h.stopPreview()
            h.setPreviewSize(size)
            h.startPreview()
            previewSize = h.previewSize
            val ps = previewSize ?: size
            listener.onPreviewStarted(ps.width, ps.height)
            listener.onStatus("Conectado  ·  ${describeSize(ps)}", true)
        } catch (e: Exception) {
            listener.onStatus("No se pudo cambiar la resolución: ${e.message}", true)
        }
    }

    fun control(): UVCControl? = try { helper?.uvcControl } catch (_: Exception) { null }

    // ---- Video ----
    val isRecording get() = try { helper?.isRecording == true } catch (_: Exception) { false }

    fun startRecording(options: VideoCapture.OutputFileOptions, withAudio: Boolean, cb: VideoCapture.OnVideoCaptureCallback) {
        val h = helper ?: return
        h.videoCaptureConfig = h.videoCaptureConfig.setAudioCaptureEnable(withAudio)
        h.startRecording(options, cb)
    }

    fun stopRecording() {
        try { helper?.stopRecording() } catch (_: Exception) {}
    }

    private fun post(r: () -> Unit) = main.post(r)

    companion object {
        const val TAG = "Microscopio"
        val MJPEG = com.serenegiant.usb.UVCCamera.UVC_VS_FRAME_MJPEG
        val YUYV = com.serenegiant.usb.UVCCamera.UVC_VS_FRAME_UNCOMPRESSED

        fun formatName(type: Int) = when (type) {
            MJPEG -> "MJPEG"
            YUYV -> "YUYV"
            else -> "formato $type"
        }

        /** Clave única de una resolución: ancho, alto y formato. */
        fun sizeKey(s: Size) = "${s.width}x${s.height}@${s.type}"

        fun describeSize(s: Size) = "${s.width}×${s.height} ${formatName(s.type)}"
        fun describe(d: UsbDevice): String {
            val name = d.productName ?: "Cámara USB"
            return "$name (%04X:%04X)".format(d.vendorId, d.productId)
        }
    }
}
