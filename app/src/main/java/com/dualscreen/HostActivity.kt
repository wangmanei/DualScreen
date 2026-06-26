package com.dualscreen

import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.projection.MediaProjectionManager
import android.net.wifi.p2p.WifiP2pDevice
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.dualscreen.network.WifiDirectManager
import com.dualscreen.service.ScreenCaptureService
import java.net.NetworkInterface

class HostActivity : AppCompatActivity() {

    private var isStreaming = false
    private var isOrientationLocked = false
    private var useWifiDirect = true
    private val REQUEST_MEDIA = 1000

    private lateinit var wifiDirect: WifiDirectManager
    private lateinit var statusText: TextView
    private lateinit var infoText: TextView
    private lateinit var infoIcon: TextView
    private lateinit var ipText: TextView
    private lateinit var btnStart: MaterialButton
    private lateinit var btnRotate: ImageButton
    private lateinit var chipWiFiDirect: Chip
    private lateinit var chipLan: Chip
    private var discoveredPeers = mutableListOf<WifiP2pDevice>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_host)

        statusText = findViewById(R.id.status)
        infoText = findViewById(R.id.info_text)
        infoIcon = findViewById(R.id.info_icon)
        ipText = findViewById(R.id.ip_address)
        btnStart = findViewById(R.id.btn_start)
        btnRotate = findViewById(R.id.btn_rotate)
        chipWiFiDirect = findViewById(R.id.chip_wifi_direct)
        chipLan = findViewById(R.id.chip_lan)

        setupWifiDirect()

        chipWiFiDirect.setOnClickListener {
            chipWiFiDirect.isChecked = true
            chipLan.isChecked = false
            useWifiDirect = true
            updateInfoForMode()
        }

        chipLan.setOnClickListener {
            chipLan.isChecked = true
            chipWiFiDirect.isChecked = false
            useWifiDirect = false
            updateInfoForMode()
        }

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

        btnStart.setOnClickListener {
            if (isStreaming) {
                stopStreaming()
            } else {
                if (useWifiDirect) {
                    wifiDirect.createGroup()
                } else {
                    requestCapture()
                }
            }
        }

        updateInfoForMode()
    }

    private fun setupWifiDirect() {
        wifiDirect = WifiDirectManager(this).also {
            it.listener = object : WifiDirectManager.Listener {
                override fun onPeersUpdated(peers: List<WifiP2pDevice>) {
                    discoveredPeers = peers.toMutableList()
                    if (peers.isEmpty()) {
                        infoText.text = "未发现设备，继续搜索中..."
                    } else {
                        showPeerSelection(peers)
                    }
                }

                override fun onConnected(ownerIp: java.net.InetAddress?, isOwner: Boolean) {
                    statusText.text = getString(R.string.connected)
                    statusText.setTextColor(0xFF4CAF50.toInt())
                    if (isOwner) {
                        infoText.text = "扩展屏已连接！\n正在启动投屏..."
                        ipText.text = "IP: ${ownerIp?.hostAddress ?: "192.168.49.1"}"
                        requestCapture()
                    }
                }

                override fun onDisconnected() {
                    statusText.text = getString(R.string.disconnected)
                    statusText.setTextColor(0xFF888888.toInt())
                }

                override fun onError(msg: String) {
                    Toast.makeText(this@HostActivity, msg, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun showPeerSelection(peers: List<WifiP2pDevice>) {
        if (!useWifiDirect || isStreaming) return
        val names = peers.map { "${it.deviceName} (${it.deviceAddress.take(8)}...)" }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("选择要连接的设备")
            .setItems(names) { _, which ->
                wifiDirect.connect(peers[which])
                infoText.text = "正在连接 ${peers[which].deviceName}..."
                wifiDirect.stopDiscovery()
            }
            .setCancelable(true)
            .show()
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

    private fun updateInfoForMode() {
        if (useWifiDirect) {
            infoIcon.text = "📶"
            infoText.text = "WiFi Direct 直连模式\n无需路由器，随时随地使用"
            ipText.visibility = View.GONE
            btnStart.text = "开启直连 · 等待连接"
        } else {
            infoIcon.text = "📡"
            infoText.text = "局域网模式\n两台手机需连同一 WiFi"
            ipText.visibility = View.VISIBLE
            updateIp()
            btnStart.text = getString(R.string.start_host)
        }
        if (!isStreaming) {
            statusText.text = getString(R.string.disconnected)
            statusText.setTextColor(0xFF888888.toInt())
        }
    }

    private fun requestCapture() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val pm = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(pm.createScreenCaptureIntent(), REQUEST_MEDIA)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_MEDIA && resultCode == RESULT_OK && data != null) {
            ScreenCaptureService.pendingResultCode = resultCode
            ScreenCaptureService.pendingData = data
            val intent = Intent(this, ScreenCaptureService::class.java).apply {
                action = Constants.ACTION_START_CAPTURE
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
            else startService(intent)

            isStreaming = true
            updateUI()
            val ip = if (useWifiDirect) "192.168.49.1" else getIp()
            Toast.makeText(this, "投屏中！\n扩展屏连接 IP: $ip", Toast.LENGTH_LONG).show()
        }
    }

    private fun stopStreaming() {
        startService(Intent(this, ScreenCaptureService::class.java).apply {
            action = Constants.ACTION_STOP_CAPTURE
        })
        wifiDirect.removeGroup()
        isStreaming = false
        updateUI()
    }

    private fun updateUI() {
        if (isStreaming) {
            btnStart.text = getString(R.string.stop_host)
            btnStart.setBackgroundColor(0xFFF44336.toInt())
            statusText.text = "投屏中..."
            statusText.setTextColor(0xFF4CAF50.toInt())
        } else {
            btnStart.text = if (useWifiDirect) "开启直连 · 等待连接"
            else getString(R.string.start_host)
            btnStart.setBackgroundColor(0xFF1A237E.toInt())
            statusText.text = getString(R.string.disconnected)
            statusText.setTextColor(0xFF888888.toInt())
        }
    }

    private fun updateIp() {
        ipText.text = "IP: ${getIp()}"
    }

    private fun getIp(): String {
        try {
            val ifaces = NetworkInterface.getNetworkInterfaces()
            while (ifaces.hasMoreElements()) {
                val ni = ifaces.nextElement()
                if (ni.isUp && !ni.isLoopback &&
                    (ni.name.contains("wlan") || ni.name.contains("eth"))) {
                    val addrs = ni.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr is java.net.Inet4Address && !addr.isLoopbackAddress)
                            return addr.hostAddress ?: "获取失败"
                    }
                }
            }
        } catch (_: Exception) {}
        return "未知"
    }

    override fun onResume() {
        super.onResume()
        wifiDirect.register()
        updateIp()
    }

    override fun onPause() {
        super.onPause()
        wifiDirect.unregister()
    }

    override fun onDestroy() {
        if (isStreaming) stopStreaming()
        wifiDirect.removeGroup()
        super.onDestroy()
    }
}
