package com.example.airplaytv.discovery

import android.content.Context
import android.net.wifi.WifiManager
import android.util.Log
import com.example.airplaytv.config.AirPlayConfig
import org.jmdns.JmDNS
import org.jmdns.ServiceInfo
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface

/**
 * Anuncia a TV na rede via mDNS com TXT records completos.
 *
 * Por que JmDNS e nao NsdManager?
 *  1) NsdManager so passou a aceitar TXT record na API 34 (Philips 32PHG6910 = API 30+);
 *  2) NSD nao permite nome de instancia "<ID>@<nome>" exigido pelo _raop._tcp;
 *  3) NSD nao suporta subtipos (ex.: _airplay._sub._mirroring._tcp).
 */
class MdnsAdvertiser(private val context: Context) {

    private var lock: WifiManager.MulticastLock? = null
    private var jmdns: JmDNS? = null

    fun start(identity: DeviceIdentity, deviceName: String) {
        acquireMulticastLock()
        Thread({
            try {
                val addr = localIpv4() ?: run {
                    Log.e(TAG, "Sem IPv4 utilizavel - verifique Wi-Fi/Ethernet do TV")
                    return@Thread
                }
                val dns = JmDNS.create(addr, deviceName)
                jmdns = dns

                // --------------- _airplay._tcp : porta 7000 (HTTP de controle) ---------------
                val airplayTxt = linkedMapOf(
                    "deviceid" to identity.deviceId,                    // obrigatorio
                    "features" to AirPlayConfig.AIRPLAY_FEATURES,       // obrigatorio
                    "model" to AirPlayConfig.MODEL,                     // obrigatorio
                    "srcvers" to AirPlayConfig.SRC_VERS,                // obrigatorio
                    "flags" to "0x4",
                    "vv" to "${AirPlayConfig.PROTO_VERS}",
                    "pk" to identity.publicKeyBase64,
                    "pw" to "false",                                    // sem senha de espelhamento
                    "gid" to identity.raopId,
                    "gc" to deviceName
                )
                dns.registerService(
                    ServiceInfo.create(
                        AirPlayConfig.TYPE_AIRPLAY, deviceName,
                        AirPlayConfig.CONTROL_PORT, 0, 0, airplayTxt
                    )
                )

                // --------------- _raop._tcp : mesma porta, e onde roda o RTSP ---------------
                val raopTxt = linkedMapOf(
                    "deviceid" to identity.deviceId,
                    "ch" to "2",                          // canais
                    "cn" to AirPlayConfig.RAOP_CN,        // codecs aceitos
                    "da" to "true",                       // digital audio
                    "et" to AirPlayConfig.RAOP_ET,        // 0 = sem criptografia (FairPlay fora)
                    "md" to "0,1,2",                      // metadata: texto, artwork, progresso
                    "sr" to "44100",
                    "ss" to "16",
                    "tp" to "UDP",                        // UDP e TCP interleaved aceitos no SETUP
                    "vn" to "13",
                    "vs" to AirPlayConfig.SRC_VERS,
                    "am" to AirPlayConfig.MODEL,
                    "sv" to "false",
                    "pw" to "false",
                    "pk" to identity.publicKeyBase64,
                    "sf" to "0x4",                        // source flags
                    "model" to AirPlayConfig.MODEL
                )
                val instanceName = "${identity.raopId}@$deviceName"
                dns.registerService(
                    ServiceInfo.create(
                        AirPlayConfig.TYPE_RAOP, instanceName,
                        AirPlayConfig.CONTROL_PORT, 0, 0, raopTxt
                    )
                )

                Log.i(
                    TAG, "Anunciando ${identity.deviceId} @ ${addr.hostAddress} " +
                            "airplay($deviceName) raop($instanceName) porta ${AirPlayConfig.CONTROL_PORT}"
                )
            } catch (t: Throwable) {
                Log.e(TAG, "Falha ao anunciar mDNS", t)
            }
        }, "mdns-advertiser").start()
    }

    fun stop() {
        try {
            jmdns?.unregisterAllServices()
            jmdns?.close()
        } catch (_: Throwable) {
        }
        jmdns = null
        lock?.let { if (it.isHeld) it.release() }
        lock = null
    }

    private fun acquireMulticastLock() {
        val wifi = context.applicationContext
            .getSystemService(Context.WIFI_SERVICE) as WifiManager
        lock = wifi.createMulticastLock("airplay-mdns").apply {
            setReferenceCounted(false)
            acquire()
        }
    }

    /** Interface com IP privado (wlan0/eth0), ignorando loopback e IPv6. */
    private fun localIpv4(): InetAddress? {
        val interfaces = try {
            NetworkInterface.getNetworkInterfaces()?.toList().orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val candidates = interfaces.filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .filter { !it.isLoopbackAddress }
        return candidates.firstOrNull { it.isSiteLocalAddress } ?: candidates.firstOrNull()
    }

    private companion object {
        const val TAG = "MdnsAdvertiser"
    }
}
