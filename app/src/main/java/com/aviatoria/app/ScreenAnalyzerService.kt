package com.aviatoria.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.regex.Pattern

class ScreenAnalyzerService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var worker: HandlerThread? = null
    private var handler: Handler? = null
    private val recognizer by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
    private var processing = false
    private var lastFirstMultiplier: String? = null
    private var lastSignature = ""
    private var candidateSignature = ""
    private var candidateFirst = ""
    private var candidateRepeats = 0
    private var lastProcessedAt = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                   else intent?.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        createNotificationChannel()
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setContentTitle("AVIATOR IA está lendo a tela")
            .setContentText("Reconhecendo os multiplicadores visíveis. Toque para voltar ao aplicativo.")
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(NOTIFICATION_ID, notification)

        try {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val activeProjection = manager.getMediaProjection(code, data)
            projection = activeProjection
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealMetrics(metrics)
            val width = metrics.widthPixels
            val height = metrics.heightPixels
            val density = metrics.densityDpi
            worker = HandlerThread("aviator-screen-ocr").also { it.start() }
            handler = Handler(worker!!.looper)
            reader = ImageReader.newInstance(width, height, ImageFormat.YUV_420_888, 2)
            reader!!.setOnImageAvailableListener({ source ->
                val now = System.currentTimeMillis()
                if (!processing && now - lastProcessedAt >= 1200) {
                    val image = source.acquireLatestImage()
                    if (image != null) {
                        processing = true
                        lastProcessedAt = now
                        try {
                            val bitmap = imageToBitmap(image)
                            image.close()
                            if (bitmap != null) recognizeTopBar(bitmap)
                            else processing = false
                        } catch (_: Exception) {
                            try { image.close() } catch (_: Exception) {}
                            processing = false
                        }
                    }
                } else {
                    try { source.acquireLatestImage()?.close() } catch (_: Exception) {}
                }
            }, handler)
            activeProjection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
            }, handler)
            virtualDisplay = activeProjection.createVirtualDisplay(
                "AviatorIA-Capture", width, height, density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader!!.surface, null, handler
            )
            saveStatus("Leitura ativa. Abra o jogo e mantenha a faixa de multiplicadores visível.")
        } catch (e: Exception) {
            saveStatus("Não foi possível iniciar a captura: ${e.message ?: "erro do Android"}.")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun recognizeTopBar(bitmap: Bitmap) {
        val cropHeight = (bitmap.height * 0.48f).toInt().coerceAtLeast(1)
        val top = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, cropHeight)
        val input = InputImage.fromBitmap(top, 0)
        recognizer.process(input)
            .addOnSuccessListener { result ->
                val candidates = mutableListOf<Pair<Int, String>>()
                val pattern = Pattern.compile("(?i)([0-9]{1,4}(?:[.,][0-9]{1,2})?)\\s*x")
                for (block in result.textBlocks) {
                    for (line in block.lines) {
                        val bounds = line.boundingBox ?: continue
                        if (bounds.top > cropHeight * 0.95) continue
                        val matcher = pattern.matcher(line.text.replace(" ", ""))
                        while (matcher.find()) {
                            val normalized = matcher.group(1).replace(',', '.')
                            val value = normalized.toDoubleOrNull()
                            if (value != null && value >= 1.0 && value <= 100000.0) {
                                candidates.add(bounds.left to String.format(Locale.US, "%.2f", value))
                            }
                        }
                    }
                }
                val ordered = candidates.sortedBy { it.first }.map { it.second }
                if (ordered.isNotEmpty()) {
                    val signature = ordered.joinToString("|")
                    val first = ordered.first()
                    if (lastSignature.isEmpty()) {
                        lastSignature = signature
                        lastFirstMultiplier = first
                        saveStatus("Faixa localizada. Aguardando a próxima rodada para registrar um novo multiplicador.")
                        return@addOnSuccessListener
                    }
                    if (signature == lastSignature) {
                        candidateSignature = ""
                        candidateRepeats = 0
                    } else {
                        if (candidateSignature == signature) {
                            candidateRepeats++
                        } else {
                            candidateSignature = signature
                            candidateFirst = first
                            candidateRepeats = 1
                        }
                        if (candidateRepeats >= 2) {
                            appendMultiplier(candidateFirst.toDouble())
                            lastFirstMultiplier = candidateFirst
                            lastSignature = candidateSignature
                            saveStatus("Multiplicador reconhecido: ${candidateFirst}x. Resultado salvo automaticamente.")
                            candidateSignature = ""
                            candidateRepeats = 0
                        }
                    }
                }
            }
            .addOnFailureListener { saveStatus("A faixa ainda não foi reconhecida. Mantenha os multiplicadores visíveis.") }
            .addOnCompleteListener {
                top.recycle()
                bitmap.recycle()
                processing = false
            }
    }

    private fun appendMultiplier(value: Double) {
        val prefs = getSharedPreferences("aviator_stats", MODE_PRIVATE)
        val history = try { JSONArray(prefs.getString("history", "[]")) } catch (_: Exception) { JSONArray() }
        if (history.length() >= 500) {
            val trimmed = JSONArray()
            for (i in (history.length() - 499) until history.length()) trimmed.put(history.getDouble(i))
            trimmed.put(value)
            prefs.edit().putString("history", trimmed.toString()).apply()
        } else {
            history.put(value)
            prefs.edit().putString("history", history.toString()).apply()
        }
        val all = (0 until history.length()).map { history.getDouble(it) }
        val recent = all.takeLast(20)
        val reached3x = recent.count { it >= 3.0 }
        val rate = if (recent.isEmpty()) 0 else reached3x * 100 / recent.size
        val now = System.currentTimeMillis()
        // A new recognized multiplier ends the previous alert.
        val patternFound = hasHistoricalSimilarSequence(all)
        val editor = prefs.edit()
            .putBoolean("pattern_banner_active", false)
            .putLong("pattern_banner_until", 0L)
            .putLong("auto_last_seen", now)
            .putString("auto_pattern_status", "Análise contínua: ${recent.size} resultados recentes; ${reached3x} chegaram a 3,00x ou mais (${rate}%). Isso descreve o histórico e não prevê a próxima rodada.")
        if (patternFound) {
            editor.putString("pattern_banner_message", "PADRÃO HISTÓRICO DETECTADO")
                .putString("pattern_banner_last_candle", String.format(Locale.US, "%.2f", value) + "x")
                .putBoolean("pattern_banner_active", true)
                .putLong("pattern_banner_until", now + 45000L)
                .putString("pattern_banner_note", "Sequência semelhante no histórico. Isto não é previsão nem indicação de aposta.")
        }
        editor.apply()
    }

    // Compara faixas de multiplicadores, não tenta prever o próximo resultado.
    private fun hasHistoricalSimilarSequence(values: List<Double>): Boolean {
        if (values.size < 6) return false
        fun band(v: Double): Int = when {
            v < 2.0 -> 0
            v < 3.0 -> 1
            v < 5.0 -> 2
            v < 10.0 -> 3
            else -> 4
        }
        val start = values.size - 3
        val current = (start until values.size).map { band(values[it]) }
        for (i in 0 until start - 2) {
            val previous = (i until i + 3).map { band(values[it]) }
            if (current == previous) return true
        }
        return false
    }

    private fun saveStatus(message: String) {
        getSharedPreferences("aviator_stats", MODE_PRIVATE).edit().putString("capture_status", message).apply()
    }

    private fun imageToBitmap(image: Image): Bitmap? {
        val width = image.width
        val height = image.height
        val y = image.planes[0]
        val u = image.planes[1]
        val v = image.planes[2]
        val nv21 = ByteArray(width * height * 3 / 2)
        val yBuffer = y.buffer.duplicate()
        val uBuffer = u.buffer.duplicate()
        val vBuffer = v.buffer.duplicate()
        var offset = 0
        for (row in 0 until height) {
            val rowStart = row * y.rowStride
            for (col in 0 until width) nv21[offset++] = yBuffer.get(rowStart + col)
        }
        for (row in 0 until height / 2) {
            val uRow = row * u.rowStride
            val vRow = row * v.rowStride
            for (col in 0 until width / 2) {
                nv21[offset++] = vBuffer.get(vRow + col * v.pixelStride)
                nv21[offset++] = uBuffer.get(uRow + col * u.pixelStride)
            }
        }
        val out = ByteArrayOutputStream()
        android.graphics.YuvImage(nv21, ImageFormat.NV21, width, height, null)
            .compressToJpeg(Rect(0, 0, width, height), 65, out)
        val bytes = out.toByteArray()
        return android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel(CHANNEL, "Leitura da tela", NotificationManager.IMPORTANCE_LOW)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        saveStatus("Leitura automática parada.")
        virtualDisplay?.release()
        reader?.close()
        projection?.stop()
        worker?.quitSafely()
        recognizer.close()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.aviatoria.app.STOP_CAPTURE"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
        private const val CHANNEL = "aviator_screen_capture"
        private const val NOTIFICATION_ID = 836
    }
}
