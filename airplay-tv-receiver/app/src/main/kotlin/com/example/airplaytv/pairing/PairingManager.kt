package com.example.airplaytv.pairing

import android.util.Base64
import com.example.airplaytv.crypto.ChaCha20Poly1305
import com.example.airplaytv.crypto.Hkdf
import com.example.airplaytv.discovery.DeviceIdentity
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.generators.X25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import org.bouncycastle.crypto.params.KeyGenerationParameters
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import org.bouncycastle.crypto.signers.Ed25519Signer
import java.security.SecureRandom

/**
 * POST /pair-verify — HAP pair-verify do AirPlay 2.
 *
 * Fluxo (verificado contra shairport-sync pair_ap e airplay-cli ap2_hap.c):
 *   M1 (cliente): STATE=1 + PUBLIC_KEY  (X25519 efemero do cliente)
 *   M2 (nós):     STATE=2 + PUBLIC_KEY  (nosso efemero)
 *                 + ENCRYPTED{ IDENTIFIER + SIGNATURE }
 *                 key = HKDF-SHA512(shared, "Pair-Verify-Encrypt-Salt",
 *                                           "Pair-Verify-Encrypt-Info")
 *                 nonce = 4 zeros + "PV-Msg02"
 *                 assinatura Ed25519 sobre: nossoPubEfemero || nossoId || pubEfemeroCliente
 *   M3 (cliente): STATE=3 + ENCRYPTED{ IDENTIFIER + SIGNATURE } (nonce "PV-Msg03")
 *   M4 (nós):     STATE=4
 *   Depois: chaves de framing do canal de controle:
 *                 HKDF-SHA512(shared, "Control-Salt",
 *                             "Control-Read-Encryption-Key"/"Control-Write-Encryption-Key")
 *
 * Limitacao declarada: nao verificamos a assinatura de M3, pois exigiria um
 * banco de pareamentos (o cliente so e confiavel apos um /pair-setup gravado).
 * O AEAD de M3 ja prova que o cliente derivou o mesmo segredo X25519.
 */
class PairingManager(
    private val identity: DeviceIdentity,
    private val log: (String) -> Unit = {}
) {
    @Volatile
    var verified = false
        private set

    /** Segredo X25519 compartilhado (tambem usado como chave de audio no AP2). */
    var sharedSecret: ByteArray? = null
        private set

    var controlReadKey: ByteArray? = null
        private set
    var controlWriteKey: ByteArray? = null
        private set

    private var clientEphPub: ByteArray? = null
    private var serverEphPub: ByteArray? = null
    private var verifyKey: ByteArray? = null

    private val idBytes: ByteArray get() = identity.deviceId.toByteArray(Charsets.UTF_8)

    /** @return corpo TLV da resposta, ou null se a mensagem nao for tratavel. */
    fun handleVerify(body: ByteArray): ByteArray? {
        val tlv = try {
            Tlv8.decode(body)
        } catch (t: Throwable) {
            log("pair-verify: TLV invalido (${body.size} B): ${hex(body, 64)}")
            return null
        }
        val state = Tlv8.stateOf(tlv)
        log("pair-verify M1/M3 state=$state body=${hex(body, 96)}")
        return when (state) {
            1 -> stepTwo(tlv)
            3 -> stepFour(tlv)
            else -> {
                log("pair-verify: state desconhecido $state")
                null
            }
        }
    }

    // ------------------------------------------------------------------- M2
    private fun stepTwo(tlv: Map<Byte, ByteArray>): ByteArray? {
        val clientPub = tlv[Tlv8.PUBLIC_KEY]
        if (clientPub == null || clientPub.size != 32) {
            log("pair-verify M1 sem PUBLIC_KEY valido")
            return null
        }

        // efemero X25519 nosso
        val gen = X25519KeyPairGenerator()
        gen.init(KeyGenerationParameters(SecureRandom(), 255))
        val eph = gen.generateKeyPair()
        val ephPriv = eph.private as X25519PrivateKeyParameters
        val ephPub = (eph.public as X25519PublicKeyParameters).encoded

        val clientParams = X25519PublicKeyParameters(clientPub, 0)
        val shared = ByteArray(32)
        X25519Agreement().apply {
            init(ephPriv)
            calculateSecret(clientParams, shared, 0)
        }

        val vk = Hkdf.sha512(
            shared, "Pair-Verify-Encrypt-Salt", "Pair-Verify-Encrypt-Info", 32
        )

        // assinatura: nossoPubEfemero || nossoId || pubEfemeroCliente
        val info = ephPub + idBytes + clientPub
        val sig = Ed25519Signer().apply {
            init(true, Ed25519PrivateKeyParameters(identity.privateKey, 0))
            update(info, 0, info.size)
        }.generateSignature()

        val sub = Tlv8.encode(
            Tlv8.IDENTIFIER to idBytes,
            Tlv8.SIGNATURE to sig
        )
        val enc = ChaCha20Poly1305.encrypt(vk, ChaCha20Poly1305.hapNonce("PV-Msg02"), sub)

        clientEphPub = clientPub
        serverEphPub = ephPub
        verifyKey = vk
        sharedSecret = shared
        log("pair-verify M2 enviado (sig=${sig.size}B enc=${enc.size}B)")

        return Tlv8.encodeState(2, Tlv8.PUBLIC_KEY to ephPub, Tlv8.ENCRYPTED to enc)
    }

    // ------------------------------------------------------------------- M4
    private fun stepFour(tlv: Map<Byte, ByteArray>): ByteArray? {
        val vk = verifyKey
        val enc = tlv[Tlv8.ENCRYPTED]
        if (vk == null || enc == null) {
            log("pair-verify M3 sem estado prévio/ENCRYPTED")
            return null
        }
        val dec = ChaCha20Poly1305.decrypt(vk, ChaCha20Poly1305.hapNonce("PV-Msg03"), enc)
        if (dec == null) {
            log("pair-verify M3: tag AEAD invalida (ECDH divergente?)")
            return Tlv8.encodeState(3, Tlv8.ERROR to byteArrayOf(0x02))  // authentication failed
        }
        val sub = Tlv8.decode(dec)
        log(
            "pair-verify M3 OK id=${sub[Tlv8.IDENTIFIER]?.let { String(it) } ?: "-"} " +
                    "sig=${sub[Tlv8.SIGNATURE]?.size ?: 0}B (assinatura do cliente nao verificada: sem DB de pareamentos)"
        )

        val shared = sharedSecret ?: return null
        controlReadKey = Hkdf.sha512(shared, "Control-Salt", "Control-Read-Encryption-Key", 32)
        controlWriteKey = Hkdf.sha512(shared, "Control-Salt", "Control-Write-Encryption-Key", 32)
        verified = true
        log("pair-verify concluido: canal de controle passa a usar ChaCha20-Poly1305")
        return Tlv8.encodeState(4)
    }

    private fun hex(b: ByteArray, max: Int): String =
        b.take(max).joinToString(" ") { "%02X".format(it) } + if (b.size > max) " …" else ""

    @Suppress("unused")
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.NO_WRAP)
}
