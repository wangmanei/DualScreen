package com.dualscreen

import android.content.pm.ActivityInfo
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.net.wifi.p2p.WifiP2pDevice
import android.os.Bundle
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.widget.EditText
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.dualscreen.network.StreamClient
import com.dualscreen.network.WifiDirectManager

class DisplayActivity : AppCompatActivity() {

    private var mediaCodec: MediaCodec? = null
    private var streamClient: StreamClient? = null
    private var isPlaying = false
    private var isOrientationLocked = false
    private var useWifiDirect = true

    private lateinit var wifiDirect: WifiDirectManager
    private lateinit var videoSurface: SurfaceView
    private lateinit var overlayStatus: TextView
    private lateinit var ipInput: EditText
    private lateinit var btnConnect: MaterialButton
    private lateinit var btnRotate: ImageButton
    private lateinit var chipWiFiDirect: Chip
    private lateinit var chipLan: Chip
    private var discoveredPeers = mutableListOf<WifiP2pDevice>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_display)

        videoSurface = findViewById(R.id.video_surface)
        overlayStatus = findViewById(R.id.overlay_status)
        ipInput = findViewById(R.id.ip_input)
        btnConnect = findViewById(R.id.btn_connect)
        btnRotate = findViewById(R.id.btn_rotate)
        chipWiFiDirect = findViewById(R.id.chip_wifi_direct)
        chipLan = findViewById(R.id.chip_lan)

        setupWifiDirect()

        chipWiFiDirect.setOnClickListener {
            chipWiFiDirect.isChecked = true
            chipLan.isChecked = false
            useWifiDirect = true
            ipInput.visibility = View.GONE
            btnConnect.text = "搜索设备"
        }

        chipLan.setOnClickListener {
            chipLan.isChecked = true
            chipWiFiDirect.isChecked = false
            useWifiDirect = false
            ipInput.visibility = View.VISIBLE
            btnConnect.text = getString(R.string.connect)
        }

        btnRotate.alpha = 0.5f
        btnRotate.setOnClickListener { toggleOrientation() }
        btnRotate.setOnLongClickListener {
            if (isOrientationLocked) {
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                isOrientationLocked = false
                btnRotate.alpha = 0.5f
                Toast.makeText(this, "已解锁自动旋转", Toast.LENGTH_SHORT).show()
            }
            true
        }

        btnConnect.setOnClickListener {
            if (isPlaying) {
                disconnect()
            } else if (useWifiDirect) {
                wifiDirect.discoverPeers()
                overlayStatus.visibility = View.VISIBLE
                overlayStatus.text = "搜索附近设备..."
            } else {
                val ip = ipInput.text.toString().trim()
                if (ip.isEmpty()) {
                    Toast.makeText(this, "请输入主机的 IP 地址", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                connectStream(ip)
            }
        }

        videoSurface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) { initDecoder(h.surface) }
            override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, h: Int) {}
            override fun surfaceDestroyed(h: SurfaceHolder) { releaseDecoder() }
        })
    }

    private fun setupWifiDirect() {
        wifiDirect = WifiDirectManager(this).also {
            it.listener = object : WifiDirectManager.Listener {
                override fun onPeersUpdated(peers: List<WifiP2pDevice>) {
                    discoveredPeers = peers.toMutableList()
                    if (peers.isNotEmpty()) {
                        showPeerSelection(peers)
                    }
                }

                override fun onConnected(ownerIp: java.net.InetAddress?, isOwner: Boolean) {
                    if (!isOwner && ownerIp != null) {
                        runOnUiThread {
                            overlayStatus.text = "已连接，正在接收画面..."
                            connectStream(ownerIp.hostAddress ?: "192.168.49.1")
                        }
                    }
                }

                override fun onDisconnected() {
                    runOnUiThread {
                        if (isPlaying) disconnect()
                    }
                }

                override fun onError(msg: String) {
                    runOnUiThread {
                        Toast.makeText(this@DisplayActivity, msg, Toast.LENGTH_SHORT).show()
                        overlayStatus.visibility = View.GONE
                    }
                }
            }
        }
    }

    private fun showPeerSelection(peers: List<WifiP2pDevice>) {
        val names = peers.map { "${it.deviceName} (${it.deviceAddress.take(8)}...)" }.toTypedArray()
        runOnUiThread {
            AlertDialog.Builder(this)
                .setTitle("选择主机")
                .setItems(names) { _, which ->
                    wifiDirect.connect(peers[which])
                    overlayStatus.visibility = View.VISIBLE
                    overlayStatus.text = "连接中..."
                    wifiDirect.stopDiscovery()
                }
                .setCancelable(true)
                .show()
        }
    }

    private fun toggleOrientation() {
        val current = resources.configuration.orientation
        requestedOrientation = if (current == android.content.res.Configuration.ORIENTATION_LANDSCAPE)
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        else
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        isOrientationLocked = true
        btnRotate.alpha = 1.0f
        Toast.makeText(this, "已锁定方向", Toast.LENGTH_SHORT).show()
    }

    private fun initDecoder(surface: android.view.Surface) {
        try {
            val fmt = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, 960, 1600)
            fmt.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            mediaCodec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            mediaCodec?.configure(fmt, surface, null, 0)
            mediaCodec?.start()
        } catch (e: Exception) {
            Toast.makeText(this, "解码器初始化失败", Toast.LENGTH_SHORT).show()
        }
    }

    private fun releaseDecoder() {
        try { mediaCodec?.stop(); mediaCodec?.release() } catch (_: Exception) {}
        mediaCodec = null
    }

    private fun connectStream(host: String) {
        btnConnect.isEnabled = false

        streamClient = StreamClient(
            host = host, port = Constants.PORT,
            onFrame = { data -> decodeFrame(data) },
            onConnected = {
                runOnUiThread {
                    isPlaying = true
                    overlayStatus.visibility = View.GONE
                    btnConnect.text = getString(R.string.stop_display)
                    btnConnect.isEnabled = true
                    Toast.makeText(this, "双屏联动已建立！✓", Toast.LENGTH_SHORT).show()
                }
            },
            onDisconnected = {
                runOnUiThread {
                    isPlaying = false
                    overlayStatus.visibility = View.VISIBLE
                    overlayStatus.text = getString(R.string.disconnected)
                    btnConnect.text = if (useWifiDirect) "搜索设备" else getString(R.string.connect)
                    btnConnect.isEnabled = true
                }
            }
        )
        streamClient?.connect()
    }

    private fun disconnect() {
        streamClient?.disconnect()
        wifiDirect.removeGroup()
        isPlaying = false
        overlayStatus.visibility = View.VISIBLE
        overlayStatus.text = getString(R.string.disconnected)
        btnConnect.text = if (useWifiDirect) "搜索设备" else getString(R.string.connect)
    }

    private fun decodeFrame(data: ByteArray) {
        val codec = mediaCodec ?: return
        try {
            val idx = codec.dequeueInputBuffer(10000)
            if (idx >= 0) {
                val buf = codec.getInputBuffer(idx) ?: return
                buf.clear(); buf.put(data)
                codec.queueInputBuffer(idx, 0, data.size, System.nanoTime() / 1000, 0)
            }
            val info = MediaCodec.BufferInfo()
            var out = codec.dequeueOutputBuffer(info, 10000)
            while (out >= 0) {
                codec.releaseOutputBuffer(out, true)
                out = codec.dequeueOutputBuffer(info, 0)
            }
        } catch (_: Exception) {}
    }

    override fun onResume() {
        super.onResume()
        wifiDirect.register()
    }

    override fun onPause() {
        super.onPause()
        wifiDirect.unregister()
    }

    override fun onDestroy() {
        disconnect()
        releaseDecoder()
        wifiDirect.removeGroup()
        super.onDestroy()
    }
}
