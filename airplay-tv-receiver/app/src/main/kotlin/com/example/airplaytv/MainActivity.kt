package com.example.airplaytv

import android.os.Bundle
import android.provider.Settings
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowManager
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.example.airplaytv.config.AirPlayConfig
import com.example.airplaytv.discovery.DeviceIdentity
import com.example.airplaytv.discovery.MdnsAdvertiser
import com.example.airplaytv.net.AirPlayServer
import java.net.Inet4Address
import java.net.NetworkInterface

class MainActivity : AppCompatActivity() {

    private lateinit var controller: StreamController
    private lateinit var advertiser: MdnsAdvertiser
    private lateinit var server: AirPlayServer
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        status = findViewById(R.id.status)
        val surface = findViewById<SurfaceView>(R.id.surface)

        controller = StreamController().also {
            it.onStatus = { s -> runOnUiThread { status.text = s } }
        }

        surface.holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(h: SurfaceHolder) {
                controller.attachSurface(h.surface)
            }

            override fun surfaceChanged(h: SurfaceHolder, format: Int, w: Int, height: Int) {}

            override fun surfaceDestroyed(h: SurfaceHolder) {
                controller.attachSurface(null)
            }
        })

        val identity = DeviceIdentity.from(this)
        val deviceName = deviceName()

        server = AirPlayServer(AirPlayConfig.CONTROL_PORT, controller, identity)
        advertiser = MdnsAdvertiser(this)

        server.start()
        advertiser.start(identity, deviceName)

        val ip = localIp() ?: "sem IP"
        status.text = "$deviceName\n$ip:${AirPlayConfig.CONTROL_PORT}\nAguardando conexao..."
    }

    private fun deviceName(): String {
        val custom = Settings.Secure.getString(contentResolver, "device_name")
        return ((custom ?: android.os.Build.MODEL).take(32)) + " (AirPlay)"
    }

    private fun localIp(): String? {
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val addrs = interfaces.filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { !it.isLoopbackAddress }
        return (addrs.firstOrNull { it.isSiteLocalAddress } ?: addrs.firstOrNull())?.hostAddress
    }

    override fun onDestroy() {
        advertiser.stop()
        server.stop()
        controller.release()
        super.onDestroy()
    }
}
