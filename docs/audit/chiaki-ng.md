# Auditoria chiaki-ng e integração OrbisLink — Sprint 0 (Agente B)

- Data: 2026-12-06. Modo: só leitura, sem builds, sem rede.
- Submódulo auditado: `/home/user/OrbisLink/third-party/chiaki-ng`, commit `a9a2805` (v1.10.0; `git describe` dá `weekly-canary-release-b15d302…-3-ga9a2805`).
- Submódulos aninhados (`git submodule status`): `third-party/nanopb` (nanopb-0.4.9.1, `pb.h:68`), `third-party/curl` (8.11.0-DEV, `include/curl/curlver.h:35`), `third-party/jerasure`, `third-party/gf-complete`, `android/app/src/main/cpp/oboe`, `test/munit`, `switch/borealis`, `third-party/cpp-steam-tools`. Todos têm conteúdo neste momento. Num primeiro `ls` estavam vazios; é provável que tenham sido inicializados em paralelo.
- Caminhos relativos a `chiaki-ng/` salvo indicação. `OL/` = `/home/user/OrbisLink/`.
- Legenda: **[C]** confirmado no código lido; **[I]** inferência ou conhecimento externo, a validar.

---

## 1. Mapa do chiaki-lib para cliente PS5

### 1.1 Build e opções `CHIAKI_*` (raiz `CMakeLists.txt`)

| Opção | Linha | Nota |
|---|---|---|
| `CHIAKI_ENABLE_ANDROID` | 15, 286 | Com ON, adiciona `android/app` (o JNI antigo). Também desliga o requisito de libevent em `lib/CMakeLists.txt:174` [C] |
| `CHIAKI_LIB_ENABLE_OPUS` | 19 | Liga `opusdecoder.c`/`opusencoder.c` (guardas `#if CHIAKI_LIB_ENABLE_OPUS` em `src/opusdecoder.c:4`, `src/opusencoder.c:4`) [C] |
| `CHIAKI_ENABLE_RUDP` | 21 | Declarada, mas não encontrei mais nenhum uso: `holepunch.c` é sempre compilado (`lib/CMakeLists.txt:90-92`) [C] |
| `CHIAKI_ENABLE_FFMPEG_DECODER` / `_PI_DECODER` | 27-28, 158-191 | Opcionais. O Android não os usa [C] |
| `CHIAKI_LIB_ENABLE_MBEDTLS` | 29 | Alternativa ao OpenSSL (o Switch usa-a) [C] |
| `CHIAKI_LIB_OPENSSL_EXTERNAL_PROJECT` / `_JSONC_` / `_MINIUPNPC_` | 31, 38-39; includes 127, 197, 201 | Descarregam e compilam deps no configure (ver §1.3) [C] |
| `CHIAKI_USE_SYSTEM_NANOPB/JERASURE/CURL` | 35-37 | O Android usa os submódulos [C] |
| Python 3 | 114 | Obrigatório (gerador nanopb) [C] |

O `lib/include/chiaki/config.h` está versionado (`git ls-files`) com `OPUS 1`. O gerado vai para `${CMAKE_CURRENT_BINARY_DIR}/include` (`lib/CMakeLists.txt:124-125`) e vem primeiro no include path (`:125` vs `:145`). Um JNI novo tem de manter esta ordem, senão apanha o `config.h` errado [C].

### 1.2 Módulos

| Área | Ficheiros | Símbolos principais | Notas |
|---|---|---|---|
| Init/comum | `include/chiaki/common.h`, `src/common.c` | `chiaki_lib_init`, `ChiakiTarget` (`common.h:74-80`), `ChiakiCodec` H264/H265/H265_HDR (`common.h:98-101`), `chiaki_aligned_alloc` (`common.c:68`, ramo `__ANDROID__`) | [C] |
| Discovery | `include/chiaki/discovery.h`, `src/discovery.c` | Portas PS4 987 e PS5 9302 (`discovery.h:24-29`); `chiaki_discovery_init/send/thread_start[_oneshot]` (`:89-106`); `chiaki_discovery_host_is_ps5` (`:76`); `chiaki_discovery_wakeup` (`:112`, `discovery.c:474-476`) | [C] |
| Discovery service | `include/chiaki/discoveryservice.h`, `src/discoveryservice.c` | `chiaki_discovery_service_init/fini` (`:51-52`). Faz ping às duas portas (`discoveryservice.c:214-258`) | [C] |
| Registo | `include/chiaki/regist.h`, `src/regist.c` | `ChiakiRegistInfo` (`regist.h:21-47`: target, host, broadcast, `psn_online_id`/`psn_account_id`, pin, `console_pin`, `holepunch_info`); `ChiakiRegisteredHost` (`:49-62`: `rp_regist_key`, `rp_key`, `server_mac`…); `chiaki_regist_start/stop/fini` (`:89-91`). TCP 9295 (`regist.c:26`) | [C] |
| Sessão | `include/chiaki/session.h`, `src/session.c` | `ChiakiConnectInfo` (`session.h:75-92`); `ChiakiEventType` com 17 tipos (`:156-174`); `ChiakiVideoSampleCallback` (`:208`, devolve false para pedir keyframe); API `chiaki_session_init/start/stop/join/fini`, `set_controller_state`, `set_login_pin`, `goto_bed`, `toggle/connect_microphone`, `keyboard_*`, `go_home` (`:283-301`); setters inline de event/video/audio/haptics/display sink (`:303-337`). Fluxo em `session_thread_func` (`session.c:430`): holepunch opcional (`:450-470`, `:571-594`) → ctrl (`:522`) → senkusha (`:621-627`) → stream (`:682`) | [C] |
| Ctrl (TCP 9295) | `src/ctrl.c`, `include/chiaki/ctrl.h` | `SESSION_CTRL_PORT` (`ctrl.c:32`); `ctrl_enable_features` envia ENABLE_DUALSENSE_FEATURES se `enable_dualsense` (`:851-859`); reduz codec/resolução para PS4 (`:1440-1459`); chama `display_sink.cantdisplay_cb` **sem verificar NULL** (`:995`, `:1005`, `:1467`) | Crítico para o JNI, ver §2.9 [C] |
| Senkusha (UDP 9297) | `src/senkusha.c:29` | Medição de MTU/RTT | [C] |
| Takion/StreamConnection (UDP 9296) | `src/takion.c`, `src/streamconnection.c`, `src/gkcrypt.c`, `src/rpcrypt.c`, `src/ecdh.c`, `src/fec.c`, `src/frameprocessor.c`, `src/videoreceiver.c`, `lib/protobuf/takion.proto` (proto2, nanopb) | Porta (`streamconnection.c:31`). Cria os receivers de áudio, haptics e vídeo (`:182-208`). Despacho de dados RUMBLE/PAD_INFO/TRIGGER_EFFECTS (`:425-443`). Pacotes AV: vídeo, haptics ou áudio (`:1235-1241`). `controller_type` passa a DUALSENSE se `enable_dualsense`, senão DUALSHOCK4 (`:1129-1131`) | [C] |
| Estado do comando | `include/chiaki/controller.h`, `src/controller.c`, `feedbacksender.h`, `orientation.h` | `ChiakiControllerButton` com 16 bits (`controller.h:15-33`); L2/R2 analógicos (`:37-42`); `ChiakiControllerState` (`:52-73`): sticks int16, triggers uint8, 2 toques, gyro/accel/orient; `chiaki_controller_state_*` (`:75-93`); `chiaki_feedback_sender_set_controller_state` (`feedbacksender.h:45`); `chiaki_session_set_controller_state` (`session.c:339-349`) | [C] |
| Funcionalidades DualSense | `session.h:135-148, 196`; `streamconnection.c:466-493, 598-640`; `audioreceiver.c:141-176` | Eventos `RUMBLE`, `TRIGGER_EFFECTS` (2×10 bytes + tipo), `HAPTIC_INTENSITY`, `TRIGGER_INTENSITY`, `LED_COLOR`, `PLAYER_INDEX`, `MOTION_RESET`. Haptics chegam ao `haptics_sink.frame_cb` como bytes não descodificados (`audioreceiver.c:158-176`) | [C]. O formato (PCM 3 kHz) é inferido do GUI (`gui/src/streamsession.cpp:31`) [I] |
| Áudio | `audioreceiver.h:16-28`, `opusdecoder.h`, `opusencoder.h`, `audio.h` | O sink recebe Opus (`audioreceiver.h:20`). `chiaki_opus_decoder_*` entrega PCM int16. O microfone usa `chiaki_opus_encoder_header/frame` | O decoder e o encoder só existem com `CHIAKI_LIB_ENABLE_OPUS` [C] |
| Vídeo | `session.h:48-71`, `src/launchspec.c:78-82`, `include/chiaki/video.h`, `ffmpegdecoder.h:55-61` | Presets até 1080p (`session.c:92-136`, que fixa `codec = H264` em `:94`). O launchspec pede `"videoCodec":"hevc"` e `"dynamicRange":"HDR"` conforme o codec. Não encontrei presets de 1440p/4K, nem no GUI (`gui/src/settings.cpp:451-459`) | [C] |
| Display sink | `ctrl.h:21-29` | `ChiakiCantDisplayCb`: a consola mostra conteúdo que não pode ser transmitido (apps de vídeo) | Obrigatório na prática (ver acima) [C] |
| Holepunch/PSN remoto | `include/chiaki/remote/holepunch.h`, `src/remote/holepunch.c` (6329 linhas), `rudp.c` | `chiaki_holepunch_list_devices` e `_session_init` precisam de `psn_oauth2_token` (`holepunch.h:96-99, 193-194`). Endpoints PSN (`holepunch.c:102-110`) e `wss://…/np/pushNotification` (`:2164`) via curl WS; UPnP via miniupnpc. No Android usa `select()` em vez de libevent (`:56-58`, `:4098`, `:4413`) | [C] |
| Threads | `src/thread.c` | Timed join próprio para Android, porque o Bionic não tem `pthread_timedjoin_np` (`:16-25`, `:312+`) | Já foi pensado para Android [C] |

### 1.3 Dependências nativas

| Dep. | Usada em | Obrigatória para LAN? | Como o build Android do chiaki-ng a obtém | Versão |
|---|---|---|---|---|
| OpenSSL (libcrypto) | `ecdh.c:11-15`, `gkcrypt.c:15-17`, `rpcrypt.c:9-10`, `random.c:10`, `aia_openssl.c` | Sim | `cmake/OpenSSLExternalProject.cmake:10-37`: descarrega `openssl-1.1.1w.tar.gz` e compila por ABI | **1.1.1w, fora de suporte** (o EOL é [I]) |
| libcurl (HTTP_ONLY + WebSockets) | `aia.c:13`, `aia_openssl.c:4`, `holepunch.c:53` | Sim, porque `holepunch.c` e `aia.c` são sempre compilados e `lib/CMakeLists.txt:188` liga `CURL::libcurl` | Submódulo `third-party/curl` (`third-party/CMakeLists.txt:58-91`) | 8.11.0-DEV |
| json-c | `holepunch.c:59-61` | Sim (link) | `cmake/JsoncExternalProject.cmake:11` (download) | 0.17 |
| miniupnpc | `holepunch.c:62-64` | Sim (link) | `cmake/MiniupnpcExternalProject.cmake:11` (download) | 2.2.8 |
| nanopb + Python 3 | `streamconnection.c:22-25`, `senkusha.c:14-17` | Sim | Submódulo | 0.4.9.1 |
| jerasure + gf-complete (FEC) | `fec.c:5-6`, `frameprocessor.c:7`, `common.c:9` | Sim | Submódulos, compilados sem NEON (`third-party/CMakeLists.txt:35` "TODO: support NEON") | — |
| Opus | `opusdecoder.c`, `opusencoder.c` | Não (desligável) | Desligado no Android (`android/app/build.gradle:42`) | — |
| libevent | `holepunch.c:57` | Não no Android (`lib/CMakeLists.txt:174`) | — | — |
| FFmpeg | `ffmpegdecoder.c` | Não | Desligado (`build.gradle:40`) | — |

Conclusão [C]: mesmo só em LAN, o chiaki-lib traz sempre OpenSSL, curl, json-c, miniupnpc, nanopb e jerasure. O build Android faz download no configure (OpenSSL, json-c e miniupnpc por URL), por isso precisa de rede ou de cache.

### 1.4 Portas

987/UDP (discovery PS4), 9302/UDP (discovery PS5), 9295/TCP (ctrl e registo), 9296/UDP (stream), 9297/UDP (senkusha) [C]. Locais 9303-9319 (`discovery.h:28-29`).

---

## 2. App Android do chiaki-ng (`android/`)

### 2.1 Identidade e toolchain [C]

| Item | Valor | Fonte |
|---|---|---|
| applicationId / namespace | `com.metallic.chiaki` (herdado do Chiaki original) | `app/build.gradle:23,28` |
| versionCode / versionName | 12 / extraído do CMake (1.10.0) | `:16-20, 31-32` |
| compileSdk / minSdk / targetSdk | 35 / 24 / 35 | `:24, 29-30` |
| NDK / CMake | 28.2.13676358 / 3.22.1 | `:25, 72` |
| AGP / Kotlin / KSP | 8.7.3 / 1.9.24 / 1.9.24-1.0.20 | `gradle/libs.versions.toml:2-4` |
| Gradle wrapper | 8.11.1 | `gradle/wrapper/gradle-wrapper.properties:5` |
| JDK | 17 | `app/build.gradle:60-67` |
| ABIs | Sem `abiFilters`, por isso todas as do NDK (armeabi-v7a, arm64-v8a, x86, x86_64) | Ausência em `app/build.gradle`. Lista exata [I] |
| STL | `c++_shared` | `:48` |
| 16 KB | `ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` + `-z max-page-size=16384` | `:49-50` |
| Assinatura | Só se `local.properties` tiver `chiakiKeystore*`; senão "Signing not enabled" | `:77-104` |
| Release | R8 `minifyEnabled true`, `-dontobfuscate`, `-keep class com.metallic.chiaki.** { *; }` | `:81-86`, `proguard-rules.pro` |
| Deps | AppCompat, Material, ConstraintLayout, RecyclerView, Preference, Lifecycle (LiveData/ViewModel), Coroutines, Room 2.6.1 (KSP), Moshi, Oboe 1.10.0 (prefab) | `app/build.gradle:111-133`, `libs.versions.toml` |
| CMake do JNI | `chiaki-jni` SHARED: `chiaki-jni.c`, `log.c`, `video-decoder.c`, `audio-decoder.c`, `audio-output.cpp`; liga a `chiaki-lib`, `log`, `mediandk`, `android`, `oboe::oboe` | `app/CMakeLists.txt:6-25` |

O submódulo `android/app/src/main/cpp/oboe` está declarado em `.gitmodules`, mas o build usa o Oboe prefab (`app/CMakeLists.txt:24`, `build.gradle:57,133`). É um resto antigo [C].

### 2.2 Arquitetura [C]

- **UI:** Views/XML + ViewBinding (`build.gradle:55-56`, `res/layout/*.xml`, 15 layouts). **Não usa Compose.** Activities (`AndroidManifest.xml:39-71`): `main.MainActivity` (launcher com `LEANBACK_LAUNCHER`, `:42-46`), `stream.StreamActivity`, `settings.SettingsActivity`, `regist.RegistActivity`, `regist.RegistExecuteActivity`, `manualconsole.EditManualConsoleActivity`.
- **Android TV:** `android.software.leanback` e `touchscreen` com `required=false` (`:5-10`), `isGame` e `banner` (`:21-22`). Não há navegação por D-pad pensada para TV para além disto (não analisei em detalhe os layouts).
- **ViewModels:** `MainViewModel`, `StreamViewModel` (`stream/StreamViewModel.kt:14`), `RegistViewModel`, `RegistExecuteViewModel`, `EditManualConsoleViewModel`, `Settings*ViewModel`.
- **Persistência:** Room v2 com `RegisteredHost` e `ManualHost`, migração 1→2 (`common/AppDatabase.kt:11-49`). DAOs com `Flow`/`suspend` (`common/RegisteredHost.kt:81-97`). Preferências em SharedPreferences (`common/Preferences.kt`). As chaves (`rp_regist_key`, `rp_key`) ficam em claro no SQLite (`AppDatabase.kt:28`).
- **Modernização recente:** commits "Android Phase 0–4" (AGP 8.7, Kotlin 1.9, RxJava2→Coroutines/Flow, kapt→KSP, targetSdk 35, edge-to-edge, 16 KB, Oboe 1.10.0), integrados via PR #791 (`git log -- android`).

### 2.3 API JNI [C]

Prefixo `Java_com_metallic_chiaki_lib_ChiakiNative_` e classes Kotlin acedidas por `FindClass` em `com/metallic/chiaki/lib` (`cpp/chiaki-jni.h:8-9`). Declarações Kotlin em `lib/Chiaki.kt:75-103`.

| Nativo | `chiaki-jni.c` | Faz |
|---|---|---|
| `JNI_OnLoad` | 78-87 | Log global + `chiaki_lib_init` |
| `errorCodeToString` / `quitReasonToString` / `quitReasonIsError` | 103-116 | Utilitários |
| `videoProfilePreset` | 118-125 | Preset da lib + codec escolhido |
| `sessionCreate` | 209-366 | Lê `ConnectInfo` por reflexão, cria os decoders de vídeo e áudio e o Oboe, chama `chiaki_session_init`, define os callbacks de evento, vídeo e áudio |
| `sessionFree/Start/Stop/Join` | 368-405 | Ciclo de vida |
| `sessionSetSurface` | 407-411 | Liga a `Surface` ao MediaCodec |
| `sessionSetControllerState` | 413-454 | Copia `ControllerState` campo a campo (via `GetFieldID`) |
| `sessionSetLoginPin` | 456-462 | PIN |
| `discoveryServiceCreate/Free/Wakeup` | 572-666 | Discovery service e wake-up |
| `registStart/Stop/Free` | 747-836 | Registo |

Callbacks nativo→Kotlin: `Session.eventConnected/eventLoginPinRequest/eventQuit/eventRumble` (`chiaki-jni.c:319-322`, `Chiaki.kt:360-378`), `DiscoveryService.hostsUpdated` (`:604`, `Chiaki.kt:456`), `Regist.event` (`:761`, `Chiaki.kt:530`) e o callback de log (`log.c:105-116`). Há uma pequena incoerência: `discoveryServiceWakeup` devolve `jint` (`chiaki-jni.c:659`), mas o Kotlin declara-a como `Unit` (`Chiaki.kt:98`).

### 2.4 Pipeline de vídeo [C]

NDK `AMediaCodec` síncrono (`cpp/video-decoder.c`):
- O MIME é `video/hevc` ou `video/avc` (`:90`). Usa `createDecoderByType`, ou seja, o primeiro decoder disponível, sem escolha de HW/SW (`:93`).
- O `AMediaFormat` só leva MIME, largura e altura (`:100-103`). **Não há flags de baixa latência** (`KEY_LOW_LATENCY`, chaves de vendor, prioridade, operating rate), nem cor/HDR, nem `max-input-size`.
- Entrada: `dequeueInputBuffer` com timeout de 10 ms, no thread de vídeo do chiaki e com o mutex tomado (`:13`, `:154-181`). PTS sobe +1 por amostra (`:173`).
- Saída: um thread que faz `releaseOutputBuffer(render=true)` logo que o frame sai, sem pacing (`:188-221`).
- Surface: `SurfaceView` (`StreamActivity.kt:119`, `StreamSession.kt:96-114`). Troca de surface via `AMediaCodec_setOutputSurface` (`video-decoder.c:76-81`).
- O decoder só usa o codec H265 se for PS5 (`chiaki-jni.c:283-284`).

### 2.5 Áudio [C]

- Opus é descodificado por `AMediaCodec "audio/opus"`, não pela libopus (`cpp/audio-decoder.c:107-122`). O `configure`/`start` não verifica o resultado ("TODO: check result"). O OpusHead e o CSD são enviados como frames normais (`:134-160`).
- Saída via Oboe (`cpp/audio-output.cpp:61-75`): `LowLatency`, `Exclusive`, I16, API antiga `setCallback` + `openManagedStream`. Ring buffer de 32×1024 B (`:12-15`), com zero-fill em underflow (`:107-111`).
- Os callbacks de erro só fazem log (`:116-124`). **Não reabrem o stream** quando o dispositivo de áudio muda (HDMI/BT).
- **Sem microfone:** Opus desligado, por isso não há encoder, e o JNI não expõe `connect_microphone`.

### 2.6 Input [C]

- `session/StreamInput.kt` junta 4 fontes: sensores, teclas, eixos e toque (`:17-44`).
- Teclas (`:123-174`): `KEYCODE_BUTTON_A/B/X/Y`→Cross/Moon/Box/Pyramid, com opção `swapCrossMoon`; L1/R1/THUMBL/THUMBR/SELECT/START; `BUTTON_C` e `BUTTON_MODE`→PS (`:158-159`); L2/R2 digitais (`:131-138`).
- Eixos (`:176-205`): `AXIS_X/Y`, `AXIS_Z/RZ` para o stick direito, `AXIS_LTRIGGER/RTRIGGER`, D-pad por `AXIS_HAT_X/Y`.
- **Sem deteção DualSense** (nem vendor/product ID). O touchpad físico do comando **não é lido**: só há touchpad no ecrã, com 1920×942 (`Chiaki.kt:199-200`), quando o DualSense tem 1919×1079 segundo o GUI (`gui/src/streamsession.cpp:35`).
- O motion vem dos **sensores do dispositivo Android**, não do comando (`StreamInput.kt:58-110`). Numa box de TV não há sensores [I].
- Rumble vai para o `Vibrator` **do dispositivo**, não para o do comando (`StreamActivity.kt:123-136`). Numa box isto não faz nada [I].

### 2.7 PS5/HEVC/HDR [C]

- O registo PS5 está suportado (`regist/RegistActivity.kt:54-132`, `Target.PS5_1`). O discovery identifica PS5 por protocolo `00030010` (`Chiaki.kt:415`).
- HEVC é o codec por omissão (`Preferences.kt:48`), com resolução máxima 1080p (`:24-27`), bitrate entre 2000 e 50000 (`:116`).
- **HDR não é exposto**: `Preferences.Codec` só tem H264 e H265 (`:36-40`) e o decoder não configura HDR.

### 2.8 O que o core suporta e o JNI não expõe [C]

Comparação entre os campos de `ConnectInfo` preenchidos (`chiaki-jni.c:231-273`), os eventos tratados (`:172-204`) e os sinks definidos (`:349-354`):

| Funcionalidade do core | Exposta no JNI? |
|---|---|
| Display sink (`cantdisplay_cb`) | **Não**, ver §2.9 |
| `enable_dualsense`, haptics sink, TRIGGER_EFFECTS, LED, PLAYER_INDEX, intensidades | Não (`enable_dualsense` fica a 0) |
| Microfone (`connect_microphone`, `toggle_microphone`, encoder) | Não |
| Teclado (`enable_keyboard`, `keyboard_*`) | Não |
| `go_home`, `goto_bed`, `request_idr` | Não |
| `packet_loss_max`, `enable_idr_on_fec_failure` | Não (ficam a 0/false) |
| PSN remoto (holepunch), `auto_regist`, `console_pin` | Não |
| Eventos NICKNAME, HOLEPUNCH, REGIST, KEYBOARD_*, VIDEO_FEC_FAILURE | Ignorados |

### 2.9 Defeitos observados no código Android [C]

1. **Crash provável com conteúdo protegido.** O JNI nunca chama `chiaki_session_ctrl_set_display_sink`. `chiaki_session_init` faz `memset(session,0)` (`session.c:177`), por isso o `cantdisplay_cb` é NULL e é chamado em `ctrl.c:995/1005/1467`. O OrbisLink documenta o mesmo crash: "a PS5 does as soon as it is showing YouTube" (`OL/src/orbislink/stream/session.cpp:213-215`).
2. `android_chiaki_video_decoder_set_surface(NULL)` bloqueia `codec_mutex` (não recursivo, `video-decoder.c:26,62`) e depois chama `kill_decoder`, que volta a bloqueá-lo (`:31`). Ainda faz `return` sem unlock (`:64-72`). Risco de deadlock ao destruir a surface.
3. `android_chiaki_audio_decoder_frame` faz `return` com o mutex bloqueado quando não há input buffer (`audio-decoder.c:183-187`).
4. O Oboe não recupera de erros nem de mudança de dispositivo (`audio-output.cpp:116-124`).
5. `DetachCurrentThread` é chamado incondicionalmente após cada callback (`chiaki-jni.c:206, 524, 733`; `log.c:115`). Isso custa attach/detach por evento [I] e é ilegal se o callback correr num thread Java [I: depende de onde o chiaki loga].
6. A sessão termina em cada `onPause` (`StreamActivity.kt:163-167` → `StreamSession.kt:50-53`). Qualquer overlay do sistema na TV obriga a reconectar [I].

### 2.10 Estado de manutenção [C]

- Não há workflow Android em `.github/workflows/`.
- `docs/updates/planned.md:3` ainda diz "Add Android port to `chiaki-ng`", ou seja, a app não é um produto publicado pelo chiaki-ng.
- A toolchain foi atualizada em 2026 (§2.2), mas o JNI e o pipeline de media parecem ser do Chiaki original (pacote `com.metallic.chiaki`). O core avançou (DualSense, mic, holepunch, display sink, FEC/IDR) e o JNI não acompanhou.
- A UI é View/XML.

---

## 3. Como o OrbisLink desktop usa o chiaki-lib

### 3.1 Build [C]

- `OL/CMakeLists.txt:28`: `ORBISLINK_ENABLE_STREAM`. `:52-53` inclui `cmake/ChiakiLib.cmake`. `:93-106` cria a lib `orbislink_stream` (estática).
- `OL/cmake/ChiakiLib.cmake` **não usa o CMake raiz do chiaki-ng** (`:3-15`). Chama diretamente `third-party/` e `lib/` (`:144-145`), com versão e opções fixas (`:33-58`): system curl, sem projetos externos, Opus ON, FFmpeg obrigatório (`:62-71`), deps verificadas por pkg-config (`:77-115`).
- Regra do projeto: "without changing a line of chiaki-ng" (`:3-5`; `OL/docs/architecture.md:121`).

### 3.2 Wrapper C++ (`OL/src/orbislink/stream/`) [C]

| Classe/ficheiro | Papel | Dependências |
|---|---|---|
| `StreamSession` (`session.h:37-142`, `session.cpp`) | pImpl à volta de `ChiakiSession`. Callbacks `std::function` para frame (`AVFrame*`), estado, PIN, áudio PCM, rumble e display (`session.h:50-63`). `start()` (`session.cpp:387-579`), `stop()` com mutex próprio contra stops concorrentes (`:581-630`). Comando com dedupe (`:726-753`), touch (`:342-381`), microfone (`:645-724`) | chiaki-lib, **FFmpeg** (`session.cpp:11,17-19`; `chiaki_ffmpeg_decoder_init` em `:446-471`; `AVFrame` na API pública, `session.h:10,50`), `common/log`, `common/tr` |
| `StreamDiscovery` (`discovery.h:70-93`) | `probe`/`peek`/`scan`/`wakeup` estáticos. `scan` envia SRCH às portas PS4 e PS5 por cada broadcast/host (`discovery.cpp:222-282`) | chiaki-lib, `net/lan_scan`, `net/net_utils` (sockets POSIX/Winsock) |
| `StreamRegistration` (`registration.h:116-142`) | PIN + Account ID base64 → `StreamCredentials` (`registration.cpp:195-213`) | chiaki-lib |
| `CredentialStore` (`credentials.h:161-190`) | JSON em ficheiro, em claro: `registered-consoles.json` (`credentials.cpp:84-93`) | `common/json`, `settings/settings_store` |
| `account_id`, `chiaki_log_bridge`, `stream_trace`, `stream_types` | Validação do Account ID, ponte de log, trace de diagnóstico, tipos | STL |

Configuração do `ConnectInfo` no desktop (`session.cpp:431-510`): o preset fixa **H.264 sempre**, porque `chiaki_connect_video_profile_preset` define `codec=H264` (`lib/src/session.c:94`) e o OrbisLink não o altera. Também fica `enable_dualsense=false` (`:507`), `packet_loss_max=0.05` e `enable_idr_on_fec_failure=true` (`:509-510`). O display sink está ligado (`:524-527`). Não usa haptics nem trigger effects (grep em `OL/src`). `OL/docs/status.md:120` diz "the DualSense adaptive triggers are for later" e `:125` regista que o PSN remoto foi recusado por decisão.

**Threads:** os callbacks chegam nos threads do chiaki. O lado Qt usa `QMetaObject::invokeMethod(..., Qt::QueuedConnection)` (`OL/docs/architecture.md:149-151`) e `std::thread` destacados (`stream_controller.cpp:544, 569, 649, 700, 779, 1039, 1160, 1211`).

### 3.3 Portabilidade para Android

| Peça | Portável? | Motivo |
|---|---|---|
| `stream/discovery`, `registration`, `account_id`, `chiaki_log_bridge`, `stream_trace`, `stream_types` | **Sim, quase direto** [C: só STL, chiaki e POSIX; `common/tr.h` é um macro no-op]. A compilação no NDK não foi testada [I] | Precisa de `common/log`, `common/util`, `net/*` (STL/POSIX) |
| `stream/credentials` | Lógica sim, armazenamento não | Ficheiro JSON em claro; no Android devia ir para Keystore/EncryptedFile ou DataStore [I] |
| `stream/session` | **Parcial** | Acoplado ao FFmpeg (decoder, `AVFrame` na API). Teria de ser refatorado para injetar um sink de amostras de vídeo (MediaCodec), o que mexe no desktop |
| `qt/stream_controller` | Não | QObject/QML, timers Qt. A lógica de one-click, wake e retry `RP_IN_USE` (`stream_controller.cpp:941-968, 1024-1180`) serve como referência |
| `qt/video_bridge` | Não | `AVFrame`→`QVideoFrame` (`video_bridge.h:4-8`) |
| `qt/audio_output`, `audio_input` | Não | `QAudioSink`/`QAudioSource`/`QMediaDevices` |
| `qt/gamepad` | Não | SDL2 (`gamepad.cpp:74-119, 148-154`). Rumble via `SDL_GameControllerRumble` (`:119`) |
| `qt/input_map` | Não | Teclas Qt, `QHash`/`QSet` |

Lições do OrbisLink já resolvidas no código, a levar para o TV [C]:
- Display sink obrigatório (`session.cpp:213-229`).
- Semântica invertida de `chiaki_session_toggle_microphone` (`:634-641`).
- O frame do microfone tem de ter exatamente 480 amostras (`:710-718`).
- Retry após `RP_IN_USE` (`stream_controller.cpp:941-968`).
- `stop()` reentrante (`session.cpp:583-589`).
- Limpeza da sessão anterior após QUIT (`:390-406`).

---

## 4. Recomendação

| | A: adaptar a app Android do chiaki-ng | B: app Compose nova + chiaki-lib + JNI novo inspirado no `chiaki-jni.c` | C: core C++ do OrbisLink via JNI |
|---|---|---|---|
| Prós | Baseline de build já existe (NDK, OpenSSL/json-c/miniupnpc, 16 KB, Oboe). Discovery, registo e sessão já funcionam na LAN [I: não corrido] | Compose for TV desde o início. Package e arquitetura próprios. Submódulo intocado (mesma regra do OrbisLink). Corrige os defeitos de §2.9 por desenho. Pode reaproveitar os ficheiros nativos como referência e os módulos `cmake/*ExternalProject.cmake` | Reutiliza código já validado contra PS4/PS5 reais (discovery, registo, mic, PIN, retries) e partilha a lógica com o desktop |
| Contras | UI em XML: para Compose for TV é reescrita quase total. Pacote `com.metallic.chiaki` amarrado ao JNI por `FindClass`/`JNI_FCN` (`chiaki-jni.h:8-9`). Exige fork do submódulo ou cópia. Herda os bugs e as lacunas de §2.8 e §2.9 | Mais trabalho inicial no JNI e no media. Build nativo a montar à mão (como no `ChiakiLib.cmake`) | `session.cpp` depende do FFmpeg e expõe `AVFrame`, por isso obriga a refatorar código do desktop. Arrasta `orbislink_core` (json, settings, net). Não traz media, input nem UI Android, que ficam por fazer de qualquer forma |
| Esforço [I, estimativa grosseira, 1 dev] | 3-5 semanas até ficar utilizável na TV, quase todo em UI e correções | 4-7 semanas até paridade LAN: build nativo ~1 sem; JNI+sessão+discovery+registo ~1-2; MediaCodec e Oboe em baixa latência ~1-2; input/DualSense ~1; a UI Compose avança em paralelo | 3-6 semanas, mais o risco de regressões no desktop |
| Risco | Alto (dívida, fork) | Médio (trabalho novo, mas controlado) | Médio-alto (acoplamento desktop↔TV) |

**Recomendação: B, reaproveitando seletivamente peças de C.**

- App Compose for TV nova e JNI novo em C/C++, escrito de raiz mas copiando os padrões úteis do `chiaki-jni.c` (`CreateResult`, `GlobalRef` de classes e métodos, attach de threads). Corrige à partida: display sink, attach persistente por thread, mutexes, MediaCodec assíncrono (`AMediaCodec_setAsyncNotifyCallback`, API 28 [I]) com flags de baixa latência, Oboe com `AudioStreamDataCallback` e reabertura em `onErrorAfterClose`, sessão independente de `onPause`.
- chiaki-lib **sem alterações**, compilado por um CMake nosso que chama `lib/` e `third-party/`, como `OL/cmake/ChiakiLib.cmake:144-145`. Isto evita o `add_subdirectory(android/app)` do CMake raiz (`CMakeLists.txt:286`). Definir `CHIAKI_ENABLE_ANDROID=ON` como variável, para não exigir libevent (`lib/CMakeLists.txt:174`). Reutilizar `cmake/OpenSSLExternalProject.cmake`, `JsoncExternalProject.cmake` e `MiniupnpcExternalProject.cmake`, ou dependências pré-compiladas e versionadas.
- Copiar ou portar para o JNI os módulos OrbisLink que só usam STL (discovery, registration, account_id, log bridge) e reescrever a sessão sem FFmpeg, mantendo as lições de §3.3. Tornar `session.cpp` partilhável (abstrair o decoder) é uma decisão à parte, porque afeta o desktop.
- Ligar `enable_dualsense` e o haptics/trigger sink só quando houver forma de os entregar ao comando (ver §5). Até lá, o comando apresenta-se como DS4 (`streamconnection.c:1129-1131`).

---

## 5. Riscos e incompatibilidades para Android TV (box Xiaomi, modelo desconhecido)

| # | Risco | Evidência | Impacto | Mitigação / validação |
|---|---|---|---|---|
| 1 | **Latência e buffering do decoder HEVC em SoC Amlogic** | [C] o JNI atual não usa flags de baixa latência (`video-decoder.c:100-103`) e escolhe o decoder por tipo (`:93`). [I] Os decoders Amlogic costumam reter vários frames sem modo de baixa latência; o suporte a `KEY_LOW_LATENCY` (API 30) varia por vendor | Input lag alto | Medir na box. Testar `low-latency`, chaves de vendor (o Moonlight-android tem heurísticas por SoC, a estudar), H.264 contra HEVC, `operating-rate`. Escolher o decoder por `MediaCodecList` |
| 2 | **ABI de 32 bits** | [C] sem `abiFilters`. [I] Várias boxes Xiaomi/Amlogic têm userspace só `armeabi-v7a`, apesar do CPU de 64 bits | APK sem a ABI certa não instala ou não arranca | `adb shell getprop ro.product.cpu.abilist`. Gerar armeabi-v7a e arm64-v8a. Jerasure sem NEON (`third-party/CMakeLists.txt:35`), com custo de CPU [I] |
| 3 | **DualSense por Bluetooth sem haptics nem gatilhos adaptativos** | [C] O GUI desktop só faz haptics pelo dispositivo de áudio USB "DualSense", 4 canais (`gui/src/streamsession.cpp:43, 1825-1843`), e gatilhos/LED por `SDL_GameControllerSendEffect` (`gui/src/controllermanager.cpp:836-850`). [I] O Android não tem API pública para output reports HID arbitrários por BT. Rumble do comando via `InputDevice.getVibratorManager()`, LED via `getLightsManager()`, sensores via `getSensorManager()`, tudo API 31+. Mapeamento DualSense depende do kernel (`hid-playstation`, Linux 5.12+) | Sem haptics nem gatilhos. Possível rumble fraco ou ausente. Mapeamento de eixos errado em kernels antigos | Detetar o DualSense (VID 054C, PID 0CE6/0DF2 [I]). Rumble pelo vibrador do comando. Apresentar como DS4 e manter `enable_dualsense=false` até haver via. Por USB, avaliar `UsbManager` (raw HID e áudio de 4 canais) [I, arriscado] |
| 4 | **Crash com conteúdo protegido** (display sink NULL) | [C] §2.9.1 | Crash ao abrir YouTube ou apps de vídeo na PS5 | Definir sempre `chiaki_session_ctrl_set_display_sink` |
| 5 | **Oboe/AAudio na TV** | [C] sem recuperação de erros (`audio-output.cpp:116-124`); pede Exclusive/LowLatency (`:62-63`). [I] MMAP/exclusive muitas vezes indisponível em SoCs de TV; HDMI/ARC e BT acrescentam latência; troca de saída fecha o stream | Áudio morre ou atrasa | Error callback com reabertura; aceitar Shared; buffer limitado (o OrbisLink limita a ~0,5 s, `OL/docs/architecture.md:141`); medir |
| 6 | **OpenSSL 1.1.1w** | [C] versão (`cmake/OpenSSLExternalProject.cmake:36`). [I] EOL desde 2023 | Segurança e manutenção | Avaliar OpenSSL 3.x ou mbedTLS (`CHIAKI_LIB_ENABLE_MBEDTLS`, já suportado pelo lib) |
| 7 | **Build nativo precisa de rede e Python** | [C] URLs em `cmake/*ExternalProject.cmake`; `find_package(PythonInterp 3 REQUIRED)` (`CMakeLists.txt:114`) | CI e builds offline falham | Pré-descarregar ou versionar tarballs, ou deps pré-compiladas |
| 8 | **16 KB page size** | [C] flags no `build.gradle:49-50`. [I] Só obrigatório no Google Play para Android 15+; o Oboe prefab 1.10.0 e o `libc++_shared` do NDK r28 devem estar alinhados; boxes atuais provavelmente têm ≤ Android 14 | Rejeição na Play Store (se aplicável) | Manter as flags; verificar com `zipalign -P 16`/`llvm-readelf` no CI |
| 9 | **HDR** | [C] o lib pede `dynamicRange:HDR` (`launchspec.c:81-82`); o decoder Android não configura HDR e a UI não o expõe | Cores erradas se ligado sem suporte | Fase posterior: `Display.getHdrCapabilities`, chaves de cor no MediaCodec |
| 10 | **Resolução máxima 1080p** | [C] presets (`session.c:92-136`) | 4K na TV só por upscale | Aceitar; o width/height personalizado não foi testado [I] |
| 11 | **Ciclo de vida e overlays da TV** | [C] a sessão morre em `onPause` (§2.9.6) | Reconexões | Sessão num `ViewModel`/serviço, desacoplada do `onPause`; parar no `onStop` |
| 12 | **Discovery por broadcast** | [C] `255.255.255.255` (`DiscoveryManager.kt:86`); o serviço envia às duas portas; sem `MulticastLock` (grep). [I] Respostas unicast não precisam de lock; algumas redes ou boxes filtram broadcast | Consola não aparece | IP manual (o OrbisLink já o suporta), `probe` direto, varrimento de sub-rede (`OL/.../discovery.cpp:222-282`) |
| 13 | **Licença** | [C] chiaki-lib: `LicenseRef-AGPL-3.0-only-OpenSSL` (`LICENSES/`); OrbisLink: AGPL-3.0-or-later | A app TV tem de ser AGPL-3.0 (efetivamente "only") com código-fonte disponível | Decisão legal do lead |
| 14 | **PSN remoto** | [C] precisa de OAuth PSN (`holepunch.h:88`); o OrbisLink recusou (`OL/docs/status.md:125`) | Fora de âmbito | Manter só LAN; o holepunch continua a ser compilado por obrigação do lib |
| 15 | **Back-pressure no thread de vídeo** | [C] `dequeueInputBuffer` de 10 ms com mutex no callback do chiaki (`video-decoder.c:156`) | Atrasos ou perda que levam a pedidos de IDR | Modo assíncrono com fila própria |

Dados a recolher da box (todos [I], para fechar riscos 1, 2, 3, 5 e 8): `ro.product.model`, `ro.build.version.sdk`, `ro.product.cpu.abilist`, `ro.board.platform`, `uname -r`, `getconf PAGE_SIZE`, lista do `MediaCodecList` (decoders HEVC/AVC e `FEATURE_LowLatency`), `aaudio.mmap_policy`, e o `InputDevice` do DualSense (VID/PID, eixos, `getVibratorManager`).

---

## Estado: concluído

Secções 1 a 5 completas, com referências a ficheiros e linhas. O que não foi feito, de propósito: builds e Gradle, execução em dispositivo, rede. Não encontrado: uso de `CHIAKI_ENABLE_RUDP` fora da declaração; workflow CI Android; presets acima de 1080p.

## Dúvidas e decisões para o lead

1. **Opção B (recomendada) ou outra?** E: o `session.cpp` do OrbisLink deve passar a ter o decoder abstraído para ser partilhado com o TV (mexe no desktop), ou o TV fica com uma cópia ou port própria?
2. **Política do submódulo:** manter a regra do OrbisLink "zero alterações no chiaki-ng" e montar um CMake próprio (recomendado), ou aceitar um fork?
3. **Deps nativas:** compilar no build via ExternalProject (precisa de rede) ou versionar pré-compilados por ABI? Manter OpenSSL 1.1.1w ou migrar (OpenSSL 3 ou mbedTLS)?
4. **ABIs:** confirmar o modelo da box. Proposta: `armeabi-v7a` + `arm64-v8a`.
5. **DualSense:** aceitar para o MVP "apresentar como DS4 + rumble via `VibratorManager` (API 31+)" e deixar haptics/gatilhos como investigação (USB)?
6. **Codec por omissão no TV:** HEVC (o do Android do chiaki-ng) ou H.264 (o do desktop OrbisLink), até haver medições de latência na box?
7. **minSdk** da app TV. Proposta [I]: 28 ou mais, por causa do MediaCodec assíncrono no NDK; 31 ou mais se quisermos `InputDevice` vibrator, lights e sensors sem fallback.
8. **Armazenamento de credenciais:** Keystore/EncryptedFile (recomendado) ou ficheiro em claro como no desktop e no Room do chiaki-ng?
9. **Licença:** confirmar que o OrbisLink TV é AGPL-3.0 e como se publica o código-fonte.
