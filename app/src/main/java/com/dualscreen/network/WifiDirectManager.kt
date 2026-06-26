package com.dualscreen.network

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.NetworkInfo
import android.net.wifi.p2p.WifiP2pConfig
import android.net.wifi.p2p.WifiP2pDevice
import android.net.wifi.p2p.WifiP2pDeviceList
import android.net.wifi.p2p.WifiP2pInfo
import android.net.wifi.p2p.WifiP2pManager
import android.os.Looper
import java.net.InetAddress

class WifiDirectManager(private val context: Context) {

    private val manager: WifiP2pManager =
        context.getSystemService(Context.WIFI_P2P_SERVICE) as WifiP2pManager
    private val channel: WifiP2pManager.Channel =
        manager.initialize(context, Looper.getMainLooper(), null)

    private val receiver = P2pBroadcastReceiver()
    private var isRegistered = false

    var listener: Listener? = null

    interface Listener {
        fun onPeersUpdated(peers: List<WifiP2pDevice>)
        fun onConnected(ownerIp: InetAddress?, isOwner: Boolean)
        fun onDisconnected()
        fun onError(message: String)
    }

    fun register() {
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(WifiP2pManager.WIFI_P2P_STATE_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION)
            addAction(WifiP2pManager.WIFI_P2P_THIS_DEVICE_CHANGED_ACTION)
        }
        context.registerReceiver(receiver, filter)
        isRegistered = true
    }

    fun unregister() {
        if (!isRegistered) return
        context.unregisterReceiver(receiver)
        isRegistered = false
    }

    /** Host: create a group and wait for client to join */
    fun createGroup() {
        manager.createGroup(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() { listener?.onConnected(null, true) }
            override fun onFailure(reason: Int) {
                listener?.onError("创建群组失败 ($reason)")
                // If group already exists, try to request connection info
                manager.requestConnectionInfo(channel) { info ->
                    if (info.groupFormed) {
                        listener?.onConnected(info.groupOwnerAddress, info.isGroupOwner)
                    }
                }
            }
        })
    }

    /** Display: discover nearby peers */
    fun discoverPeers() {
        manager.discoverPeers(channel, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {}
            override fun onFailure(reason: Int) {
                listener?.onError("搜索设备失败 ($reason)")
            }
        })
    }

    /** Display: connect to a specific device */
    fun connect(device: WifiP2pDevice) {
        val config = WifiP2pConfig().apply {
            deviceAddress = device.deviceAddress
            wps.setup = WifiP2pConfig.WpsInfo.PBC
        }
        manager.connect(channel, config, object : WifiP2pManager.ActionListener {
            override fun onSuccess() {}
            override fun onFailure(reason: Int) {
                listener?.onError("连接失败 ($reason)")
            }
        })
    }

    /** Display: stop discovering */
    fun stopDiscovery() {
        manager.stopPeerDiscovery(channel, null)
    }

    /** Clean up group (host) */
    fun removeGroup() {
        manager.removeGroup(channel, null)
    }

    private inner class P2pBroadcastReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                WifiP2pManager.WIFI_P2P_PEERS_CHANGED_ACTION -> {
                    val peerList = intent.getParcelableExtra<WifiP2pDeviceList>(
                        WifiP2pManager.EXTRA_P2P_DEVICE_LIST
                    )
                    val peers = peerList?.deviceList?.toList() ?: emptyList()
                    listener?.onPeersUpdated(peers)
                }

                WifiP2pManager.WIFI_P2P_CONNECTION_CHANGED_ACTION -> {
                    val netInfo = intent.getParcelableExtra<NetworkInfo>(
                        WifiP2pManager.EXTRA_NETWORK_INFO
                    )
                    if (netInfo?.isConnected == true) {
                        manager.requestConnectionInfo(channel) { info ->
                            listener?.onConnected(
                                info.groupOwnerAddress, info.isGroupOwner
                            )
                        }
                    } else {
                        listener?.onDisconnected()
                    }
                }
            }
        }
    }
}
