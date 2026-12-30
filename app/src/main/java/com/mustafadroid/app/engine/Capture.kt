@file:Suppress("DEPRECATION") // Eski kamera arayüzü ek kitaplık istemeden tek kare ve video için yetiyor.

package com.mustafadroid.app.engine

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.SurfaceTexture
import android.hardware.Camera
import android.media.*
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.Surface
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.mustafadroid.app.R
import kotlinx.coroutines.*
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.log10
import kotlin.math.sqrt

/**
 * Kamera ve mikrofon. Android arka plandaki uygulamaya ikisini de kapattığı için iş, görünen küçük bir ekrandan başlar.
 * Uzun ses kaydı o ekrandan başlatılan mikrofon servisiyle sürer; kayıt boyunca bildirim ve sistemin mikrofon işareti görünür.
 */
object Captures {
    class Job(val kind: String, val front: Boolean, val seconds: Long, val source: String = "", val untilCallEnds: Boolean = false, val name: String = "") { @Volatile var peak = 0; val done = CompletableDeferred<String>(); @Volatile var recording = false }
    val jobs = ConcurrentHashMap<String, Job>()

    suspend fun run(context: Context, kind: String, front: Boolean = false, seconds: Long = 1, source: String = "", untilCallEnds: Boolean = false, name: String = "", onPeak: (Int) -> Unit = {}): String {
        if (Build.VERSION.SDK_INT < 29) error("Android 10 gerekiyor")
        val id = UUID.randomUUID().toString()
        val job = Job(kind, front, seconds, source, untilCallEnds, name)
        jobs[id] = job
        try {
            context.startActivity(Intent(context, CaptureActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS).putExtra("id", id))
            return withTimeoutOrNull(seconds * 1000 + 30_000) { job.done.await() }?.also { onPeak(job.peak) } ?: error("kayıt zamanında bitmedi")
        } finally {
            jobs.remove(id)
            if (job.recording) context.stopService(Intent(context, RecordService::class.java))
        }
    }
}

/** Galeriye yazılan dosya. Bitene kadar başka uygulamalara görünmez. */
private class Output(private val context: Context, kind: String, label: String = "") {
    val uri: Uri
    init {
        val (base, folder, mime) = when (kind) {
            "photo" -> Triple(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/mustafadroid", "image/jpeg")
            "png" -> Triple(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "Pictures/mustafadroid", "image/png")
            "video" -> Triple(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "Movies/mustafadroid", "video/mp4")
            else -> Triple(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "Music/mustafadroid", "audio/mp4")
        }
        val name = java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss")).let { date ->
            val clean = label.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), " ").trim().take(60)
            if (clean.isEmpty()) date else "$clean $date"
        }
        uri = context.contentResolver.insert(base, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put("relative_path", folder)
            put("is_pending", 1)
        }) ?: error("dosya oluşturulamadı")
    }
    fun open(): ParcelFileDescriptor = context.contentResolver.openFileDescriptor(uri, "rw") ?: error("dosya açılamadı")
    fun keep(): String { context.contentResolver.update(uri, ContentValues().apply { put("is_pending", 0) }, null, null); return uri.toString() }
    fun drop() { context.contentResolver.delete(uri, null, null) }
}

/** Resmi Resimler/mustafadroid klasörüne yazar, adresini döndürür. */
fun savePicture(context: Context, bitmap: android.graphics.Bitmap): String {
    if (Build.VERSION.SDK_INT < 29) error("Android 10 gerekiyor")
    val out = Output(context, "png")
    try { ParcelFileDescriptor.AutoCloseOutputStream(out.open()).use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }; return out.keep() } catch (e: Throwable) { out.drop(); throw e }
}

class CaptureActivity : Activity() {
    private val scope = MainScope()
    private var started = false
    private var job: Captures.Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        job = intent.getStringExtra("id")?.let(Captures.jobs::get) ?: return finish()
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(TextView(this).apply {
            text = when (job?.kind) { "photo" -> "Fotoğraf çekiliyor…"; "video" -> "Video çekiliyor…"; "level" -> "Ses düzeyi ölçülüyor…"; else -> "Ses kaydı başlıyor…" }
            setBackgroundColor(0xCC000000.toInt()); setTextColor(0xFFFFFFFF.toInt()); textSize = 18f; setPadding(48, 96, 48, 48)
        })
    }

    override fun onResume() {
        super.onResume()
        val j = job ?: return
        if (started) return
        started = true
        scope.launch {
            try {
                when (j.kind) {
                    "photo" -> j.done.complete(photo(j.front))
                    "video" -> j.done.complete(video(j.front, j.seconds))
                    "level" -> j.done.complete(level())
                    else -> { startForegroundService(Intent(this@CaptureActivity, RecordService::class.java).putExtra("id", intent.getStringExtra("id"))); RecordService.started.first(intent.getStringExtra("id")) }
                }
            } catch (e: CancellationException) {
                j.done.completeExceptionally(IllegalStateException("ekran kapatıldı"))
                throw e
            } catch (e: Exception) { j.done.completeExceptionally(IllegalStateException(e.message ?: "kamera veya mikrofon açılamadı")) }
            finish()
        }
    }

    override fun onDestroy() { scope.cancel(); super.onDestroy() }

    private class Shot(val camera: Camera, val texture: SurfaceTexture, val index: Int, val rotation: Int) {
        fun close() { runCatching { camera.stopPreview() }; camera.release(); texture.release() }
    }

    private suspend fun openCamera(front: Boolean, video: Boolean): Shot {
        val info = Camera.CameraInfo()
        val want = if (front) Camera.CameraInfo.CAMERA_FACING_FRONT else Camera.CameraInfo.CAMERA_FACING_BACK
        val index = (0 until Camera.getNumberOfCameras()).firstOrNull { Camera.getCameraInfo(it, info); info.facing == want } ?: error("bu yönde kamera yok")
        val turn = when (windowManager.defaultDisplay.rotation) { Surface.ROTATION_90 -> 270; Surface.ROTATION_180 -> 180; Surface.ROTATION_270 -> 90; else -> 0 }
        val rotation = if (front) (info.orientation - turn + 360) % 360 else (info.orientation + turn) % 360
        val camera = withContext(Dispatchers.IO) { Camera.open(index) } ?: error("kamera açılamadı")
        val shot = Shot(camera, SurfaceTexture(0), index, rotation)
        try {
            camera.parameters = camera.parameters.apply {
                setRotation(rotation)
                supportedPictureSizes.maxByOrNull { it.width.toLong() * it.height }?.let { setPictureSize(it.width, it.height) }
                (if (video) Camera.Parameters.FOCUS_MODE_CONTINUOUS_VIDEO else Camera.Parameters.FOCUS_MODE_CONTINUOUS_PICTURE).let { if (it in supportedFocusModes) focusMode = it }
            }
            camera.setPreviewTexture(shot.texture)
            camera.startPreview()
            delay(1200) // Işık ve odak otursun; yoksa kare karanlık çıkar.
            return shot
        } catch (e: Throwable) { shot.close(); throw e }
    }

    private suspend fun photo(front: Boolean): String {
        val shot = openCamera(front, false)
        try {
            val data = CompletableDeferred<ByteArray?>()
            shot.camera.takePicture(null, null) { bytes, _ -> data.complete(bytes) }
            val bytes = withTimeoutOrNull(15_000) { data.await() } ?: error("fotoğraf alınamadı")
            return withContext(Dispatchers.IO) {
                val out = Output(this@CaptureActivity, "photo")
                try { ParcelFileDescriptor.AutoCloseOutputStream(out.open()).use { it.write(bytes) }; out.keep() } catch (e: Throwable) { out.drop(); throw e }
            }
        } finally { shot.close() }
    }

    private suspend fun video(front: Boolean, seconds: Long): String {
        val shot = openCamera(front, true)
        val out = Output(this, "video")
        val file = out.open()
        val recorder = MediaRecorder()
        var ok = false
        try {
            shot.camera.unlock()
            recorder.setCamera(shot.camera)
            recorder.setAudioSource(MediaRecorder.AudioSource.CAMCORDER)
            recorder.setVideoSource(MediaRecorder.VideoSource.CAMERA)
            recorder.setProfile(CamcorderProfile.get(shot.index, if (CamcorderProfile.hasProfile(shot.index, CamcorderProfile.QUALITY_720P)) CamcorderProfile.QUALITY_720P else CamcorderProfile.QUALITY_HIGH))
            recorder.setOutputFile(file.fileDescriptor)
            recorder.setOrientationHint(shot.rotation)
            recorder.prepare()
            recorder.start()
            delay(seconds * 1000)
            recorder.stop()
            ok = true
        } finally {
            recorder.release()
            file.close()
            runCatching { shot.camera.lock() }
            shot.close()
            if (!ok) out.drop()
        }
        return out.keep()
    }

    /** 0 sessiz, 100 mikrofonun ölçebildiği en yüksek ses. */
    @SuppressLint("MissingPermission") // İzin eylemde denetlendi.
    private suspend fun level(): String = withContext(Dispatchers.IO) {
        val rate = 16_000
        val r = AudioRecord(MediaRecorder.AudioSource.MIC, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, rate * 2)
        try {
            r.startRecording()
            val buf = ShortArray(rate)
            var n = 0
            while (n < buf.size) { val got = r.read(buf, n, buf.size - n); if (got <= 0) break; n += got }
            if (n == 0) error("mikrofon okunamadı")
            // İlk çeyrekte mikrofon henüz oturmamış oluyor.
            val from = n / 4
            var sum = 0.0
            for (i in from until n) sum += buf[i].toDouble() * buf[i]
            val db = 20 * log10((sqrt(sum / (n - from)) / 32767).coerceAtLeast(1e-6))
            ((db + 70) / 70 * 100).toInt().coerceIn(0, 100).toString()
        } finally { r.release() }
    }
}

class RecordService : Service() {
    private val scope = MainScope()
    private var recorder: MediaRecorder? = null
    private var out: Output? = null
    private var file: ParcelFileDescriptor? = null
    private var job: Captures.Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val id = intent?.getStringExtra("id")
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel("record", "Ses kaydı", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 0, Intent(this, RecordService::class.java).setAction("stop"), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, "record").setSmallIcon(R.drawable.ic_stat).setContentTitle("Ses kaydediliyor").setOngoing(true).addAction(0, "Durdur", stop).build()
        ServiceCompat.startForeground(this, 2, n, if (Build.VERSION.SDK_INT >= 30) ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE else 0)
        val j = id?.let(Captures.jobs::get)
        if (intent?.action == "stop" || j == null) { stopSelf(); return START_NOT_STICKY }
        if (job != null) { j.done.completeExceptionally(IllegalStateException("başka bir ses kaydı sürüyor")); started.mark(id); return START_NOT_STICKY }
        job = j
        j.recording = true // Yalnız kaydı yapan makro servisi durdurabilir.
        try {
            val o = Output(this, "audio", j.name).also { out = it }
            val f = o.open().also { file = it }
            recorder = (if (Build.VERSION.SDK_INT >= 31) MediaRecorder(this) else MediaRecorder()).apply {
                setAudioSource(when (j.source) {
                    "voice" -> MediaRecorder.AudioSource.VOICE_RECOGNITION
                    "comm" -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
                    "line" -> MediaRecorder.AudioSource.VOICE_CALL
                    else -> MediaRecorder.AudioSource.MIC
                })
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(96_000)
                setAudioSamplingRate(44_100)
                setOutputFile(f.fileDescriptor)
                prepare()
                start()
            }
            scope.launch { delay(j.seconds * 1000); stopSelf() }
            // Android mikrofonu vermeyince hata çıkmaz, dosyaya sessizlik yazılır; bunu en yüksek düzeyden anlıyoruz.
            scope.launch { while (true) { delay(500); recorder?.let { j.peak = maxOf(j.peak, loudness(it.maxAmplitude)) } } }
            if (j.untilCallEnds) scope.launch { callEnd(); stopSelf() }
        } catch (e: Exception) {
            recorder?.release(); recorder = null
            j.done.completeExceptionally(IllegalStateException("kayıt başlatılamadı: ${e.message}"))
            stopSelf()
        }
        started.mark(id)
        return START_NOT_STICKY
    }

    private fun loudness(amplitude: Int) = if (amplitude <= 0) 0 else ((20 * log10(amplitude / 32767.0) + 70) / 70 * 100).toInt().coerceIn(1, 100)

    /** Görüşme başlayana kadar en çok 10 saniye bekler, sonra bitişini kollar. */
    private suspend fun callEnd() {
        fun inCall() = Engine.facts.read("in_call") == "on"
        withTimeoutOrNull(10_000) { while (!inCall()) delay(300) } ?: return
        var quiet = 0
        while (quiet < 2) { delay(500); quiet = if (inCall()) 0 else quiet + 1 }
    }

    /** Süre dolunca, "Durdur" denince ve makro durdurulunca kayıt burada kapanır; o ana kadarki bölüm saklanır. */
    override fun onDestroy() {
        scope.cancel()
        val ok = recorder?.let { r -> runCatching { r.stop() }.isSuccess.also { r.release() } } ?: false
        file?.close()
        if (ok) job?.done?.complete(out!!.keep()) else { out?.drop(); job?.done?.completeExceptionally(IllegalStateException("kayıt alınamadı")) }
        super.onDestroy()
    }

    /** Ekran, servis mikrofonu açana kadar kapanmamalı. */
    class Started {
        private val ids = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
        private fun of(id: String) = ids.getOrPut(id) { CompletableDeferred() }
        fun mark(id: String) { of(id).complete(Unit) }
        suspend fun first(id: String?) { if (id != null) try { withTimeoutOrNull(10_000) { of(id).await() } } finally { ids.remove(id) } }
    }

    companion object { val started = Started() }
}
