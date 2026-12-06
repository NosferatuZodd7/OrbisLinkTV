# Estratégia de testes — OrbisLink TV (proposta, Sprint 0)

Autor: Agente D (QA / Test Automation). Data: 2026-12-06.
Estado: **proposta**. Inventário feito só por leitura de código; nada foi construído nem corrido por este
agente (os resultados de build/ctest do OrbisLink estão em `docs/baseline.md`). Os módulos citados
(`:app`, `:remoteplay`, `:updater`) e os contratos (`RemotePlayRepository`, `UpdateRepository`,
`ApkInstaller`, `VerifiedApk`) são os propostos em `docs/architecture.md` §2 e §4 — se mudarem, este
documento acompanha.

Referências (só leitura):

- `OR` = `/home/user/OrbisLink` (app desktop Qt/C++).
- `CK` = `/home/user/OrbisLink/third-party/chiaki-ng` (submódulo).

---

## 1. Inventário

### 1.1 OrbisLink (desktop) — framework e execução

| Item | Onde | Notas |
|---|---|---|
| Framework | `OR/tests/test_support.h` | Harness próprio sem dependências: `ORBISLINK_TEST` (l. 83), `CHECK` (l. 88), `CHECK_EQ` (l. 95), `TEST_MAIN` (l. 108). Log silenciado salvo `ORBISLINK_TEST_VERBOSE=1` (l. 53-55). |
| Registo no CTest | `OR/tests/CMakeLists.txt` | Um executável por suite. 20 suites base (l. 2-23, ciclo l. 127-132), 3 de stream só com `ORBISLINK_ENABLE_STREAM` (l. 26-35), `test_fpkg`/`test_targz` só com OpenSSL (l. 38-49), 7 condicionadas a Qt/store (l. 51-125), integração Python (l. 134-142, timeout 180 s). |
| Contagem | — | 32 ficheiros `test_*.cpp`; até 33 entradas CTest consoante as opções. `docs/status.md:188` diz "28 suites" (desatualizado). Sem Qt: 27/27 (ver `docs/baseline.md` §1). |
| Integração | `OR/tests/integration/run_integration.py` | Lança `mock_console.py` com portas livres (l. 100-116) e conduz o `orbislink-cli`: serviços, inspect, install direto, FTP put/get/mv/rm, cortes de ligação. **Não toca em Remote Play.** |
| Smoke GUI | `OR/scripts/screenshots.sh`, `OR/scripts/gui-selftest.sh` | Xvfb + mock; tira PNG mas **não compara com baseline** — só falha se a janela não abrir (cabeçalho l. 1-9). |
| Checks estáticos | `OR/scripts/check-qml.py`, `check-win32-names.py`, `check-workflows.py` | Chamados em `ci.yml:49-60`. |

CI (`OR/.github/workflows/ci.yml`, 530 linhas):

| Job | Gatilho | Faz |
|---|---|---|
| `linux` (l. 23-68) | todos os push/PR | configure com `-DORBISLINK_WARNINGS_AS_ERRORS=ON -DORBISLINK_ENABLE_STREAM=ON` (l. 42), build, checks estáticos, **guarda: falha se `liborbislink_stream.a` não existir** (l. 61-66, "otherwise the stream tests would silently disappear"), `ctest --output-on-failure` (l. 68). |
| `linux-gui` (l. 70-105) | todos | build Qt 6, screenshots contra o mock, selftest de drag-and-drop, upload dos PNG como artefacto. |
| `windows-gui`, `windows` mingw+Wine, `windows-msvc` | só PR / manual / cron (`if: github.event_name != 'push'`, l. 124, 465, 514) | build + testes em Wine (`scripts/test-windows-wine.sh`) / MSVC + ctest (l. 530). |

Release (`OR/.github/workflows/release.yml`): push ao ramo `beta` publica prerelease `vX.Y.Z-dev.N`
(l. 8-14, 24, 95); cada ficheiro leva `<ficheiro>.sha256` (l. 609-614) e as notas levam uma secção
`### SHA-256` (l. 770-777). É este o contrato que `test_update.cpp` testa.

### 1.2 OrbisLink — o que cada suite cobre e relevância para o TV

| Suite | Cobre | Relevância TV |
|---|---|---|
| `tests/test_update.cpp` (294 l.) | SHA-256 contra vetores NIST (l. 13-30) e ficheiro inexistente ≠ hash vazio (l. 32-47); parse de versões com/sem `v` (l. 49-71); ordenação semver com prerelease numérica (l. 73-88); versão ilegível nunca ganha (l. 90-96); parse da resposta GitHub, draft ignorado, escolha do asset e do `.sha256` do próprio ficheiro (l. 143-202); canal Stable ignora prereleases (l. 204-219); não oferece o instalado nem faz downgrade (l. 221-236); Stable avisa de beta mais recente (l. 238-254); resposta ilegível não inventa releases (l. 256-263); release sem asset da plataforma (l. 265-273); repositório mal configurado (l. 275-284); canal por nome (l. 286-292). | **Alta** — casos a portar para Kotlin (§3). |
| `tests/test_stream_discovery.cpp` (211 l.) | `FakeConsole` UDP em 127.0.0.1 porta 0 (l. 22-101); respostas PS4 pronta/standby (l. 103-123); estado, nome, id, versão, jogo, porta, target (l. 127-146); standby (l. 148-158); pedido `SRCH` com versão de protocolo (l. 160-170); ninguém responde → nada inventado (l. 172-183); `peek` não mexe no trace (l. 185-202); wakeup sem credencial recusa (l. 204-209). | **Alta** — fixtures e casos de parsing. |
| `tests/test_stream_credentials.cpp` (261 l.) | hex ida/volta e rejeição (l. 39-58); Account ID base64 de 8 bytes (l. 60-79); guardar/ler, PS5 guardada sem flag continua PS5 (l. 99-117); várias consolas, re-registo substitui, esquecer, uma conta por registo, credencial de wakeup, ficheiro corrompido não derruba a app (l. 119-261). | **Alta** — mesma semântica no armazenamento cifrado do TV. |
| `tests/test_account_id.cpp` (120 l.) | Account ID em hex/decimal/base64, **ordem little-endian** (cabeçalho l. 1-8, casos l. 14-120). | **Alta** — o registo no TV pede o Account ID. |
| `tests/test_settings.cpp` (528 l.) | definições de stream fora de gama corrigidas (l. 84-96) e válidas (l. 98-109); canal Stable por omissão uma vez (l. 42); logs sem dados sensíveis (l. 139-152). | **Média/alta** — validação de definições e redação de logs. |
| `tests/test_console_locator.cpp` (77 l.) | consola que mudou de IP encontrada por host-id/MAC, nunca por palpite (l. 35-77). | **Média** — reconexão após DHCP. |
| `tests/test_keyboard_map.cpp` (93 l.) | teclas Qt → botões chiaki, troca em conflito, teclas reservadas (l. 14-93). | **Média** — o conceito (teclas reservadas para sair do stream, remap sem duplicados), não o código. |
| `tests/test_pcm_convert.cpp`, `test_pcm_queue.cpp` | conversão 48 kHz, fila que conta o que entra e sai. | **Baixa/média** — a ideia "contabilizar in/out" serve para diagnosticar áudio no Android. |
| Restantes (pkg, FTP, store, saves, cheats, payload, install queue, fpkg, targz, http server, rpi, library, shelf, organizer, backdrop, sfo, json) | Funcionalidades fora do âmbito do TV. | Nenhuma. |

Lacunas conhecidas do OrbisLink que o TV não deve herdar:

- `docs/status.md:208` — não há teste de sessão com vídeo sintético ("a test that does not need a console is missing").
- O download + verificação SHA-256 do update vive no controlador Qt (`src/orbislink/qt/app_controller.cpp:3830-3905`) e **não tem teste unitário**; só `parseReleases`/`pick` são testados.
- Sem SHA publicado, o desktop instala na mesma, só com aviso (`app_controller.cpp:3897-3902`).
- Os ramos HTTP de `UpdateChecker::check()` (sem rede, 404, 403/429, 5xx — `src/orbislink/update/update_checker.cpp:208-234`) não têm teste (precisam de rede).
- Screenshots sem comparação com baseline.

Padrões que vale a pena copiar:

- Servidores falsos locais em porta 0, sem rede externa (`test_stream_discovery.cpp:32-49`).
- Guarda contra testes nativos que desaparecem em silêncio (`ci.yml:61-66`).
- Comentário em cada teste a dizer **porquê** (o sintoma real que evita).
- Legenda de estado que distingue "testado contra mock" de "confirmado em consola real" (`docs/status.md:8-13`, `README.md:27-32`) e checklist manual (`README.md:532-551`).

### 1.3 mock-console (`OR/tools/mock-console/`)

`mock_console.py` (1163 l.) simula:

| Serviço | Classe / linhas | Útil para o TV? |
|---|---|---|
| FTP anónimo (2121) com PASV/EPSV, cortes simulados | `FtpSession`/`FtpServer` l. 41-417 | Não (fora de âmbito). |
| Remote Package Installer (12800), DPI v2, Prospero Manager, Titan Core, ShadowMountPlus | l. 420-891 | Não. |
| **Discovery Remote Play** (resposta HTTP-em-UDP, 200 pronta / 620 standby, PS4 ou PS5) | `DiscoveryServer` l. 899-963; opções `--discovery-port/-state/-name/-ps5` l. 1046-1054 | **Sim**, com limites (abaixo). |
| Payload loader (9021/9090) | `PayloadLoader` l. 965-1021 | Não. |

Limites para o TV:

- Só responde a datagramas com `SRCH` (l. 957); **ignora `WAKEUP`** (não confirma o wakeup) e **não simula registo (9295/TCP), ctrl (9295/TCP), stream/takion (9296/UDP) nem senkusha (9297/UDP)** — portas em `OR/docs/validation.md:12-26`. Qualquer coisa depois da descoberta exige PS5 real.
- O chiaki-lib envia o `SRCH` sempre para a porta fixa 987 (PS4) ou 9302 (PS5) (`CK/lib/src/discovery.c:474-476`). Para um teste no emulador o mock tem de escutar em **9302** no host (não privilegiada; 987 precisa de root) e a app tem de sondar `10.0.2.2` por unicast. Que o UDP do emulador para `10.0.2.2` funciona assim: **a confirmar num spike**. Broadcast não atravessa o NAT do emulador.
- `--print-ports` (l. 1067, 1134) devolve as portas em JSON, o que permite a um script do host passar a porta ao teste instrumentado (`-e mockPort ...`).

### 1.4 chiaki-ng — testes do chiaki-lib

| Item | Onde |
|---|---|
| Framework | munit (`CK/test/munit/`), um executável `chiaki-unit`, CTest `unit` (`CK/test/CMakeLists.txt:34-35`). |
| Ativação | `option(CHIAKI_ENABLE_TESTS ... ON)` (`CK/CMakeLists.txt:12`, `281-284`). **Desligado** no OrbisLink (`OR/cmake/ChiakiLib.cmake:50`) e na app Android (`CK/android/app/build.gradle:35`). |
| Suites (`CK/test/main.c:23-113`) | `seq_num` (16/32 bits), `key_state`, `reorder_queue`, `http` (`/response_parse`), `rpcrypt` (bright/ambassador/IV PS4 e PS5), `gkcrypt` (ECDH, key stream, GMAC), `takion` (`/av_packet_parse`, `/av_packet_parse_real_video`, `/send_buffer`, `/format_congestion`), `fec`, `regist` (payload de pedido PS4 <10), `aia` (só sem mbedTLS), `bitstream` (SPS H.264/H.265), `ffmpegdecoder` (só com `CHIAKI_ENABLE_FFMPEG_DECODER`, `CK/test/CMakeLists.txt:30-32`). |
| Fixtures | `fec_test_cases.inl` (3081 l.), `takion_av_packet_parse_real_video.inl` (pacotes de vídeo reais), `aia_fixtures.inl`. |
| Não coberto | `discovery.c` (o parser `chiaki_discovery_srch_response_parse` é `CHIAKI_EXPORT` em `lib/src/discovery.c:91` mas **não está no header público**; `chiaki_http_response_parse` está, `lib/include/chiaki/http.h:33`), máquina de estados da sessão, ctrl, streamconnection, senkusha, feedback (rumble/trigger effects), JNI Android. |
| CI upstream | 21 workflows em `CK/.github/workflows/`, todos de build/empacotamento. Pesquisa por `ctest`, `chiaki-unit`, `CHIAKI_ENABLE_TESTS`, `gradle`, `android`: **não encontrado** — o `chiaki-unit` não corre no CI upstream e não há workflow Android. |

### 1.5 chiaki-ng — app Android

| Item | Onde |
|---|---|
| Testes unitários | JUnit 4.13.2 (`CK/android/app/build.gradle:135`). 3 ficheiros: `app/src/test/java/com/metallic/chiaki/common/MacAddressTest.kt` (74 l.), `MacAddressJsonTest.kt` (40 l.), `lib/ControllerStateTest.kt` (50 l., fusão de estados de comando). |
| Instrumentados (`androidTest`) | **não encontrado**. |
| Build | compileSdk/targetSdk 35, minSdk 24, NDK 28.2.13676358, CMake 3.22.1 (`build.gradle:24-32, 71-73`); FFmpeg e Opus desligados, flags de páginas de 16 KB (`build.gradle:35-50`). |
| Descodificação | MediaCodec NDK, `video/hevc` ou `video/avc` (`app/src/main/cpp/video-decoder.c:90-117`). |
| Manifest TV | `leanback` e `touchscreen` com `required="false"` (`AndroidManifest.xml:5-10`), `LEANBACK_LAUNCHER` (l. 45). |
| Input | `session/StreamInput.kt:123-205`. **O D-pad por `KEYCODE_DPAD_*` está comentado** (l. 143-147, "dpad handled by MotionEvents"): só o HAT do gamepad (`AXIS_HAT_X/Y`, l. 189-200) chega à consola; L2/R2 por tecla viram 0/255 (l. 131-138); troca ✕/○ opcional (l. 148-151). |

Factos do chiaki-lib que limitam a matriz de testes:

- Resoluções: só 360p/540p/720p/1080p (`CK/lib/include/chiaki/session.h:59-62`); fps 30/60 (l. 67-68). **4K não existe nos presets** — fica fora da matriz.
- Codecs: H.264, H.265, H.265 HDR (`CK/lib/include/chiaki/common.h:98-100`).
- Motivos de fim de sessão: `CHIAKI_QUIT_REASON_*` (`session.h:96-110`) — base do fake da sessão.

### 1.6 O que é reutilizável para o TV

| Ativo | Como reutilizar |
|---|---|
| Casos de `test_update.cpp` | Portar 1:1 para testes JUnit do `:updater` (lista em §3, coluna "Origem"). As strings JSON (`kGitHubReply`, l. 102-139) servem de fixtures, trocando `-setup.exe` por `.apk`. |
| Respostas de discovery (`test_stream_discovery.cpp:104-123`, variante PS5 em `mock_console.py:933-949`) | Fixtures de texto para o parser (JVM, se o parser for Kotlin; ou teste nativo, se for o do chiaki-lib via JNI). |
| `mock_console.py` (`DiscoveryServer`) | Teste instrumentado de discovery no emulador (com os limites de §1.3). Sem cópia: chamar a partir do submódulo/referência ou copiar só `DiscoveryServer` (~65 linhas) se o OrbisLink não estiver disponível no CI do TV — **decisão**. |
| Casos de `test_account_id.cpp` e `test_stream_credentials.cpp` | Portar para o armazenamento de credenciais do `:remoteplay`. |
| `chiaki-unit` | Correr no host Linux do CI do TV (ctest), com `CHIAKI_ENABLE_TESTS=ON`. As dependências apt já estão listadas em `OR/.github/workflows/ci.yml:38-40`. |
| `ControllerStateTest.kt` | Portar tal como está para o tipo de estado de comando do TV. |
| Guarda "biblioteca nativa existe" (`ci.yml:61-66`) | Equivalente TV: falhar se o APK não tiver o `.so` em cada ABI. |
| Checklist manual (`README.md:532-551`) e legenda ✅/🟡 | Base dos níveis de verificação (§6) e do plano físico (§4.3). |

---

## 2. Pirâmide proposta

```text
                ┌──────────────────────┐  manual, por release Stable
                │  PS5 real (físico)   │  latência, codecs, rede, DualSense
               ┌┴──────────────────────┴┐ manual/ADB, por release Beta
               │  Box Xiaomi (físico)   │ arranque, D-pad, decoder, updater real
              ┌┴────────────────────────┴┐ CI (nightly → PR quando estável)
              │ Instrumentados emulador TV│ JNI carrega, MediaCodec, discovery vs mock
             ┌┴──────────────────────────┴┐ CI por PR
             │ Compose UI + screenshots   │ D-pad/foco, Roborazzi (JVM, Robolectric)
            ┌┴────────────────────────────┴┐ CI por PR
            │ Nativos host (chiaki-unit)   │ crypto, takion, FEC, bitstream
           ┌┴──────────────────────────────┴┐ CI por PR — a maioria dos testes
           │ Unitários JVM                  │ updater, sessão (fake), input, parsing
           └────────────────────────────────┘
```

### 2.1 Unitários JVM (base)

- **O quê**: tudo o que é lógica sem Android: semver/canais/escolha de release, parse da API GitHub,
  verificação SHA-256 em streaming, mapeamento tag→`versionCode`, parser de discovery, máquina de estados
  da sessão contra `FakeRemotePlayRepository`, ViewModels, mapeamento de input, validação de definições,
  redação de logs, conversões de Account ID.
- **Ferramentas**: `kotlinx-coroutines-test` (`runTest`, `StandardTestDispatcher`), Turbine
  (`flow.test { awaitItem() }`) para `StateFlow`/`Flow` de estados, um servidor HTTP falso para o updater
  (MockWebServer do OkHttp ou `MockEngine` do Ktor — depende do cliente HTTP escolhido).
- **Regra de desenho que torna isto possível**: o mapeador de input recebe valores simples
  (`keyCode`, `action`, eixos `Float`), não `KeyEvent`/`MotionEvent`; o updater recebe um `Clock` e um
  `StorageInfo` injetáveis. Assim não é preciso Robolectric para a maioria dos testes.
- **JUnit 4 vs JUnit 5**: os três módulos propostos são Android (`docs/architecture.md` §2), onde JUnit 5
  exige o plugin de terceiros `de.mannodermaus.android-junit5`, e o Robolectric e as regras de Compose
  (`createComposeRule`) são JUnit 4. **Recomendação: JUnit 4 em todo o lado** (zero plugins, um só runner).
  JUnit 5 só se aparecer um módulo Kotlin/JVM puro. Decisão em §8.

### 2.2 Nativos (chiaki-lib no host)

- Job Linux que configura o chiaki-ng com `-DCHIAKI_ENABLE_TESTS=ON -DCHIAKI_ENABLE_GUI=OFF
  -DCHIAKI_ENABLE_CLI=OFF` e corre `ctest --output-on-failure`. Protege contra regressões ao atualizar o
  submódulo (crypto de registo PS5, takion, FEC, bitstream H.265).
- Se o JNI próprio do `:remoteplay` tiver lógica C não trivial (conversão de estruturas, filas), testes
  C no mesmo CMake com munit (já vem no submódulo — sem dependência nova).
- Teste nativo novo recomendado: parse de discovery com as fixtures de §1.6 via
  `chiaki_http_response_parse` (público). `chiaki_discovery_srch_response_parse` não está no header
  público — usar só se o JNI o declarar explicitamente (decisão do Agente de Remote Play).
- Opcional (nightly): compilar `chiaki-unit` para a ABI da box e correr por `adb shell` na box/emulador.
  Útil se a box tiver userspace de 32 bits (ver §5), onde crypto/endianness merecem confirmação.

### 2.3 Robolectric — sim, mas só onde é preciso

- Necessário de qualquer forma para Compose UI tests e Roborazzi na JVM.
- Usar para: navegação Compose, foco D-pad, `DataStore`/preferências, cenários com `KeyEvent` reais.
- Não usar para: `PackageInstaller`, `MediaCodec`, JNI, rede real — o Robolectric falsifica-os e daria
  falsa confiança. Esses vão para instrumentados ou físicos.
- Qualificador TV a validar no spike: `@Config(qualifiers = "w960dp-h540dp-land-television-xhdpi")`
  (1920×1080 a xhdpi; a densidade real da box **a confirmar com `adb shell wm density`**).

### 2.4 Compose UI tests com foco D-pad

Objetivo: provar que **há sempre um elemento focado**, que as setas levam onde devem e que o Back
faz o esperado. Exemplo (API `androidx.compose.ui.test`, `performKeyInput` é `@ExperimentalTestApi`):

```kotlin
@get:Rule val rule = createComposeRule()

@Test fun direita_passa_para_a_consola_seguinte() {
    rule.setContent { ConsoleList(consoles = twoFakeConsoles, onSelect = {}) }
    rule.onNodeWithTag("console-0").performSemanticsAction(SemanticsActions.RequestFocus)
    rule.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionRight) }
    rule.onNodeWithTag("console-1").assertIsFocused()
}
```

Casos mínimos por ecrã:

| Caso | Verificação |
|---|---|
| Foco inicial | ao entrar no ecrã, `onNode(isFocused())` existe e é o elemento previsto |
| Setas | cada direção move para o vizinho esperado; nos extremos não se perde o foco |
| OK / centro | `Key.DirectionCenter` e `Key.Enter` ativam o elemento focado |
| Back | `Key.Back` volta ao ecrã anterior e **restaura o foco** no elemento de onde se saiu |
| Ecrã vazio / erro | mesmo sem consolas ou com erro, há um botão focado (ex.: "Adicionar consola", "Tentar de novo") |
| Diálogos | o foco fica preso no diálogo e volta ao sítio ao fechar |
| Stream | no ecrã de stream as setas **não** movem foco da UI: vão para o input da consola; só a combinação de saída definida (ex.: Back longo) abre o menu |

No emulador/box, repetir os casos críticos com UiAutomator (`UiDevice.pressDPadRight()`,
`pressBack()`), porque aí o evento passa pelo sistema de input real (repetição de tecla, travessia de foco
do sistema).

### 2.5 Screenshot tests — Roborazzi vs Paparazzi

| Critério | Roborazzi | Paparazzi |
|---|---|---|
| Motor | Robolectric (Native Graphics) | layoutlib (o do preview do Android Studio) |
| Interação antes da captura (D-pad, foco, cliques) | Sim — mesmo teste Compose com `performKeyInput` e depois `captureRoboImage()` | Não nativamente — render estático; o estado de foco teria de ser forçado no código de preview |
| Reutiliza infraestrutura | Sim: o Robolectric já é preciso para §2.3/§2.4 | Não: runtime à parte, incompatível com Robolectric no mesmo módulo de teste |
| Velocidade | Mais lento (arranque Robolectric) | Mais rápido |
| Vídeo (`SurfaceView`/MediaCodec) | Não renderiza | Não renderiza |

**Recomendação: Roborazzi.** No TV o maior risco visual é o **estado de foco** (anel/escala de foco
invisível ou cortado com overscan), e só o Roborazzi o captura depois de navegar com D-pad no mesmo teste.
Baselines versionadas no repo; `verify` no CI por PR; `record` só por tarefa explícita, nunca automática.
Capturar a 1920×1080 com e sem foco em cada elemento principal. O ecrã de stream é capturado com um
placeholder no lugar do vídeo. **Não adicionar a dependência agora** — decisão em §8.

### 2.6 Instrumentados em emulador Android TV (CI)

- Alvos: API 31 e API 34, imagem **android-tv** (ou google-tv). Disponibilidade de imagens **x86_64**
  para TV nestas APIs: **a confirmar com `sdkmanager --list | grep -E "android-tv|google-tv"`** — as
  imagens TV eram historicamente só x86. Se não houver x86_64, usar x86 e incluir essa ABI no build de teste.
- Runner: GitHub Actions `ubuntu-latest` com KVM; ação `reactivecircus/android-emulator-runner`
  (terceiros — decisão) ou Gradle Managed Devices (suporte a imagens TV **a confirmar**).
- O build de teste tem de incluir a ABI do emulador além das ABIs da box.
- Conteúdo (pequeno e estável — é o nível mais lento e instável):
  1. App arranca pelo `LEANBACK_LAUNCHER`, primeiro ecrã com foco (UiAutomator).
  2. `System.loadLibrary` do JNI e uma chamada trivial (ex.: versão/`errorCodeToString`) — prova que o
     `.so` certo foi empacotado.
  3. **Vídeo sintético**: alimentar o decoder do `:remoteplay` com um elementary stream H.264 e outro
     HEVC curtos (fixtures geradas uma vez no host, versionadas em `src/androidTest/assets`) e verificar
     que saem N frames numa `Surface`/`ImageReader`. Preenche a lacuna do OrbisLink
     (`docs/status.md:208`). Os codecs do emulador são software — prova o caminho, não o desempenho.
  4. Discovery contra `mock_console.py --discovery-port 9302 --discovery-ps5 --print-ports` no host,
     sondando `10.0.2.2` (ver limites em §1.3).
  5. Fluxo do `ApkInstaller` com APKs de fixture (§3): até ao diálogo do sistema; confirmar/cancelar com
     UiAutomator. Que o diálogo é automatizável no emulador TV: **a confirmar**.

### 2.7 Testes físicos manuais

Na box Xiaomi (nível *Device verified*) e com PS5 (nível *PS5 verified*). Plano em §4.3; checklist
versionado em `docs/` e preenchido por release, à maneira de `OR/README.md:532-551`.

---

## 3. Updater — matriz de casos

Contexto: `UpdateRepository` + `ApkInstaller` (`docs/architecture.md` §4). Coluna **Nível**: J = JVM
unitário (servidor HTTP falso / fakes), I = instrumentado (emulador), D = box real.
Coluna **Origem**: teste do OrbisLink a portar, quando existe.

| # | Caso | Como simular | Resultado esperado | Nível | Origem |
|---|---|---|---|---|---|
| U1 | Sem rede (DNS/timeout/ligação recusada) | servidor falso desligado; na box, desligar Wi-Fi/Ethernet | estado `Error(NoNetwork)`, nada descarregado, sem crash, retry manual possível | J, D | `update_checker.cpp:208-213` (sem teste) |
| U2 | 403 com `X-RateLimit-Remaining: 0` / 429 | servidor falso | mensagem "esperar", respeita `X-RateLimit-Reset`/`Retry-After`, **não** re-tenta em loop | J | `update_checker.cpp:223-228` (sem teste) |
| U3 | 404 (repo privado/renomeado) | servidor falso | mensagem específica, não "sem novidades" | J | `update_checker.cpp:214-221` |
| U4 | 5xx | servidor falso | erro genérico com código | J | `update_checker.cpp:229-234` |
| U5 | Corpo vazio, não-JSON, `[]`, entrada sem `tag_name` | fixtures | nenhuma release inventada | J | `test_update.cpp:256-263` |
| U6 | Release `draft` | fixture | ignorada | J | `test_update.cpp:146-147` |
| U7 | Release sem asset `.apk` | fixture | mostra notas/página, sem botão instalar | J | `test_update.cpp:265-273` |
| U8 | Vários assets (`.apk`, `.apk.sha256`, outros `.sha256`, `.aab`) | fixture | escolhe o `.apk` e o `.sha256` **do próprio ficheiro**; SHA nas notas também lido | J | `test_update.cpp:166-202` |
| U9 | Sem SHA-256 publicado | fixture | **proposta: recusar instalar** (o desktop instala com aviso, `app_controller.cpp:3897-3902`) — decisão | J | — |
| U10 | SHA-256 errado | servidor serve bytes diferentes | ficheiro apagado, não instala, mensagem clara | J, I | `app_controller.cpp:3877-3884` |
| U11 | `.sha256` malformado (≠ 64 hex) | fixture | tratado como ausente → U9 | J | `app_controller.cpp:3850-3856` |
| U12 | APK de outro package | APK de fixture com `applicationId` diferente | recusado **antes** do `PackageInstaller` | J (apksig) ou I (`getPackageArchiveInfo`) | — |
| U13 | APK com outro certificado | fixture assinada com keystore de teste B | recusado antes; se escapar, o sistema dá `INSTALL_FAILED_UPDATE_INCOMPATIBLE` e a app mostra-o em palavras | J (apksig), I | — |
| U14 | `versionCode` inferior/igual (downgrade) | fixture | não é oferecido; se escapar, `INSTALL_FAILED_VERSION_DOWNGRADE` traduzido | J, I | `test_update.cpp:221-229` |
| U15 | Tag mais nova mas `versionCode` menor (release mal feita) | fixture | recusado; e um check de release no CI garante monotonia tag↔`versionCode` | J + gate de release | — |
| U16 | Canal Beta→Stable (em `1.3.0-beta.2`, último Stable `1.2.1`) | fixture | nada oferecido (sem downgrade), mensagem a explicar | J | `test_update.cpp:221-236` |
| U17 | Canal Stable→Beta | fixture | oferece a beta mais recente | J | `test_update.cpp:204-219` |
| U18 | Stable sem novidades mas há beta mais recente | fixture | diz que há beta, não "está atualizado" | J | `test_update.cpp:238-254` |
| U19 | Ordem de prereleases (`beta.9` < `beta.10`, `beta` < final, build metadata ignorada) | puro | ordem semver numérica | J | `test_update.cpp:49-88` |
| U20 | `tag_name` ilegível | fixture | nunca ganha | J | `test_update.cpp:90-96` |
| U21 | Versão instalada ilegível | — | no TV usar `PackageInfo.longVersionCode` como verdade; **não** repetir "ilegível conta como antiga" (`update_checker.cpp:164-166`) | J | — |
| U22 | Download interrompido a meio | servidor corta o corpo (ex.: `SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY`) | parcial nunca instalado; retoma com `Range` ou recomeça; progresso coerente | J, D | — |
| U23 | Tamanho recebido ≠ `size` do asset | servidor trunca | falha antes do SHA ou pelo SHA; ficheiro apagado | J | — |
| U24 | Armazenamento cheio | `StorageInfo` falso com pouco espaço; ENOSPC simulado na escrita | verifica espaço antes (tamanho + margem); se falhar a meio, apaga parcial e explica | J, D (encher com cuidado) | — |
| U25 | "Instalar apps desconhecidas" negado | `canRequestPackageInstalls() == false` | ecrã guia; abrir `ACTION_MANAGE_UNKNOWN_APP_SOURCES`; se a Activity não existir na box (`ActivityNotFoundException`), instruções em texto — **a confirmar na box** | J (lógica), I, D | — |
| U26 | Utilizador cancela o diálogo do sistema | UiAutomator / manual | `STATUS_FAILURE_ABORTED` → volta a "disponível", sem lixo | I, D | — |
| U27 | Box entra em standby / app em background a meio do download | manual | retoma ou falha limpa; nada instalado sem verificação | D | — |
| U28 | Redirect do `browser_download_url` (302 para outro host GitHub) | servidor falso com redirect | seguido; só HTTPS; recusa `http://` e hosts fora da allowlist | J | — |
| U29 | Repositório mal configurado | config | falha a dizer porquê | J | `test_update.cpp:275-284` |
| U30 | Canal guardado por nome; nome desconhecido | puro | volta a Stable | J | `test_update.cpp:286-292` |
| U31 | Depois de instalar | manual | app reabre na versão nova; APK em cache apagado | D | — |

APKs de fixture (U12-U15): gerar no CI a partir de um módulo mínimo com dois keystores **de teste**
(não são segredos; nunca a chave de release). Não versionar binários grandes.

---

## 4. Remote Play

### 4.1 Automatizável sem consola

| Área | Teste | Nível |
|---|---|---|
| Discovery — parsing | respostas 200/620/outro código → Ready/Standby/Unknown (`CK/lib/src/discovery.c:102-113`); PS5 pela versão de protocolo `00030010` (`discovery.c:38`, `discovery.h:25-27`); cabeçalhos em falta; lixo; porta de pedido | J ou nativo |
| Discovery — rede local | mock no host, emulador sonda `10.0.2.2:9302` | I |
| Registo — validação | PIN de 8 dígitos; Account ID hex/decimal/base64 com ordem little-endian (portar `test_account_id.cpp`) | J |
| Credenciais | portar `test_stream_credentials.cpp` (várias consolas, re-registo substitui, esquecer, PS5 sem flag, ficheiro corrompido) para o armazenamento cifrado | J (lógica) + I (Keystore) |
| Sessão — máquina de estados | `FakeRemotePlayRepository` que emite estados por script: Idle → Discovering → (Standby → Waking → Ready) → Connecting → Streaming → Stopped/Failed(motivo). Verificar com Turbine: cancelar a meio de Connecting, Back durante Streaming, pedido de PIN de login, timeout de wakeup, cada `CHIAKI_QUIT_REASON_*` (`session.h:96-110`) → mensagem em palavras, `chiaki_quit_reason_is_error` (`session.h:114-117`) distingue fim normal de erro | J |
| Ciclo de vida | `onStop` termina a sessão (`docs/architecture.md` §5); `Surface` destruída antes da sessão parar não crasha | J (ViewModel) + I |
| Input — mapeamento | `keyCode`/eixos → estado do comando: botões A/B/X/Y com e sem troca ✕/○; L2/R2 analógicos (eixos) vs digitais (teclas, 0/255); HAT → D-pad; **`KEYCODE_DPAD_*` do comando da TV** (o chiaki-ng Android ignora-os, `StreamInput.kt:143-147` — decidir e testar o comportamento escolhido); zona morta dos sticks; combinação de saída nunca enviada à consola; dois comandos ao mesmo tempo (fusão, portar `ControllerStateTest.kt`) | J |
| Definições de stream | resolução ∈ {360,540,720,1080}, fps ∈ {30,60}, codec ∈ {H.264, H.265, H.265 HDR}; valores inválidos corrigidos (portar `test_settings.cpp:84-109`) | J |
| Logs | sem Account ID, chaves de registo nem PIN (portar `test_settings.cpp:139-152`) | J |
| Decoder | vídeo sintético H.264/HEVC (§2.6) | I |
| chiaki-lib | `chiaki-unit` | nativo host |

### 4.2 Exige PS5 real

Registo com PIN real, handshake ctrl (9295/TCP), stream/takion (9296/UDP), senkusha (9297/UDP), wakeup
a partir de standby, vídeo/áudio reais, latência, qualidade com perda de pacotes real, PIN de login PSN,
rumble/trigger effects/LED (`session.h:135-186`), comportamento com outra sessão Remote Play ativa
(`CHIAKI_QUIT_REASON_SESSION_REQUEST_RP_IN_USE`).

### 4.3 Plano de testes físicos

Pré-requisitos por sessão de teste: registar build (SHA do commit, versão, canal), modelo e build da box
(comandos de §5), firmware da PS5, rede (tipo, banda, router), comando usado.

| # | Dimensão | Valores | Notas |
|---|---|---|---|
| P1 | Resolução | 720p, 1080p | **4K: N/A** — o chiaki-lib só tem presets até 1080p (`session.h:59-62`). 360p/540p só como fallback de rede. |
| P2 | fps | 30, 60 | confirmar que a TV/box não faz 50 Hz (verificar modo de saída com `dumpsys display`) |
| P3 | Codec | H.264, HEVC; HEVC HDR só se box **e** TV suportarem | suporte do decoder **a confirmar** (§5) |
| P4 | Rede da box | Ethernet (se existir porta ou adaptador USB), Wi-Fi 5 GHz, Wi-Fi 2.4 GHz; PS5 sempre por cabo na mesma LAN | ausência de porta Ethernet nalguns modelos Xiaomi — **a confirmar** |
| P5 | Comando | DualSense por Bluetooth, DualSense por USB, comando da TV (só navegação), gamepad genérico | mapeamento do DualSense depende do kernel da box — **a confirmar com `adb shell dumpsys input`** |
| P6 | Latência | por combinação P1×P2×P3×P4 relevante | método: câmara a 240 fps a filmar TV + comando; carregar num botão com efeito visual imediato; N ≥ 20 amostras; reportar mediana e p95 (ms). Comparar com a mesma medição na PS5 ligada diretamente à TV (referência). |
| P7 | Estabilidade | sessão de 60 min | frames perdidos/visíveis, dessincronização áudio, temperatura/throttling, memória (`adb shell dumpsys meminfo <pkg>` no início e fim) |
| P8 | Reconexão | queda de Wi-Fi 10 s; PS5 vai para standby a meio; router muda o IP da PS5 | estado e mensagem corretos; reconecta ou explica; consola reencontrada por host-id (como `test_console_locator.cpp`) |
| P9 | Sleep/wake da box | box entra em standby com sessão ativa; acorda | sessão termina limpa; ao voltar, a app não fica com ecrã preto nem decoder preso |
| P10 | Wake da PS5 | PS5 em standby → ligar a partir da app | wakeup e ligação; tempo até ao primeiro frame |
| P11 | HDMI-CEC | box e PS5 na mesma TV com CEC ativo | registar se acordar a PS5 muda a entrada da TV, se o standby da box desliga a TV a meio, se o comando da TV envia teclas inesperadas à app |
| P12 | Updater real | Beta→Beta, Beta→Stable, permissão negada/concedida | casos U25-U27, U31 |
| P13 | Áudio | saída HDMI; (microfone do DualSense: fora de âmbito até decisão) | — |

---

## 5. Matriz de compatibilidade

> Tudo nesta secção sobre hardware Xiaomi é **conhecimento geral não verificado neste sprint** — o modelo
> exato da box é desconhecido. Cada célula marcada "a confirmar com ADB" tem de ser preenchida a partir da
> box real antes de fechar minSdk/ABIs (ADR-0004 em `docs/architecture.md` §7).

| Modelo (candidato) | SoC (provável) | Android TV (provável) | ABI userspace | HEVC | Ethernet | Estado |
|---|---|---|---|---|---|---|
| Mi Box S (1.ª geração) | Amlogic S905X-família | 8.1 → 9 | possivelmente 32 bits (`armeabi-v7a`) | sim (provável) | não (provável) | a confirmar com ADB |
| Xiaomi TV Box S (2.ª geração) | Amlogic S905X4-família | 12 | a confirmar | sim (provável) | não (provável) | a confirmar com ADB |
| Mi TV Stick (1080p) | Amlogic S805Y | 9 | possivelmente 32 bits | a confirmar | não | a confirmar com ADB |
| Mi TV Stick 4K | Amlogic S905Y4 | 11 | a confirmar | sim (provável) | não | a confirmar com ADB |
| Modelo real da box | ? | ? | ? | ? | ? | **a confirmar com ADB** |

Comandos para fechar a matriz (só leitura):

```sh
adb shell getprop ro.product.model
adb shell getprop ro.product.device
adb shell getprop ro.build.version.release      # versão Android TV
adb shell getprop ro.build.version.sdk          # API level → minSdk
adb shell getprop ro.board.platform             # família do SoC
adb shell getprop ro.soc.model                  # API 31+
adb shell getprop ro.product.cpu.abilist        # ABIs suportadas (32 vs 64 bits)
adb shell pm list features | grep -E "leanback|touchscreen|bluetooth|ethernet"
adb shell dumpsys media.player                  # (ou) lista de codecs; alternativa abaixo
adb shell ls /vendor/etc/ | grep media_codecs   # depois: adb shell cat /vendor/etc/media_codecs*.xml
adb shell dumpsys display | grep -iE "mode|hdr|refresh"
adb shell wm size; adb shell wm density
adb shell dumpsys input                         # como o DualSense aparece (BT e USB)
adb shell uname -r                              # kernel (driver hid-playstation)
```

O que tem de sair da box para a matriz:

- **ABIs**: se `abilist` só tiver `armeabi-v7a`, o build tem de incluir essa ABI (o chiaki-ng Android
  constrói as ABIs do NDK por omissão; flags de 16 KB em `CK/android/app/build.gradle:48-50`).
- **Decoders**: nomes dos decoders `video/avc` e `video/hevc` (hardware `OMX.amlogic.*`/`c2.amlogic.*`
  vs software `c2.android.*`), resolução/fps máximos, suporte a `FEATURE_LowLatency` (API 30+) — medir com
  um ecrã de diagnóstico na app que lista `MediaCodecList`, porque o ADB não dá isto de forma uniforme.
- **Versões Android TV a cobrir**: emulador API 31 e 34 no CI (pedido do projeto) + a API real da box.
  Se a box for API 28 (Android TV 9), acrescentar um emulador API 28 ao nightly.

---

## 6. Níveis de verificação (usar nos relatórios)

Cada linha de um relatório indica **um** nível — o mais alto atingido — e a evidência. Nunca subir de
nível sem a evidência da coluna da direita. Os níveis são cumulativos a partir de *Build verified*.

| Nível | Significa | Evidência obrigatória |
|---|---|---|
| **Implemented** | código escrito/merged; nada verificado | commit SHA / PR |
| **Build verified** | compila (APK debug e release, todas as ABIs) e passa lint | log ou link do job CI |
| **Automated tests passed** | os testes automáticos que cobrem a funcionalidade passaram (dizer quais: JVM, nativo, Compose, emulador API x) | job CI + nomes dos testes |
| **Device verified** | testado na box Xiaomi real | modelo + `ro.build.version.*` + build da app + passos/checklist + foto ou `adb logcat` quando relevante |
| **PS5 verified** | testado de ponta a ponta com PS5 real | o anterior + firmware da PS5 + rede + definições de stream + resultado (ex.: latência mediana/p95) |

Mapeamento com a legenda do OrbisLink (`OR/docs/status.md:8-13`): ✅ "tested against mock" ≈ *Automated
tests passed*; 🟡 "to confirm on a real console" = abaixo de *PS5 verified*. Um teste contra
`mock_console.py` nunca vale como *PS5 verified*.

---

## 7. Gates de CI por PR

Bloqueantes (todos os PR):

| # | Gate | Notas |
|---|---|---|
| G1 | Build `assembleDebug` + `assembleRelease` (assinado com chave de teste) para todas as ABIs da box + a ABI do emulador | avisos Kotlin como erros (equivalente a `-DORBISLINK_WARNINGS_AS_ERRORS=ON`, `OR/.github/workflows/ci.yml:42`) |
| G2 | Android Lint com baseline, falha em erros novos | inclui as verificações TV de origem (`MissingLeanbackLauncher`, `MissingLeanbackSupport`, `ImpliedTouchscreenHardware`) — sem dependências novas |
| G3 | Testes JVM de `:app`, `:remoteplay`, `:updater` (inclui Robolectric/Compose/D-pad) | |
| G4 | Roborazzi `verify` contra baselines versionadas | só depois de a dependência ser aprovada |
| G5 | `chiaki-unit` no host (ctest) | dependências apt de `OR/.github/workflows/ci.yml:38-40` |
| G6 | Guarda de empacotamento: o APK contém o `.so` do JNI em cada ABI; o manifest tem `leanback` e `touchscreen required=false` e `LEANBACK_LAUNCHER` | como `OR/.github/workflows/ci.yml:61-66`; verificação com `apkanalyzer`/`aapt2 dump` do SDK |
| G7 | Workflows válidos | como `OR/scripts/check-workflows.py` |

Não bloqueantes no início:

| # | Gate | Quando |
|---|---|---|
| G8 | Instrumentados no emulador TV API 31 e 34 | nightly + PR que mexa em `:remoteplay` ou no manifest; passa a bloqueante após 2 semanas sem flakiness |
| G9 | `chiaki-unit` na ABI da box por `adb` | nightly opcional, se a box tiver userspace 32 bits |

Gates de release (fora do PR):

- Beta: G1-G8 verdes + checklist *Device verified* do smoke na box (arranque, D-pad, discovery, 1 sessão, update Beta→Beta).
- Stable: o anterior + *PS5 verified* em P1-P6 essenciais (1080p60 HEVC por Wi-Fi 5 GHz e por cabo, se existir) + check de monotonia tag↔`versionCode` contra a release anterior + `.apk.sha256` publicado e SHA nas notas (como `OR/.github/workflows/release.yml:609-614, 770-777`).

---

## 8. Dependências de teste a decidir

Nenhuma foi adicionada. Para decisão do lead:

| Dependência | Para quê | Recomendação |
|---|---|---|
| JUnit 4 (vs JUnit 5 + plugin `android-junit5`) | runner | JUnit 4 em todo o lado (§2.1) |
| `kotlinx-coroutines-test` | `runTest`, dispatchers de teste | sim |
| Turbine | asserções sobre `Flow`/`StateFlow` | sim |
| MockWebServer (OkHttp) **ou** `MockEngine` (Ktor) | servidor HTTP falso do updater | o que acompanhar o cliente HTTP escolhido |
| Robolectric | Compose UI na JVM, qualificadores TV | sim |
| `androidx.compose.ui:ui-test-junit4` | testes Compose e D-pad | sim |
| Roborazzi | screenshots com foco | sim (vs Paparazzi, §2.5) |
| UiAutomator | D-pad pelo sistema real, diálogos do instalador | sim, só `androidTest` |
| `apksig` (Android build tools) | ler package e certificado de APKs na JVM (U12-U13) | sim, se a verificação for feita antes do `PackageInstaller` na JVM; senão `getPackageArchiveInfo` em instrumentado |
| `reactivecircus/android-emulator-runner` (ação de terceiros) vs Gradle Managed Devices | emulador no CI | decidir após confirmar imagens TV (§2.6) |

## 9. A confirmar (abertos)

- Modelo, API, ABIs, decoders e porta Ethernet da box (§5).
- Imagens de emulador Android TV x86_64 para API 31/34 (§2.6).
- UDP do emulador para `10.0.2.2` com o mock (§1.3).
- Se `ACTION_MANAGE_UNKNOWN_APP_SOURCES` existe no Android TV da box (U25).
- Comportamento escolhido para o D-pad do comando da TV durante o stream (§4.1).
- Política sem SHA publicado (U9).
