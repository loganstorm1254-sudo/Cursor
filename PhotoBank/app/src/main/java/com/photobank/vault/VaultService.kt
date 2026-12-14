package com.photobank.vault

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import java.net.Inet4Address
import java.net.NetworkInterface

class VaultService : Service() {
    private var server: BankServer? = null
    private var tunnel: CloudTunnel? = null
    private var announcer: BankAnnouncer? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopBank()
            stopSelf()
            return START_NOT_STICKY
        }
        val prefs = getSharedPreferences("photobank", MODE_PRIVATE)
        val pin = intent?.getStringExtra(EXTRA_PIN)?.ifBlank { null } ?: prefs.getString("pin", "").orEmpty()
        if (pin.isNotBlank()) prefs.edit().putString("pin", pin).apply()
        startForeground(7, notification())
        if (server != null) return START_STICKY
        if (wakeLock?.isHeld != true) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "photobank:upload")
                .also { it.acquire() }
        }
        Thread {
            try {
                publish(STATUS_STARTING, "", "")
                val bank = BankServer(this, { pin }) { name ->
                    lastFile = name
                    publish(STATUS_LIVE, cloudUrl, localUrl)
                }
                bank.start()
                server = bank
                localUrl = "http://${localAddress()}:${BankProtocol.PORT}"
                val cloud = CloudTunnel()
                cloudUrl = cloud.open(BankProtocol.PORT)
                tunnel = cloud
                val announce = BankAnnouncer()
                announce.publish(pin, cloudUrl, localUrl)
                announcer = announce
                publish(STATUS_LIVE, cloudUrl, localUrl)
            } catch (error: Exception) {
                publish(error.message ?: "Bank failed to start", cloudUrl, localUrl)
                stopBank()
                stopSelf()
            }
        }.start()
        return START_STICKY
    }

    override fun onDestroy() {
        stopBank()
        super.onDestroy()
    }

    private fun stopBank() {
        announcer?.close()
        tunnel?.close()
        server?.stop()
        announcer = null
        tunnel = null
        server = null
        cloudUrl = ""
        if (wakeLock?.isHeld == true) wakeLock?.release()
        wakeLock = null
        publish(STATUS_IDLE, "", "")
    }

    private fun publish(status: String, cloud: String, local: String) {
        sendBroadcast(
            Intent(ACTION_STATE)
                .setPackage(packageName)
                .putExtra(EXTRA_STATUS, status)
                .putExtra(EXTRA_CLOUD, cloud)
                .putExtra(EXTRA_LOCAL, local)
                .putExtra(EXTRA_FILE, lastFile),
        )
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.channel), NotificationManager.IMPORTANCE_LOW),
            )
        }
        val builder = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder(this, CHANNEL)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setContentTitle(getString(R.string.notify_title))
            .setContentText(getString(R.string.notify_text))
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setOngoing(true)
            .build()
    }

    private fun localAddress(): String {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return "127.0.0.1"
        for (network in interfaces) {
            if (!network.isUp || network.isLoopback) continue
            for (address in network.inetAddresses) {
                if (address is Inet4Address && !address.isLoopbackAddress) return address.hostAddress ?: continue
            }
        }
        return "127.0.0.1"
    }

    companion object {
        const val ACTION_STOP = "com.photobank.vault.STOP"
        const val ACTION_STATE = "com.photobank.vault.STATE"
        const val EXTRA_PIN = "pin"
        const val EXTRA_STATUS = "status"
        const val EXTRA_CLOUD = "cloud"
        const val EXTRA_LOCAL = "local"
        const val EXTRA_FILE = "file"
        const val STATUS_IDLE = "Bank is stopped"
        const val STATUS_STARTING = "Opening the cloud link…"
        const val STATUS_LIVE = "Bank is open"
        private const val CHANNEL = "photobank"
        @Volatile var cloudUrl: String = ""
        @Volatile var localUrl: String = ""
        @Volatile var lastFile: String = ""
    }
}
