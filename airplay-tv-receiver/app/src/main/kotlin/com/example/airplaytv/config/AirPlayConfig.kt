package com.example.airplaytv.config

object AirPlayConfig {

    /** Porta unica para HTTP de controle (airplay) E RTSP (raop) - modelo UxPlay. */
    const val CONTROL_PORT = 7000

    const val TYPE_AIRPLAY = "_airplay._tcp.local."
    const val TYPE_RAOP = "_raop._tcp.local."

    /**
     * Mascara de capabilities do _airplay._tcp.
     * Mesma mascara usada por AppleTV5,2 e pelos receptores open-source (UxPlay/RPiPlay):
     * anuncia video, espelhamento, audio, slideshow, metadados, VPP...
     * Se o iPhone nao listar o TV, teste com "0x4E5" (AirPlay 1 classico).
     */
    const val AIRPLAY_FEATURES = "0x5A7FFFF7,0x1E"

    const val MODEL = "AppleTV5,2"
    const val SRC_VERS = "220.68"   // versao do protocolo AirPlay anunciada
    const val PROTO_VERS = 2

    /**
     * et=0 -> NENHUMA criptografia de audio anunciada.
     * O cliente iOS escolhe o melhor tipo comum; ao oferecer so 0 evitamos o
     * caminho FairPlay (/fp-setup) na fase inicial.
     * Roadmap: et=3,4 exige implementar FairPlay - ver README.
     */
    const val RAOP_ET = "0"

    /** cn = codecs de audio aceitos (0..3). Vide observacao no AudioPipeline. */
    const val RAOP_CN = "0,1,2,3"
}
