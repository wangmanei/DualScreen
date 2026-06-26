package com.dualscreen.service

import android.app.*
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import com.dualscreen.Constants
import com.dualscreen.R

class ScreenCaptureService : Service() {

    companion object {
        var pendingResultCode = 0
        var pendingData: android.content.Intent? = null
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var mediaCodec: MediaCodec? = null
    private var streamingThread: Thread? = null
    private var isRunning = false
    private var streamServer: StreamServer? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: android.content.Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            Constants.ACTION_START_CAPTURE -> {
                startForeground(1001, createNotification("双屏联动运行中..."))
                startCapture()
            }
            Constants.ACTION_STOP_CAPTURE -> {
                stopCapture()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_STICKY
    }

    override fun onBind(intent: android.content.Intent?): IBinder? = null

    private fun startCapture() {
        val pm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        mediaProjection = pm.getMediaProjection(pendingResultCode, pendingData!!)

        val metrics = DisplayMetrics()
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        wm.defaultDisplay.getRealMetrics(metrics)

        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 960, 1600)
        format.setInteger(MediaFormat.KEY_COLOR_FORMAT,
            MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        format.setInteger(MediaFormat.KEY_BIT_RATE, Constants.BIT_RATE)
        format.setInteger(MediaFormat.KEY_FRAME_RATE, Constants.FRAME_RATE)
        format.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, Constants.I_FRAME_INTERVAL)

        mediaCodec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        mediaCodec?.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val inputSurface = mediaCodec?.inputSurface
        mediaCodec?.start()

        virtualDisplay = mediaProjection?.createVirtualDisplay(
            "DualScreen", 960, 1600, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            inputSurface, null, null
        )

        isRunning = true
        streamServer = StreamServer()
        streamServer?.start()

        streamingThread = Thread {
            val bufferInfo = MediaCodec.BufferInfo()
            while (isRunning) {
                try {
                    val idx = mediaCodec?.dequeueOutputBuffer(bufferInfo, 10000) ?: -1
                    if (idx >= 0) {
                        val buf = mediaCodec?.getOutputBuffer(idx) ?: continue
                        val data = ByteArray(bufferInfo.size)
                        buf.position(bufferInfo.offset)
                        buf.get(data)
                        streamServer?.broadcast(data)
                        mediaCodec?.releaseOutputBuffer(idx, false)
                    }
                } catch (_: Exception) {}
            }
        }.apply { start() }

        Toast.makeText(this, "画面采集已开始", Toast.LENGTH_SHORT).show()
    }

    private fun stopCapture() {
        isRunning = false
        streamServer?.stop()
        try { streamingThread?.join(2000) } catch (_: InterruptedException) {}
        try { virtualDisplay?.release() } catch (_: Exception) {}
        try { mediaCodec?.stop(); mediaCodec?.release() } catch (_: Exception) {}
        try { mediaProjection?.stop() } catch (_: Exception) {}
        mediaCodec = null; virtualDisplay = null; mediaProjection = null; streamServer = null
        Toast.makeText(this, "画面采集已停止", Toast.LENGTH_SHORT).show()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel("dual_channel", "双屏联动",
                NotificationManager.IMPORTANCE_LOW).apply { description = "投屏服务" }
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
    }

    private fun createNotification(text: String): Notification =
        NotificationCompat.Builder(this, "dual_channel")
            .setContentTitle("双屏联动").setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setPriority(NotificationCompat.PRIORITY_LOW).setOngoing(true).build()

    override fun onDestroy() { stopCapture(); super.onDestroy() }
}
