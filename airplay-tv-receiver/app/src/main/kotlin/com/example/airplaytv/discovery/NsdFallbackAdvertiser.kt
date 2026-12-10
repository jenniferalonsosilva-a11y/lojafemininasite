package com.example.airplaytv.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.util.Log
import com.example.airplaytv.config.AirPlayConfig

/**
 * Fallback com o NSD nativo, como referencia/comparacao:
 *  - abaixo da API 34 NAO existe API publica para TXT record -> o iPhone em geral
 *    NAO lista o dispositivo porque deviceid/features/model/srcvers sao obrigatorios;
 *  - nao e possivel nomear a instancia "<ID>@<nome>" para _raop._tcp.
 * Use apenas para validar se o Android responde a queries do tipo.
 * NAO rode junto com MdnsAdvertiser para o mesmo tipo (conflito de responders).
 */
class NsdFallbackAdvertiser(private val context: Context) {

    private val nsd: NsdManager by lazy { context.getSystemService(NsdManager::class.java) }
    private var registered: NsdServiceInfo? = null

    fun start(deviceName: String, port: Int) {
        val info = NsdServiceInfo().apply {
            serviceName = deviceName
            serviceType = "_airplay._tcp"
            setPort(port)
        }
        if (Build.VERSION.SDK_INT >= 34) {
            // API 34+ adicionou suporte a TXT no NsdServiceInfo (confirmar o nome
            // exato do metodo na SDK 34: setTextRecord/setAttribute). Conteudo RFC 6763:
            //   deviceid=...,features=...,model=...,srcvers=...
            Log.d(TAG, "TXT record disponivel nesta API (montar manualmente)")
        } else {
            Log.w(TAG, "API < 34: TXT record indisponivel no NSD - iPhone provavelmente nao lista o TV")
        }
        nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(i: NsdServiceInfo) {
                registered = i
                Log.i(TAG, "NSD registrado: ${i.serviceName}")
            }
            override fun onRegistrationFailed(i: NsdServiceInfo, e: Int) {
                Log.e(TAG, "NSD failed $e")
            }
            override fun onServiceUnregistered(i: NsdServiceInfo) {}
            override fun onUnregistrationFailed(i: NsdServiceInfo, e: Int) {}
        })
    }

    fun stop() {
        registered?.let { runCatching { nsd.unregisterService(it) } }
        registered = null
    }

    private companion object {
        const val TAG = "NsdFallback"
    }
}
