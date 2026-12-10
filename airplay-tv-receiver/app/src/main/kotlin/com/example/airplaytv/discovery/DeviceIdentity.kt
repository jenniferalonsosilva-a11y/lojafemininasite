package com.example.airplaytv.discovery

import android.content.Context
import android.provider.Settings
import android.util.Base64
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.jce.provider.BouncyCastleProvider
import java.security.MessageDigest
import java.security.Security

/**
 * Identidade estavel do receptor:
 *  - deviceId: formato MAC "AA:BB:CC:DD:EE:FF" (TXT deviceid)
 *  - raopId:   MAC sem separadores e com bytes INVERTIDOS (nome de instancia
 *              do _raop._tcp: "<raopId>@<nomeDoTV>")
 *  - publicKey: chave **Ed25519** de longa duracao (TXT pk= e /info pk).
 *                O AirPlay 2 usa Ed25519 como identidade — e com ela que o
 *                M2 do pair-verify e assinado.
 *
 * A seed Ed25519 e derivada de ANDROID_ID (SHA-256), logo a identidade e
 * estavel entre reinicios sem precisar persistir nada.
 */
class DeviceIdentity private constructor(
    val deviceId: String,
    val raopId: String,
    /** seed Ed25519 de 32 bytes (privada) */
    val privateKey: ByteArray,
    /** chave publica Ed25519 de 32 bytes (publicada em pk=) */
    val publicKey: ByteArray
) {
    val publicKeyBase64: String
        get() = Base64.encodeToString(publicKey, Base64.NO_WRAP)

    companion object {
        init {
            if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
                Security.addProvider(BouncyCastleProvider())
            }
        }

        fun from(context: Context): DeviceIdentity {
            val seed = Settings.Secure.getString(
                context.contentResolver, Settings.Secure.ANDROID_ID
            ) ?: "airplaytv-default"

            val md5 = MessageDigest.getInstance("MD5")
                .digest(seed.toByteArray(Charsets.UTF_8))

            val deviceId = (0 until 6).joinToString(":") { "%02X".format(md5[it]) }
            val raopId = (5 downTo 0).joinToString("") { "%02X".format(md5[it]) }

            // seed deterministica -> mesma identidade a cada execucao
            val edSeed = MessageDigest.getInstance("SHA-256")
                .digest(seed.toByteArray(Charsets.UTF_8) + "AirPlayTV-Ed25519".toByteArray())
            val edPriv = Ed25519PrivateKeyParameters(edSeed, 0)
            val edPub = edPriv.generatePublicKey().encoded

            return DeviceIdentity(
                deviceId = deviceId,
                raopId = raopId,
                privateKey = edSeed,
                publicKey = edPub
            )
        }
    }
}
