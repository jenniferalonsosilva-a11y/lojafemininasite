# AirPlay TV — Receptor de espelhamento iOS para Android TV

Receptor para Smart TV Android/Google TV (testado como alvo: **Philips 32PHG6910/78**)
que se anuncia via mDNS/Bonjour e aceita o **espelhamento de tela nativo do iPhone**
(Central de Controle → Espelhar Tela), sem instalar nada no celular.

## Status

| Bloco | Arquivos | Status |
|---|---|---|
| Descoberta mDNS com TXT completos | `discovery/MdnsAdvertiser.kt` (JmDNS), `discovery/NsdFallbackAdvertiser.kt`, `discovery/DeviceIdentity.kt` | ✅ |
| HTTP de controle (`/info`, `/playback-info`, ...) | `http/ControlEndpoints.kt`, `net/PlistXml.kt` | ✅ |
| HAP pair-verify (X25519, Ed25519, HKDF-SHA512, ChaCha20-Poly1305) | `pairing/*`, `crypto/*` | ✅ |
| RTSP handshake + sessão | `rtsp/RtspSessionHandler.kt`, `rtsp/RtspMessage.kt` | ✅ |
| SDP (sprop-parameter-sets, rtpmap, fmtp) | `sdp/Sdp.kt` | ✅ |
| RTP (UDP + TCP interleaved), depacketizer H.264 | `rtp/*` | ✅ |
| RTCP (SR → RR com LSR/DLSR no `timing_port`) | `rtp/Rtcp.kt` | ✅ |
| Decodificação/renderização H.264 | `media/SpsParser.kt`, `media/VideoDecoder.kt`, `media/VideoPipeline.kt` | ✅ |
| Áudio AAC-LC → AudioTrack | `media/AudioPipeline.kt` | ⚠️ parcial (ver roadmap) |
| Servidor + orquestração | `net/AirPlayServer.kt`, `StreamController.kt`, `MainActivity.kt` | ✅ |

## Como compilar e rodar

1. Abra `airplay-tv-receiver/` no Android Studio (AGP 8.5 / Kotlin 1.9 / JDK 17).
2. Conecte o TV (ou emulador com rede) e rode a variante `debug`.
3. Na TV: `adb logcat -s MdnsAdvertiser AirPlayServer StreamController VideoPipeline`.
4. No log/status do app aparece IP e porta (7000).

Permissões: todas são *normal* (INTERNET, multicast, rede) — **nenhuma** permissão
em tempo de execução é necessária.

## Validação em etapas

### 1. Anúncio mDNS
```bash
dns-sd -B _airplay._tcp          # deve listar o nome do TV
dns-sd -L "<Nome> (AirPlay)" _airplay._tcp   # confere deviceid/features/model/srcvers
```

### 2. Pipeline de vídeo ponta a ponta (sem iPhone)
O `ffmpeg` como cliente RTSP publica de verdade (ANNOUNCE/SETUP/RECORD):
```bash
ffmpeg -re -i video.mp4 -an -c:v libx264 -profile:v baseline -level 3.1 \
  -tune zerolatency -g 15 -bf 0 -f rtsp -rtsp_transport udp rtsp://<IP_DA_TV>:7000/live

# variante TCP (RTP interleaved no socket RTSP):
ffmpeg -re -i video.mp4 -an -c:v libx264 -profile:v baseline -tune zerolatency \
  -g 15 -bf 0 -f rtsp -rtsp_transport tcp rtsp://<IP_DA_TV>:7000/live
```
Esperado no logcat: `ANNOUNCE: media=VIDEO` → `SETUP UDP/interleaved` →
`decodificador iniciado WxH` → `decodificando WxH` → vídeo em tela cheia.

### 3. iPhone
Central de Controle → Espelhar Tela → o TV aparece em ~5 s.
Se não aparecer:
* reinicie o Wi‑Fi do iPhone (cache mDNS de ~45 s);
* confirme `dns-sd -L` com TXT completo;
* TV e iPhone na **mesma VLAN**, com *client isolation* desligado;
* mantenha `MdnsAdvertiser` (JmDNS) e o NSD nativo mutuamente exclusivos.

### 4. Captura para refinar
`adb logcat` + Wireshark (`tcp.port == 7000`) comparado ao comportamento de um
Apple TV real é a forma de fechar detalhes de `Transport`, `Session`, `RTP-Info`.

## HAP pair-verify (AirPlay 2)

Implementado conforme `shairport-sync/pair_ap` e `music-assistant/airplay-cli`
(`ap2_hap.c`), com log de bytes crus de cada troca:

```
adb logcat -s HapPairing AirPlayServer
```

* TLV8: `STATE=0x06`, `PUBLIC_KEY=0x03`, `ENCRYPTED=0x05`, `IDENTIFIER=0x01`,
  `SIGNATURE=0x0A` (numeração HAP, **não** a de HomeKit genérico);
* chave da sessão: `HKDF-SHA512(shared, "Pair-Verify-Encrypt-Salt",
  "Pair-Verify-Encrypt-Info")`; nonces = 4 zeros + `"PV-Msg02"`/`"PV-Msg03"`;
* assinatura M2 = Ed25519 de longa duração (o `pk` publicado no TXT e em
  `/info` agora é **Ed25519**, derivado estavelmente de `ANDROID_ID`);
* após o M4 o canal de controle passa a usar frames
  `[u16 LE][ct+tag16]` (ChaCha20-Poly1305, AAD = os 2 bytes de tamanho,
  nonce = 4 zeros + contador u64 LE por direção).

**Dois pontos a validar em captura** (ambos isolados em um comentário/constante):
1. Encoding do `pk` no TXT: **base64** (ativo) — se o emissor abortar logo após
   o M2, troque para hex (o `openairplay2/notes.md` descreve hex).
2. Perspectiva das chaves do canal: assumimos que o *cliente* escreve com
   `Control-Write-Encryption-Key`. Se o primeiro frame pós-M4 logar
   `frame HAP invalida`, troque `wk`/`rk` em `AirPlayServer.handleConnection`.

`/pair-setup` (SRP-6a com PIN ou transient `"3939"`) continua em 501: só é
exigido quando o emissor não possui credenciais salvas.

## Arquitetura

```
MainActivity (Leanback, SurfaceView fullscreen)
   └── StreamController ── VideoPipeline (H264Depacketizer → MediaCodec async → Surface)
                       └── AudioPipeline (AU reorder → MediaCodec AAC → AudioTrack)
AirPlayServer (:7000, ServerSocket único)
   ├── 1ª linha "RTSP/1.0" → RtspSessionHandler (OPTIONS/ANNOUNCE/SETUP/RECORD/...)
   ├── 1ª linha "GET/POST" → ControlEndpoints (/info, /pair-verify, /fp-setup, ...)
   └── frames "$ ch"       → RTP interleaved da própria sessão RTSP
MdnsAdvertiser (JmDNS) → _airplay._tcp + _raop._tcp @7000 com TXT completos
```

Decisões de projeto:
* **Porta única 7000** para `_airplay._tcp` e `_raop._tcp` (modelo UxPlay) — o
  servidor detecta HTTP vs RTSP pela primeira linha.
* **JmDNS** porque `NsdManager` só aceita TXT a partir da API 34 e não nomeia
  instância `<ID>@<nome>` (exigência do `_raop._tcp`) nem subtipos.
* **`et=0` e `pw=false`** no TXT de áudio → o iOS é convidado a enviar sem
  FairPlay/DRM; é o truque que permite um receptor sem certificação Apple.
* **MediaCodec assíncrono** + `KEY_LOW_LATENCY` (API 31+) + `CONFIGURE_FLAG_LOW_LATENCY`
  (API 30+) + janela `MAX_PENDING` = 48 NALs para não acumular latência.

## Roadmap / limitações declaradas

| Item | Status | Próximo passo |
|---|---|---|
| Áudio **ALAC / AAC-ELD** (`cn=0..3`) | ❌ | libavcodec/ffmpeg-kit, ou anunciar `cn` só com AAC-LC |
| **`/pair-verify`** (X25519 + HKDF-SHA512 + ChaCha20-Poly1305) | ✅ | `pairing/PairingManager.kt` + `pairing/Tlv8.kt`; framing do canal em `pairing/HapChannel.kt` |
| **`/pair-setup`** (SRP-6a SHA-512, PIN/transiente) | ❌ (501) | so e exigido se o emissor nao tiver credenciais; referencia: shairport `pair_ap`, airplay-cli `ap2_hap.c` |
| **`/fp-setup` FairPlay** (áudio AirPlay 2, `et=3/4`) | ❌ (501) | com `et=0` atual o iOS aceita sem DRM; se recusar, portar o handshake do UxPlay/RPiPlay (**GPLv3 — atenção à licença**) |
| RTCP Receiver Report no `timing_port` (lip-sync) | ✅ | `rtp/Rtcp.kt` responde RR (LSR/DLSR) a cada SR |
| Reverse HTTP (`/reverse`) real | ❌ stub 200 | long-poll com eventos de estado |
| Persistir chave X25519 entre reinícios | ❌ | SharedPreferences/PKCS#8 |
| Repassar `seq` RTP real para o áudio | ✅ | `RtpUdpReceiver` entrega `RtpPacket` (UDP e interleaved) |
| `NsdManager` com TXT (API 34+) | ⚠️ | manter JmDNS como padrão |

## Notas para a Philips 32PHG6910/78

* Confirme o decoder AVC: `adb shell dumpsys media.player` / `omx` — SoCs de TV
  barato às vezes não honram `KEY_LOW_LATENCY`; nesse caso troque o `configure`
  pelo decoder OMX do vendor com a propriedade low-latency do fabricante,
  reduza `MAX_PENDING` e mantenha `-bf 0` na origem.
* Latência alvo: <300 ms. Se exceder, reduza `MAX_PENDING` para 16 e verifique
  se o `operating-rate` está sendo aceito (`logcat | grep MediaCodec`).
* Google TV pode adormecer o app sem rede ativa: mantenha o TV com `keepScreenOn`
  (já configurado) e a atividade em `singleTask`.
