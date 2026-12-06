# Auditoria — Sprint 0 (relatório integrado)

> Lead Engineer, 2026-12-06. Este documento resume e cruza os relatórios detalhados:
> `docs/audit/chiaki-ng.md` (Agente B), `docs/audit/updater.md` (Agente C), `docs/testing.md` (Agente D),
> `docs/licenses.md` e `docs/security-review.md` (Agente E), `docs/baseline.md` (lead).
> As afirmações críticas dos agentes foram verificadas pelo lead no código (marcadas ✔).

## 0. Lacuna documental

`PLAN_OrbisLink_TV.md` **não existe** em nenhum dos repositórios nem no ambiente. Os requisitos, fases e
critérios de aceitação usados aqui vêm só do `CLAUDE.md` que o utilizador colou na conversa. O `CLAUDE.md`
também não está no repo. **Ação:** o utilizador deve fornecer o plano, ou aprovar o uso do `CLAUDE.md` como plano.

## 1. Repositórios inspecionados

| Repo | Branch / commit | Visibilidade / licença | Conteúdo |
|---|---|---|---|
| `NosferatuZodd7/OrbisLinkTV` | `claude/serene-lamport-2cajw9` @ `a41ea36` (= `main`) | privado durante a auditoria; **público desde 2026-12-06** (confirmado na API do GitHub); ainda sem licença | só `README.md` |
| `NosferatuZodd7/OrbisLink` | `claude/serene-lamport-2cajw9` @ `919685e` | público, AGPL-3.0 | app desktop Qt 6/C++17: instalação de pkg, FTP, Remote Play (chiaki-ng), updater. Última estável `v1.4.3`, última dev `v1.4.4-dev.148` |
| `streetpea/chiaki-ng` (submódulo `OrbisLink/third-party/chiaki-ng`) | `a9a2805` (`v1.10.0-85`) | AGPL-3.0-only + exceção OpenSSL | `lib/` (core C), `android/` (app Kotlin + JNI), `gui/` (Qt), `third-party/` (nanopb, curl, jerasure, gf-complete…) |

Sem LFS e sem alterações locais por commitar. O OrbisLink tem 2 workflows (`ci.yml`, `release.yml`).
O OrbisLinkTV não tem nenhum.

## 2. Estrutura relevante

```text
OrbisLink/
  src/orbislink/update/      updater (núcleo C++ sem Qt)
  src/orbislink/stream/      wrapper C++ do chiaki-lib (discovery, registo, sessão, credenciais)
  src/orbislink/qt/          camada Qt (app_controller, stream_controller, video_bridge, audio_*, gamepad)
  cmake/ChiakiLib.cmake      compila o chiaki-lib sem alterar o submódulo
  tests/                     27 testes ctest + integração com consola mock
  tools/mock-console/        consola PS4/PS5 falsa (discovery, FTP, RPI…)
  .github/workflows/         ci.yml, release.yml
OrbisLink/third-party/chiaki-ng/
  lib/                       chiaki-lib: discovery, regist, session, ctrl, takion, FEC, controller, holepunch
  android/                   app Android antiga (com.metallic.chiaki), View/XML, JNI em app/src/main/cpp
```

## 3. Updater do OrbisLink — localização exata

| Peça | Local |
|---|---|
| Verificação / escolha de release | `src/orbislink/update/update_checker.cpp`: `parseReleases` 78-141, `pick` 143-170, `check` 190-258 |
| SemVer com `-dev.N` | `src/orbislink/update/version.cpp`: `parseVersion` 77-108, `compareVersions` 110-130 |
| SHA-256 próprio | `src/orbislink/update/sha256.cpp`: `sha256File` 143-163 |
| Transporte | `src/orbislink/net/http_client.cpp`: `fetch` 152-204, `download` 213-313 |
| Orquestração Qt | `src/orbislink/qt/app_controller.cpp`: `checkForUpdatesNow` 3729-3777, `installUpdate` 3816-3922 |
| Arranque | `src/orbislink/qt/main.cpp:534-544` (verifica 6 s depois do arranque) |
| UI | `qml/…/UpdateDialog.qml`, `SettingsDialog.qml:1479-1523` |
| Testes | `tests/test_update.cpp` |
| Publicação | `.github/workflows/release.yml` |

Detalhe completo: `docs/audit/updater.md` §1.

## 4. Fluxo de atualização observado

1. Verifica ao arranque (6 s depois, se `check_for_updates` estiver ligado) ou à mão. Não há verificação periódica.
2. Faz `GET https://api.github.com/repos/{repo}/releases?per_page=20`, sem autenticação e sem ETag. O `{repo}` é injetado pelo CI e o utilizador pode editá-lo na UI.
3. Canais:
   - **Stable** ignora as releases marcadas `prerelease`.
   - **Testing** aceita todas.
   - Oferece a release com a maior versão semver, só se for maior do que a instalada. O `release.yml` publica `vX.Y.Z` (estável, por dispatch ou tag) e `vX.Y.Z-dev.N` (prerelease, em cada push para `beta`).
4. Asset escolhido:
   - Windows: o asset `*-setup.exe`. Descarrega para `%TEMP%`, sem retoma.
   - Linux: só abre a página da release.
5. Verifica o SHA-256, tirado das notas da release ou do `<asset>.sha256`. ✔ **Fail-open:** sem hash, instala na mesma e só deixa um aviso no log (`app_controller.cpp:3897-3903`).
6. Lança o instalador NSIS e a app fecha. Não há rollback.

## 5. Componentes do chiaki-ng reutilizáveis

| Componente | Reutilizar? | Como |
|---|---|---|
| `chiaki-lib` (`lib/`: discovery, regist, session, ctrl, takion, FEC, controller, Opus opcional) | **Sim, sem alterações** | Compilado por um CMake próprio do `:remoteplay` (padrão `OrbisLink/cmake/ChiakiLib.cmake:144-145`) |
| `third-party/` do chiaki-ng (nanopb, curl, jerasure, gf-complete) | Sim | Já são submódulos fixados por commit |
| `cmake/*ExternalProject.cmake` (OpenSSL, json-c, miniupnpc) | Como referência | json-c e miniupnpc são descarregados **sem hash**. Ver ADR-0004 |
| `android/app/src/main/cpp/chiaki-jni.c`, `video-decoder.c`, `audio-*.c/cpp` | **Só como referência** | Defeitos confirmados: ✔ display sink nunca definido, o que dá crash com conteúdo protegido (`ctrl.c:995/1005/1467`); deadlock em `set_surface(NULL)`; `return` com o mutex bloqueado no decoder de áudio |
| App Android Kotlin (`com.metallic.chiaki`, View/XML, Room) | Não | UI incompatível com Compose for TV. O package está fixo nos nomes JNI. Sem CI. ✔ O D-pad da TV está comentado no input do stream (`session/StreamInput.kt:143-147`) |
| OrbisLink `stream/` (discovery, registration, account_id, log bridge) | Sim, por port | Só usam STL/POSIX |
| OrbisLink `stream/session.cpp` | Só as lições | Depende do FFmpeg (`AVFrame` na API). Lições a manter: display sink, microfone com 480 amostras, retry após `RP_IN_USE`, `stop()` reentrante |

Recomendação: **ADR-0001 (opção B)**.

## 6. Dependências e licenças

Ver `docs/licenses.md`. Resumo:

- O chiaki-lib é `AGPL-3.0-only` com exceção OpenSSL. O OrbisLink é AGPL-3.0.
- Ao ligar o chiaki-lib no mesmo APK, o **OrbisLink TV tem de ser distribuído sob AGPL-3.0** e o código-fonte correspondente a cada APK tem de estar disponível a quem o recebe.
- "PlayStation", "PS5", "DualSense" e "Remote Play" são marcas da Sony. Não podem aparecer no nome nem no ícone da app.

Ver ADR-0002.

## 7. Estado da build (baseline)

Detalhe em `docs/baseline.md`.

- OrbisLink (job Linux do CI): build OK, **27/27 testes passam**.
- App Android do chiaki-ng: **build debug OK**, com NDK 28.2 e 4 ABIs; as `.so` estão alinhadas a 16 KB. 16/16 testes JUnit passam. O lint dá 0 erros e 152 avisos.
  - Para compilar nesta sessão, as fontes de OpenSSL, json-c e miniupnpc tiveram de ser fornecidas localmente, porque o proxy bloqueia `codeload.github.com`. O hash da OpenSSL foi verificado.
- OrbisLinkTV: nada para construir.

## 8. Compatibilidade Android

| | Conhecido (código) | Desconhecido (precisa de ADB / hardware) |
|---|---|---|
| SO | O chiaki-ng Android usa minSdk 24, target/compile 35, NDK 28.2 e flags de 16 KB page size. **Requisito:** qualquer Android TV minimamente recente → minSdk 28 (ADR-0004). **Dispositivo de referência:** `MITV-AFKR0`, Android TV 11 (API 30), kernel GKI 5.4.210 | `ro.product.cpu.abilist` do dispositivo de referência; comportamento noutras marcas (só emuladores no CI) |
| Vídeo | O chiaki-lib tem presets só até 1080p; o desktop usa sempre H.264; o JNI antigo não usa flags de baixa latência | Decoders HEVC/AVC da box, `FEATURE_LowLatency`, latência real |
| Áudio | O Oboe antigo não recupera de erros nem de mudança de dispositivo | MMAP/exclusive na box, latência HDMI/BT |
| Input | O chiaki apresenta o comando como DS4 se `enable_dualsense=false` | Mapeamento do DualSense no kernel da box, vibrador do comando (API 31+), haptics por BT provavelmente impossíveis |
| Rede | Discovery por broadcast nas portas 987/9302; registo e ctrl em 9295; stream em 9296-9297 | Se a box ou a rede filtram broadcast; Wi-Fi vs Ethernet |
| Hardware | Dispositivo de referência identificado pelo utilizador (screenshot "Acerca de") | **Nada foi testado em dispositivo**: sem ADB ligado à sessão, sem PS5 |

## 9. Riscos técnicos (por severidade)

| Sev. | Risco | Mitigação proposta |
|---|---|---|
| ~~Blocker~~ resolvido | ~~O repo OrbisLinkTV é privado~~ → tornado público pelo utilizador em 2026-12-06. Falta o ficheiro `LICENSE` (D4) | Adicionar `LICENSE` AGPL antes de entrar código |
| Critical | Crash com conteúdo protegido se o display sink não for definido (bug herdável do JNI antigo) | O JNI novo define-o sempre, com um teste |
| Critical | ✔ SEC-01: o registo escreve o payload decifrado (`RP-RegistKey`/`RP-Key`) num hexdump VERBOSE (`regist.c:808-809`). A app antiga regista ao nível ALL e deixa partilhar o log | Portar o filtro do OrbisLink (`chiaki_log_bridge.cpp:81-112`); nada de VERBOSE nem de logcat nativo em release |
| Critical | Updater fail-open e sem autenticidade (desktop) | TV: fail-closed + verificação de package, certificado e versionCode (ADR-0003) |
| Major | OpenSSL 1.1.1w (EOL) no chiaki-lib Android | Decisão D6 |
| Major | Latência do decoder em SoC Amlogic | Medir na box; H.264 por omissão; MediaCodec assíncrono com chaves de baixa latência |
| Major | Variedade de hardware (requisito "qualquer Android TV"): userspace de 32 bits, decoders diferentes por SoC, sem HEVC ou sem modo de baixa latência | `armeabi-v7a` obrigatório; H.264 por omissão; deteção em runtime; emuladores TV de várias APIs no CI |
| Major | Dependências nativas descarregadas sem hash (json-c, miniupnpc) | Submódulos ou `URL_HASH` |
| Major | Credenciais Remote Play em claro (Room no chiaki-ng, JSON no desktop); ✔ `allowBackup="true"` no chiaki-ng; exportação das chaves em JSON em claro (SEC-02/03) | AES-GCM com chave do Keystore, `allowBackup=false` + `dataExtractionRules`, sem exportação de credenciais |
| Major | Assinatura e CI: no chiaki-ng o debug é assinado com a chave de release; no CI do OrbisLink `contents: write` vale para todos os jobs (SEC-06) | Keystore só em secrets ou num Environment protegido; permissões por job |
| Minor | Haptics e gatilhos do DualSense indisponíveis por BT | MVP como DS4 + rumble via VibratorManager |
| Minor | Sem `PLAN_OrbisLink_TV.md` | Decisão D1 |

## 10. Decisões que exigem aprovação (Gate 0)

| # | Decisão | Recomendação do lead | Urgência |
|---|---|---|---|
| D1 | Fonte de requisitos: falta o `PLAN_OrbisLink_TV.md` | Fornecer o plano; até lá, o `CLAUDE.md` serve de plano | antes do Sprint 1 |
| D2 | ✅ **Resolvida (2026-12-06):** repo `OrbisLinkTV` público; as releases do TV ficam nesse repo | — | — |
| D3 | Abordagem Remote Play (ADR-0001) | Opção B: app Compose nova + chiaki-lib intocado + JNI próprio | **antes do Sprint 1** |
| D4 | Licença AGPL-3.0 do OrbisLink TV (ADR-0002) | Aceitar; ecrã "Acerca" com licenças e link para o código-fonte | antes da primeira build distribuída |
| D5 | `applicationId` (irreversível depois de distribuir) | p. ex. `io.github.nosferatuzodd7.orbislinktv`; escolha do utilizador | **antes do Sprint 1** |
| D6 | OpenSSL 1.1.1w (EOL) vs OpenSSL 3 / mbedTLS | MVP com 1.1.1w (já validado pelo chiaki-ng) + tarefa de migração antes da beta pública | Sprint 2 |
| D7 | ✅ **Requisito do utilizador:** qualquer Android TV minimamente recente, de qualquer marca. Proposta: minSdk 28, ABIs `armeabi-v7a`+`arm64-v8a`+`x86_64`, APK universal, deteção de codecs e input em runtime (ADR-0004) | Aceitar | Sprint 1 |
| D8 | Contrato do updater (ADR-0003): canais `stable`/`beta` com `-dev.N`, fórmula do `versionCode`, fail-closed, manifesto JSON, repo fixo no `BuildConfig` | Aceitar | Sprint 4 (contrato já, código depois) |
| D9 | Credenciais: AES-GCM com chave do Keystore (sem dependência nova) vs Tink; `allowBackup=false`; sem exportação de credenciais | Keystore + AES-GCM | Sprint 2 |
| D9b | PSN remoto, holepunch e UPnP ficam fora da v1, só LAN (como no OrbisLink). O chiaki-lib compila-os na mesma | Aceitar | Sprint 2 |
| D9c | Onde assinar as releases: secrets do repo vs GitHub Environment com revisores obrigatórios; manifesto assinado com chave offline (opção forte) ou só fail-closed + certificado (mínimo) | Environment com revisores + mínimo agora; manifesto assinado antes da beta pública | Sprint 4 |
| D10 | DualSense no MVP: DS4 + rumble; haptics/gatilhos como investigação | Aceitar | Sprint 2 |
| D11 | Parcial: o modelo e a versão já são conhecidos (`MITV-AFKR0`, Android TV 11). Para instalar e medir é preciso ADB (computador ligado à sessão por Remote Control, ou correr os comandos de `docs/testing.md` §5 e colar o resultado) | Necessário a partir do fim do Sprint 1 | Sprint 1 |
| D12 | Endurecer o updater desktop (fail-open, corrida na publicação) | Abrir tarefa no repo OrbisLink; fora do âmbito do TV | quando quiseres |
