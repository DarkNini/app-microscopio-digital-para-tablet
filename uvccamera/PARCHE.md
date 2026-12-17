# Parche a UVCAndroid

`uvccamera/` es una copia de [UVCAndroid](https://github.com/shiyinghan/UVCAndroid)
(commit `d9c680c78e240ace7e2c7edfd53a2fd41a83e88a`, licencia Apache 2.0) con estos cambios,
para que la imagen del microscopio no se vea cortada:

1. **Más margen de recepción USB** (`libuvc_internal.h`): 32 paquetes por transferencia en vez
   de 4 (unos 64 ms de margen en lugar de 8 ms). Con tan poco margen, cualquier demora de
   Android hacía perder paquetes.
2. **Descartar cuadros dañados** (`stream.c`): si un cuadro pierde un paquete USB o trae el bit
   de error, se descarta en vez de mostrarse con partes corridas o de cuadros viejos. Si se
   dañan 15 cuadros seguidos, se muestran igual, para que la pantalla nunca quede en negro.
3. **YUYV incompleto** (`UVCPreview.cpp`): un cuadro sin comprimir más corto de lo esperado
   no se dibuja (era el origen de las franjas rosas y verdes).

```diff
diff -ru a/UVCCamera/UVCPreview.cpp b/UVCCamera/UVCPreview.cpp
--- a/UVCCamera/UVCPreview.cpp	2026-12-17 22:18:25.159057959 +0000
+++ b/UVCCamera/UVCPreview.cpp	2026-12-17 22:18:35.083753615 +0000
@@ -518,6 +518,16 @@
 //#endif
 //        return;
 //    }
+    /* Microscopio: an uncompressed (YUYV) frame shorter than expected is incomplete; drawing
+     * it shifts the image and shows pink/green bands, so skip it. MJPEG frames are checked by
+     * the JPEG decoder, which already rejects damaged data. */
+    if (UNLIKELY(frame->frame_format != UVC_FRAME_FORMAT_MJPEG
+                 && frame->frame_format != UVC_FRAME_FORMAT_H264
+                 && frame->width == (uint32_t) preview->frameWidth
+                 && frame->height == (uint32_t) preview->frameHeight
+                 && frame->data_bytes < (size_t) preview->frameWidth * preview->frameHeight * 2)) {
+        return;
+    }
     if (LIKELY(preview->isRunning())) {
         uvc_frame_t *copy = preview->get_frame(frame->data_bytes);
         if (UNLIKELY(!copy)) {
diff -ru a/libuvc/include/libuvc/libuvc_internal.h b/libuvc/include/libuvc/libuvc_internal.h
--- a/libuvc/include/libuvc/libuvc_internal.h	2026-12-17 22:18:25.171909131 +0000
+++ b/libuvc/include/libuvc/libuvc_internal.h	2026-12-17 22:22:52.001023582 +0000
@@ -284,7 +284,10 @@
  * limit at the original default unless a specific platform needs tuning.
  */
 #ifndef LIBUVC_PACKETS_PER_TRANSFER_MAX
-#define LIBUVC_PACKETS_PER_TRANSFER_MAX 4
+/* Microscopio: 4 paquetes x 16 transferencias son ~8 ms de margen en USB 2.0 de alta
+ * velocidad; cualquier demora del sistema hacía perder paquetes (imagen cortada).
+ * 32 paquetes dan ~64 ms sin aumentar la cantidad de URBs en vuelo. */
+#define LIBUVC_PACKETS_PER_TRANSFER_MAX 32
 #endif
 
 #define LIBUVC_XFER_META_BUF_SIZE ( 4 * 1024 )
@@ -338,6 +341,12 @@
     size_t buf_bytes;
     /** max frame size of a method 2 still image, set by uvc_trigger_still */
     size_t still_max_frame_size;
+    /** Microscopio: the frame being assembled lost a packet or had the error bit set */
+    uint8_t frame_corrupt;
+    /** Microscopio: consecutive corrupt frames dropped (to never drop forever) */
+    uint32_t corrupt_streak;
+    /** Microscopio: total corrupt frames dropped since the stream started */
+    uint32_t dropped_frames;
 };
 
 /** Handle on an open UVC device
diff -ru a/libuvc/src/stream.c b/libuvc/src/stream.c
--- a/libuvc/src/stream.c	2026-12-17 22:18:25.172218029 +0000
+++ b/libuvc/src/stream.c	2026-12-17 22:22:52.017277560 +0000
@@ -1101,6 +1101,22 @@
 void _uvc_swap_buffers(uvc_stream_handle_t *strmh) {
     uint8_t *tmp_buf;
 
+    /* Microscopio: a frame that lost USB packets is shown with missing/shifted parts
+     * (blocks from older frames, pink/green bands). Drop it instead, unless many frames
+     * in a row are corrupt: then show them, so a bad link never turns into a black screen. */
+    if (strmh->frame_corrupt && !strmh->sti && strmh->corrupt_streak < 15) {
+        strmh->corrupt_streak++;
+        strmh->dropped_frames++;
+        strmh->frame_corrupt = 0;
+        strmh->got_bytes = 0;
+        strmh->meta_got_bytes = 0;
+        strmh->last_scr = 0;
+        strmh->pts = 0;
+        return;
+    }
+    if (!strmh->frame_corrupt) strmh->corrupt_streak = 0;
+    strmh->frame_corrupt = 0;
+
     pthread_mutex_lock(&strmh->cb_mutex);
 
     (void) clock_gettime(CLOCK_MONOTONIC, &strmh->capture_time_finished);
@@ -1196,6 +1212,7 @@
 
         if (header_info & UVC_STREAM_ERR) {
             UVC_DEBUG("bad packet: error bit set");
+            strmh->frame_corrupt = 1;
             return;
         }
 
@@ -1336,6 +1353,8 @@
 
                     if (pkt->status != 0) {
                         UVC_DEBUG("bad packet (isochronous transfer); status: %d", pkt->status);
+                        /* Microscopio: the data of this packet is lost, so is the frame */
+                        strmh->frame_corrupt = 1;
                         continue;
                     }
 
@@ -1625,6 +1644,9 @@
     }
 
     strmh->running = 1;
+    strmh->frame_corrupt = 0;
+    strmh->corrupt_streak = 0;
+    strmh->dropped_frames = 0;
     strmh->seq = 1;
     strmh->fid = 0;
     strmh->pts = 0;
```
