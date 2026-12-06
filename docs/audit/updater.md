# Auditoria do updater do OrbisLink (desktop) e contrato proposto para o OrbisLink TV

Agente C (Updater / GitHub Actions) — Sprint 0, só leitura.
Fonte auditada: `/home/user/OrbisLink` (versão `project(OrbisLink VERSION 1.4.3)`, `CMakeLists.txt:3`).
Todas as referências `ficheiro:linha` são relativas a `/home/user/OrbisLink` salvo indicação em contrário.
Não foram feitas chamadas de rede, builds nem commits.

---

## 1. Localização exata

### 1.1 Núcleo (C++ sem Qt, `orbislink_core`)

| Ficheiro | Símbolo | Linhas | Papel |
|---|---|---|---|
| `src/orbislink/update/update_checker.h` | `struct ReleaseInfo` | 13-35 | Release tal como o GitHub a descreve (tag, notas, página, `prerelease`, asset, tamanho, `assetSha256`, `assetSha256Url`) |
| idem | `enum class UpdateChannel { Stable, Testing }` | 37 | Canais |
| idem | `updateChannelName` / `updateChannelFromName` | 39-40 | Conversão nome ↔ canal |
| idem | `struct UpdateCheckResult` | 42-48 | `ok`, `updateAvailable`, `message`, `release` |
| idem | `class UpdateChecker` + `Config` | 55-97 (`Config` 58-73) | `repository` (64), `channel` (65), `currentVersion` (66), `assetSuffix` (70), `apiBase = "https://api.github.com"` (71), `timeoutMs = 15000` (72) |
| idem | `platformAssetSuffix()` | 100 | Sufixo do asset por plataforma |
| `src/orbislink/update/update_checker.cpp` | `sha256FromNotes` (anónimo) | 21-48 | Extrai um hash de 64 hex da linha das notas que contém o nome do asset |
| idem | `updateChannelName` | 52-55 | `"testing"` / `"stable"` |
| idem | `updateChannelFromName` | 57-64 | Aceita `testes`/`testing`/`beta` → Testing; `estavel`/`stable` → Stable |
| idem | `platformAssetSuffix` | 66-76 | Windows: `"-setup.exe"`; resto: vazio (só página) |
| idem | `UpdateChecker::parseReleases` | 78-141 | JSON → `std::vector<ReleaseInfo>` |
| idem | `UpdateChecker::pick` | 143-170 | Escolhe a release a oferecer |
| idem | `UpdateChecker::describeNothingNew` | 172-188 | Mensagem "nada de novo" (avisa se o outro canal tem algo) |
| idem | `UpdateChecker::check` | 190-258 | Pedido HTTP + tratamento de erros + `pick` |
| `src/orbislink/update/version.h` / `.cpp` | `struct Version`, `parseVersion`, `compareVersions`, `comparePreRelease` | h:14-30; cpp:29-64 (pre), 77-108 (parse), 110-130 (compare) | SemVer com `-dev.N` |
| `src/orbislink/update/sha256.h` / `.cpp` | `class Sha256`, `sha256Hex`, `sha256File` | h:16-37; cpp:143-163 (`sha256File`) | SHA-256 próprio (sem OpenSSL), devolve vazio se a leitura não chegar ao fim (cpp:159-161) |
| `src/orbislink/net/http_client.h` / `.cpp` | `HttpClient::fetch`, `HttpClient::download` | h:35-72; cpp:152-204 (fetch), 213-313 (download) | Transporte libcurl |
| `CMakeLists.txt` | fontes do updater em `orbislink_core` | 88-90 | Compilação |

### 1.2 Camada Qt (orquestração, threads, UI state)

| Ficheiro | Símbolo | Linhas |
|---|---|---|
| `src/orbislink/qt/app_controller.h` | `Q_PROPERTY updateState/updateMessage/updateVersion/updateNotes/updatePageUrl/updateCanInstall/updateProgress` | 125-133 |
| idem | `checkForUpdatesNow`, `installUpdate`, `openUpdatePage`, `dismissUpdate`, `loadDemoUpdate`, getters | 396-414 |
| idem | `saveUpdateSettings` | 486-487 |
| idem | sinais `updateChanged`, `updateAvailable` | 538-541 |
| idem | membros `updateState_ … updateBusy_` | 706-718 |
| `src/orbislink/qt/app_controller.cpp` | `AppController::version()` | 1390 |
| idem | `setUpdateState` | 3722-3727 |
| idem | `checkForUpdatesNow` | 3729-3777 |
| idem | `openUpdatePage` | 3779-3783 |
| idem | `dismissUpdate` | 3785-3789 |
| idem | `loadDemoUpdate` (só screenshots, `--demo-update`) | 3791-3814 |
| idem | `installUpdate` (download + SHA-256 + lançar instalador) | 3816-3922 |
| idem | `settingsMap` (campos update) / `applySettings` | 3959-3961 / 4043-4045 |
| idem | `saveUpdateSettings` | 4090-4097 |
| `src/orbislink/qt/main.cpp` | versão da app (remove `v` inicial) | 76-83 |
| idem | flag `--demo-update` | 181, 226-227, 455 |
| idem | verificação ao arranque (6 s) | 534-544 |

### 1.3 Definições (persistência)

| Ficheiro | Símbolo | Linhas |
|---|---|---|
| `src/orbislink/settings/settings_store.h` | `checkForUpdates = true`, `updateRepository = ORBISLINK_REPOSITORY_STRING`, `updateChannel = "stable"` | 190-207 |
| idem | `resolveUpdateRepository` (decl.) | 283-284 |
| `src/orbislink/settings/settings_store.cpp` | escrita `check_for_updates` | 177 |
| idem | escrita `update_repository`, `update_repository_default`, `update_channel`, `stable_channel_defaulted` | 221-224 |
| idem | leitura | 378, 446-453 |
| idem | normalização do canal (migração `testes`→`testing`, inválido→`stable`, reposição única para `stable`) | 477-483 |
| idem | `resolveUpdateRepository` | 559-569 |
| idem | caminho `settings.json` | 626 |

### 1.4 QML (UI)

| Ficheiro | Linhas | O quê |
|---|---|---|
| `qml/orbislink/Main.qml` | 583-587 | `UpdateDialog` aberto em `onUpdateAvailable` |
| idem | 615-621 | Timer do modo demo |
| `qml/orbislink/UpdateDialog.qml` | 1-231 | Diálogo "Version X available": "View on GitHub", "Later", "Install now"/"Open the page", notas em texto simples (142-173), barra de progresso (175-206), aviso UAC (208-229). Captura: `docs/images/10-update.png` |
| `qml/orbislink/SettingsDialog.qml` | 190-192, 233-235 | Carrega/guarda `checkForUpdates`, `updateRepository`, `updateChannel` |
| idem | 253-262 | `checkUpdatesNow()`: grava as 3 definições e chama `app.checkForUpdatesNow(false)` |
| idem | 599-609, 621-635 | Entrada "Update check" no rail + mensagem de estado |
| idem | 1479-1523 | Grupo "Updates": interruptor, campo "Repository" (`owner/name`), combo "Channel" = `["Stable", "Testing (branch builds)"]` (1505), botão "Check now" |
| idem | 1540-1543 | `AboutPage { onCheckUpdates: … }` |
| `qml/orbislink/AboutPage.qml` | 17, 24-25, 113-155 | Tag do canal, "Check for updates", links "Source code"/"Releases" (`https://github.com/<repo>`) |

### 1.5 Quem chama o quê

- `main.cpp:538-543` → `AppController::checkForUpdatesNow(true)` 6 s após o arranque, se `settings.checkForUpdates` e fora dos modos screenshot/diagnóstico/selftest.
- `SettingsDialog.qml:256-262` e `AboutPage` (via `SettingsDialog.qml:1542`) → `saveUpdateSettings` + `checkForUpdatesNow(false)`.
- `UpdateDialog.qml:63/69/77` → `openUpdatePage` / `dismissUpdate` / `installUpdate`.
- `checkForUpdatesNow` (`app_controller.cpp:3742-3743`) → thread destacada → `UpdateChecker(config).check()`.
- `installUpdate` (`app_controller.cpp:3837-3921`) → thread destacada → `HttpClient::fetch` (`.sha256`) → `HttpClient::download` → `sha256File` → `QProcess::startDetached`.
- `sha256File` também é usado por `store_controller.cpp:1286,1307` (não relacionado com o updater).

### 1.6 Documentação

- `README.md:21-25` (canais), `README.md:334-358` (tipos de release, branches, "SHA-256 checked before the installer runs").
- `docs/app-guide.md:1157-1163` (secção General/About).
- `docs/status.md:180-182, 199` (estado das funcionalidades do updater).
- `docs/architecture.md`, `docs/specification.md`, `docs/validation.md`: **não encontrado** nada sobre update/release.

---

## 2. Fluxo observado, passo a passo

### 2.1 Quando verifica

- **Arranque**: uma vez, 6000 ms depois de criar a janela, silencioso se não houver novidades (`main.cpp:534-544`). Condicionado por `checkForUpdates` (por omissão `true`, `settings_store.h:195`).
- **Manual**: "Check now" (Settings → General → Updates), "Update check" no rail, "Check for updates" no About (`SettingsDialog.qml:256-262, 602-609, 1516-1522`; `AboutPage.qml:124-130`). Funciona mesmo com `checkForUpdates = false` (`SettingsDialog.qml:1487-1488`).
- **Periódico**: **não encontrado**. Não há timer recorrente nem registo da última verificação.
- **Exclusão mútua**: `updateBusy_` (`std::atomic<bool>`) impede verificação e download em simultâneo (`app_controller.cpp:3731-3732, 3825-3826`); a UI também desativa botões em `checking`/`downloading`.

### 2.2 Endpoint e transporte da verificação

- URL: `GET {apiBase}/repos/{repository}/releases?per_page=20` com `apiBase = "https://api.github.com"` (`update_checker.h:71`; `update_checker.cpp:200-201`).
- `repository` = definição `updateRepository` (`app_controller.cpp:3735`), cujo valor por omissão é `ORBISLINK_REPOSITORY_STRING`, injetado pelo CMake (`CMakeLists.txt:12-22, 162-163`) a partir de `-DORBISLINK_REPOSITORY="${GITHUB_REPOSITORY}"` no CI (`release.yml:281`, `scripts/build-*.sh`). Build local: vazio → `check()` devolve "The update repository is not set" sem rede (`update_checker.cpp:193-198`). Owner/name concretos: **não estão no código** (vêm do CI).
- Cabeçalhos: `Accept: application/vnd.github+json`, `X-GitHub-Api-Version: 2022-11-28` (`update_checker.cpp:204-205`), `User-Agent: OrbisLink` (`http_client.cpp:177`).
- Autenticação: **nenhuma** (repositório público assumido, `update_checker.h:50-54`).
- Timeout: 15 000 ms total e de ligação (`update_checker.h:72`; `http_client.cpp:174-175`). Segue até 5 redirects (`http_client.cpp:178-179`, útil para repositório renomeado). TLS com verificação de par e host (`http_client.cpp:182-183`). `fetch()` não força `CURLOPT_PROXY=""` (ao contrário de `perform()`, `http_client.cpp:48`), pelo que se aplica o comportamento por omissão da libcurl quanto a proxies.
- Rate limiting: 403 ou 429 → mensagem "GitHub asked to wait (rate limit)" (`update_checker.cpp:223-228`). Não lê `X-RateLimit-*` nem `Retry-After`.
- ETag/cache: **não encontrado** (nem `If-None-Match`, nem cache local).
- Outros erros: transporte → "Could not reach GitHub: …" (208-213); 404 → "privado ou nome errado" (214-222); outro não-2xx → "GitHub responded with an error: N" (229-234); lista vazia → "No releases have been published yet." com `ok=true` (237-242).

### 2.3 Parsing e escolha da release

- `parseReleases` (`update_checker.cpp:78-141`): aceita lista ou objeto único (83-91); ignora `draft == true` (97-99) e entradas sem `tag_name` (101-103); lê `name`, `body`, `html_url`, `prerelease` (104-107).
- **Asset**: o último asset cujo nome termina (case-insensitive) em `assetSuffix` (`-setup.exe` no Windows) fica escolhido (125-130); guarda `browser_download_url` e `size`. Assets `*.sha256` vão para um mapa (120-124) e só o `<nomeDoAsset>.sha256` é associado (131-136). O hash nas notas é extraído por `sha256FromNotes` (137; 21-48).
- Releases sem asset da plataforma **não são descartadas** (teste `tests/test_update.cpp:265-273`): no Linux só se oferece a página.
- **Canal** (`pick`, 143-170): `Stable` ignora releases com `prerelease == true` (flag do GitHub, não o sufixo semver) (151-153); `Testing` considera todas. Escolhe a maior versão válida (`parseVersion(tag)`), e só a oferece se for estritamente maior que a instalada; versão local inválida conta como a mais antiga (164-168).
- **SemVer** (`version.cpp`): remove `v`/`V` (84-85), ignora `+build` (89-91), separa pré-release após o primeiro `-` (93-96); `major.minor.patch` com componentes em falta = 0; pré-release comparada por identificadores (numéricos por valor, numérico < alfanumérico, alfanuméricos com `toLower`) (29-64); sem pré-release > com pré-release (31-37). Logo `1.0.1-dev.5 < 1.0.1 < 1.0.2-dev.1`.
- Versão instalada = `QCoreApplication::applicationVersion()` (`app_controller.cpp:1390`), definida a partir de `ORBISLINK_VERSION_STRING` sem o `v` (`main.cpp:80-83`; `CMakeLists.txt:9-10, 248-249`).
- **Nada de novo** no Stable mas há build de teste mais recente → mensagem que o diz (`describeNothingNew`, 172-188).

### 2.4 Download

- Só no clique "Install now" (`UpdateDialog.qml:71-78` → `installUpdate`). Sem asset → abre a página da release no browser (`app_controller.cpp:3818-3824`).
- Destino: `QDir::tempPath()/<assetName>` (ou `orbislink-update.exe`) (`app_controller.cpp:3828-3829`). Escreve diretamente no nome final (sem `.part`), modo `"wb"` (`http_client.cpp:233`).
- Transporte: `HttpClient(20000)` → ligação 20 s, sem timeout total, aborta se < 1 B/s durante 60 s (`http_client.cpp:257-261`); `Accept: application/octet-stream` (249); `User-Agent: OrbisLink` (263); até 10 redirects, necessário porque os assets vivem noutro domínio (264-265); TLS verificado (266-267).
- Retoma: **não** (usa a sobrecarga sem `DownloadOptions`, `resume=false`; `app_controller.cpp:3860`; `http_client.h:60-69`). Em erro o ficheiro é apagado (`http_client.cpp:297-310`).
- Progresso: callback → `updateProgress_` → `updateChanged` (`app_controller.cpp:3862-3872`). Cancelamento: **não** (o callback devolve sempre `true`, 3871).

### 2.5 Validação

1. Hash esperado = hash das notas da release, se existir (`app_controller.cpp:3843`).
2. Senão, se houver `<asset>.sha256`, é descarregado **antes** do binário; aceita a primeira palavra se tiver 64 caracteres (`app_controller.cpp:3844-3858`). Falha desse pedido é ignorada silenciosamente.
3. Após o download, `sha256File(destination)` é comparado; diferença → apaga o ficheiro, estado `error`, "I will not install it." (`app_controller.cpp:3877-3886`).
4. **Sem hash esperado → instala na mesma**, apenas com `logWarning` "only HTTPS vouched for the file" (`app_controller.cpp:3897-3903`).
- Tamanho: `assetSize` é lido (`update_checker.cpp:129`) e guardado (`app_controller.cpp:3771`) mas **nunca comparado**.
- Assinatura (Authenticode, GPG, minisign…): **não encontrado**, nem na app nem nos scripts/workflows.

### 2.6 Instalação, rollback, erros

- `QProcess::startDetached(destination)` sem argumentos (instalador NSIS interativo); a app sai 500 ms depois (`app_controller.cpp:3908-3919`).
- O instalador pede elevação (`RequestExecutionLevel admin`, `packaging/windows/orbislink.nsi:40`) e recusa continuar enquanto `gui\orbislink-gui.exe` estiver bloqueado (`orbislink.nsi:102-117, 121`).
- Falha a lançar → estado `error` "I could not open the installer at …" (`app_controller.cpp:3912-3917`).
- Rollback: **não encontrado** (nem na app, nem no NSIS). O ficheiro descarregado não é limpo depois.

### 2.7 Estado e UI

- Estados (string): `idle`, `checking`, `available`, `downloading`, `ready`, `up-to-date`, `error` (`app_controller.h:125-126, 707`).
- `available` emite `updateAvailable(version)` **mesmo na verificação silenciosa** (`app_controller.cpp:3773-3774`), o que abre o diálogo (`Main.qml:587`). O comentário em `app_controller.h:539-540` ("when the check was not silent") não corresponde ao código.
- "Later" (`dismissUpdate`) só volta a pôr `available`; não persiste nada (`app_controller.cpp:3785-3789`).
- Notas mostradas como texto simples (markdown não renderizado) (`UpdateDialog.qml:142-171`).

### 2.8 Preferências persistidas (`settings.json`, `settings_store.cpp:626`)

| Chave JSON | Campo | Omissão | Refs |
|---|---|---|---|
| `check_for_updates` | `checkForUpdates` | `true` | h:195; cpp:177, 378 |
| `update_repository` | `updateRepository` | `ORBISLINK_REPOSITORY_STRING` | h:200; cpp:221, 447-451 |
| `update_repository_default` | (valor compilado na gravação) | — | cpp:222, 448-449; regra em 559-569 (se o utilizador nunca mudou, segue o repositório do novo build) |
| `update_channel` | `updateChannel` | `"stable"` | h:203; cpp:223, 453, 477-481 |
| `stable_channel_defaulted` | marcador de migração 1.4.0 | — | cpp:224, 482-483 |

"Skip this version", data da última verificação, ETag: **não encontrado**.

### 2.9 Testes (`tests/test_update.cpp`, registado em `tests/CMakeLists.txt:15`)

Cobertos: vetores SHA-256 (13-30), hash de ficheiro e ficheiro inexistente → vazio (32-47), parse de versões (49-71), ordem semver incl. `dev.9 < dev.10` (73-88), versão ilegível nunca ganha (90-96), parse da resposta GitHub e exclusão de drafts (143-164), hash pertence ao ficheiro certo (166-202), Stable ignora prereleases (204-219), não oferece o instalado nem faz downgrade (221-236), aviso de build de teste no Stable (238-254), resposta ilegível (256-263), release sem asset (265-273), repositório mal definido (275-284), nomes de canal (286-292). `resolveUpdateRepository`: `tests/test_settings.cpp:181-190`.
**Não cobertos**: `check()` contra HTTP real/simulado, `installUpdate` (incluindo o caminho fail-open sem hash), conflito notas vs `.sha256`, tamanho.

---

## 3. Contrato de releases atual (desktop)

### 3.1 Workflows

`.github/workflows/release.yml`:
- Gatilhos (`release.yml:19-35`): `push` para branch `beta` e tags `v*` (ignorando `docs/**` e `**.md`); `workflow_dispatch` com input `version` (vazio = build de teste).
- Concorrência: `release-${{ github.ref }}`, cancela apenas pushes de branch (40-42).
- Permissões: `contents: write` ao nível do workflow (49-50), herdado por todos os jobs exceto `appimage` (`contents: read`, 544-545); `release` volta a declarar `contents: write` (586-587).
- Secrets referenciados: apenas `github.token` (como `GH_TOKEN`, 656, 683, 772). Nenhum `secrets.*`.
- Ações de terceiros (fixadas por tag, não por SHA): `actions/checkout@v4`, `actions/cache@v4`, `actions/upload-artifact@v4`, `actions/download-artifact@v4`, `jurplel/install-qt-action@v4` (126), `ilammy/msvc-dev-cmd@v1` (209), `softprops/action-gh-release@v2` (620, 707). FFmpeg descarregado de `BtbN/FFmpeg-Builds/releases/download/latest/…` sem checksum (174-184). (Contraste positivo: `scripts/build-appimage.sh:75-88` fixa linuxdeploy por tag + SHA-256.)

Jobs:
| Job | Linhas | Saída |
|---|---|---|
| `version` | 64-109 | `version` (`vX.Y.Z` ou `vX.Y.Z-dev.N`), `testing` |
| `windows-gui` | 111-454 | artefacto `orbislink-gui-windows-x64` (GUI MSVC com `-DORBISLINK_VERSION_NAME` e `-DORBISLINK_REPOSITORY`, 280-281) + `.pdb` (449-454) |
| `windows` | 456-507 | `scripts/build-windows.sh` → `dist/OrbisLink-<ver>-setup.exe` (artefacto `orbislink-windows-x64`) |
| `linux` | 509-533 | `scripts/build-linux.sh` → `orbislink-<ver>-linux-x86_64.tar.gz` |
| `appimage` | 535-578 | `OrbisLink-<ver>-x86_64.AppImage` (`continue-on-error`) |
| `release` | 580-784 | `.sha256` por ficheiro (609-617); publica; poda; acrescenta SHA-256 às notas (770-784) |

`.github/workflows/ci.yml`: corre em todos os pushes/PRs/dispatch e no dia 1 de cada mês (3-14); não publica releases; build Windows CI usa `ORBISLINK_VERSION_NAME="0.0.0-ci-${GITHUB_SHA}"` (296) e não passa `ORBISLINK_REPOSITORY` → updater "não configurado" nesses builds. Sem bloco `permissions` (aplica-se a predefinição do repositório).

### 3.2 Regras de versão

- Fonte: `project(OrbisLink VERSION X.Y.Z)` em `CMakeLists.txt:3`, lida por `sed` em `release.yml:78`.
- **Estável** (tag push ou dispatch com versão): a tag sem `v` tem de ser igual à versão do CMake, senão falha (`release.yml:97-105`). Tag final `vX.Y.Z`. Pré-releases semver em tags estáveis (ex. `-rc.1`) falham esta verificação.
- **Teste** (push para `beta` ou dispatch sem versão): `vX.Y.Z-dev.$GITHUB_RUN_NUMBER`; se `vX.Y.Z` já existir como tag remota, sobe o patch e emite aviso (`release.yml:87-96`).
- `ORBISLINK_VERSION_NAME` recebe a versão **com** `v` (`release.yml:116, 280`); os scripts removem-no (`build-windows.sh:25`, `build-linux.sh:11`, `build-appimage.sh:19`) e a GUI também (`main.cpp:80-83`).
- Branches: `main` oficial, estáveis publicadas "à mão" a partir dela; `beta` publica um dev por push (`release.yml:21-24`; `README.md:342-353`). **Não há verificação** de que um dispatch estável corre em `main` (`target_commitish: ${{ github.sha }}` do ref escolhido, 713).

### 3.3 Nomes de assets e checksums

| Asset | Origem |
|---|---|
| `OrbisLink-<X.Y.Z[-dev.N]>-setup.exe` | `scripts/build-windows.sh:143` (NSIS) — o único que o updater instala |
| `orbislink-<ver>-linux-x86_64.tar.gz` | `scripts/build-linux.sh:40-42` |
| `OrbisLink-<ver>-x86_64.AppImage` | `scripts/build-appimage.sh:128` |
| `<cada ficheiro acima>.sha256` | `release.yml:609-617` (formato `sha256sum`: `<hash>  <nome>`) |

Hashes também anexados às notas, um por linha: `` `<hash>`  <nome> `` sob `### SHA-256` (`release.yml:770-784`). Não há zip portátil (`build-windows.sh:17-20`). Sem assinatura de código.

### 3.4 Publicação e notas

- Teste: `softprops/action-gh-release@v2`, `prerelease: true`, `make_latest: false`, nome `OrbisLink <ver> (testing)`, corpo fixo com o commit (`release.yml:618-642`). Poda: mantém os 5 dev mais recentes cujo commit é ancestral do atual, apaga os restantes com `--cleanup-tag` (647-675).
- Estável: apaga devs de base ≤ estável (680-700); **se a tag já existir, apaga a release e a tag e volta a publicar** (701-704); publica com `generate_release_notes: true` + corpo fixo (705-766).
- Em ambos, a release é criada já publicada (não draft), os ficheiros sobem depois, e as notas com SHA-256 são editadas num passo seguinte (770-784).

---

## 4. Lacunas de segurança / robustez (desktop)

| # | Severidade | Lacuna | Evidência |
|---|---|---|---|
| S1 | **Critical** | **Fail-open na verificação**: sem hash publicado, ou se o pedido do `.sha256` falhar (rede, 404, corpo inesperado), o instalador é executado com elevação apenas com um aviso no log. A UI promete o contrário (ícone `shield-check` e comentário "only opens after the SHA-256 matches"; README "SHA-256 checked before the installer runs"). | `app_controller.cpp:3843-3858, 3877, 3897-3903, 3912`; `UpdateDialog.qml:4-5, 208-229`; `README.md:357-358` |
| S2 | **Critical** | **Sem autenticidade além de TLS + conta GitHub**: o hash vive na mesma release que o binário (mesmo domínio de confiança, editável por quem tem `contents: write`); sem Authenticode, sem chave de publicador fixada. Quem conseguir publicar uma release com versão maior (token de CI, ação de terceiros comprometida, conta) faz todos os clientes executarem um instalador como administrador. | `update_checker.cpp:109-137`; `release.yml:49-50, 609-617`; ausência de assinatura em `scripts/` e workflows |
| S3 | Major | **Corrida na publicação**: a release fica visível antes de o `.sha256` ser carregado e antes de o hash entrar nas notas; um cliente que verifique nessa janela cai em S1. Também não é verificado o campo `state` dos assets. | `release.yml:618-633, 705-719, 770-784`; `update_checker.cpp:113-130` |
| S4 | Major | **TOCTOU / elevação**: o instalador é gravado em `%TEMP%` (gravável pelo utilizador), verificado, e só depois executado elevado; um processo do mesmo utilizador pode substituí-lo entre a verificação e o UAC. | `app_controller.cpp:3828-3829, 3879, 3912` |
| S5 | Major | **Repositório configurável pelo utilizador** sem fixação do publicador: engenharia social ou adulteração de `settings.json` aponta o updater para outro repositório, cujo instalador corre elevado. | `SettingsDialog.qml:1490-1499`; `app_controller.cpp:4090-4097`; `settings_store.cpp:221, 447-451` |
| S6 | Major | **Cadeia de fornecimento do CI**: `contents: write` ao nível do workflow para jobs de build que executam código de terceiros; ações fixadas por tag, não por SHA; FFmpeg `latest` sem checksum; `checkout` com credenciais persistidas por omissão nos jobs de build. | `release.yml:49-50, 121-124, 126, 174-184, 209, 463, 516, 620, 707` |
| S7 | Minor | Releases mutáveis: uma estável republicada apaga e recria a mesma tag; o mesmo número de versão pode corresponder a binários diferentes. | `release.yml:701-704` |
| S8 | Minor | Tamanho do asset nunca validado. | `update_checker.cpp:129`; `app_controller.cpp:3771` |
| S9 | Minor | Canal decidido só pela flag `prerelease` do GitHub: uma tag `-dev.N` marcada por engano como não-prerelease chega ao Stable. Versão local inválida → qualquer release é oferecida (possível downgrade em builds mal versionados). | `update_checker.cpp:151-153, 164-168` |
| S10 | Minor | Sem ETag/cache, sem leitura de `X-RateLimit-Reset`/`Retry-After`, sem intervalo mínimo entre verificações. | `update_checker.cpp:200-206, 223-228` |
| S11 | Minor | Redirects sem restrição de protocolo (o comportamento por omissão da libcurl permite outros esquemas além de HTTPS). | `http_client.cpp:178-179, 264-265` (nenhum `CURLOPT_REDIR_PROTOCOLS*` em `src/`) |
| S12 | Minor | Download não cancelável, sem retoma, sem `.part`, ficheiro não limpo após instalar; sem rollback. | `app_controller.cpp:3860-3872`; `http_client.cpp:233` |
| S13 | Minor | Diálogo abre também na verificação silenciosa (comentário do sinal desatualizado) e sem verificar se há sessão Remote Play ativa; "Later" não persiste. | `app_controller.cpp:3773-3774, 3785-3789`; `app_controller.h:539-540`; `Main.qml:587` |
| S14 | Minor | Vários assets com o mesmo sufixo → ganha o último; comparação de pré-release alfanumérica com `toLower` (SemVer exige ASCII sensível a maiúsculas). | `update_checker.cpp:125-130`; `version.cpp:56-59` |
| S15 | Minor | Dispatch estável não restringido a `main`; dev de uma base inferior à última estável (ex. `beta` com CMake 1.2.x depois de publicar 1.3.0) nunca chega a ninguém (a regra só sobe o patch se a tag exata existir). | `release.yml:87-96, 713` |

Nenhum Blocker para o desktop tal como está (funciona), mas S1+S2 seriam Blockers se copiados para o TV.

---

## 5. Proposta de contrato para o OrbisLink TV (Android)

### 5.1 O que se mantém igual

- Dois canais, mesmos nomes internos de valor: `stable` e `beta`. Ao ler preferências aceitar também `testing`/`testes` → beta e `estavel` → stable (paridade com `update_checker.cpp:57-64`). Rótulo na UI: "Estável" / "Beta (builds de teste)".
- Tags: `vX.Y.Z` (estável, release normal, `make_latest: true`) e `vX.Y.Z-dev.N` (beta, `prerelease: true`, `make_latest: false`), N = `GITHUB_RUN_NUMBER` do workflow de release do TV.
- SemVer com a mesma ordem (`version.cpp`), incluindo `-dev.N < X.Y.Z`. Estável nunca recebe dev; beta recebe dev e estável; nunca se oferece uma versão ≤ à instalada.
- Branches `main` (estáveis por dispatch com versão) e `beta` (um dev por push); poda dos dev mantendo os 5 mais recentes; regra "se `vX.Y.Z` já existe, o dev sobe o patch".
- Verificação de igualdade tag ↔ versão no ficheiro de build (análogo a `release.yml:97-105`), com `versionName` lido de um único sítio (proposta: `gradle.properties` → `VERSION_NAME=X.Y.Z`).
- Repositório injetado pelo CI (`${{ github.repository }}` → `BuildConfig.UPDATE_REPOSITORY`); vazio em builds locais → estado `NotConfigured` sem rede (paridade com `CMakeLists.txt:12-22`, `update_checker.cpp:193-198`).
- Mensagem "não há estável mais recente, mas há beta X" (paridade com `describeNothingNew`).
- `.sha256` por ficheiro no formato `sha256sum`.

### 5.2 O que muda

| Tema | Desktop | TV (proposta) |
|---|---|---|
| Artefacto | `OrbisLink-<ver>-setup.exe` | `OrbisLinkTV-<versionName>.apk` (universal) + `OrbisLinkTV-<versionName>.apk.sha256` + `update-manifest.json` |
| Hash em falta | instala na mesma | **fail-closed**: sem hash → `Available(installable=false)` |
| Autenticidade | nenhuma além de TLS | `packageName` e certificado de assinatura do APK descarregado iguais aos da app instalada (PackageManager), antes de abrir a sessão do PackageInstaller; o próprio Android recusa updates de outro assinante |
| Ordenação | semver | semver **e** `versionCode` monotónico (fonte de verdade para o Android, que recusa downgrade) |
| Instalação | `startDetached` + sair | `PackageInstaller.Session` + confirmação do sistema; atómico (falha deixa a versão antiga intacta) |
| Local do download | `%TEMP%` | `context.cacheDir/updates/` (privado da app) → mitiga S4 |
| Repositório editável na UI | sim | **não** (fixo no `BuildConfig`; teclado no TV é penoso e remove S5) — a confirmar |
| Fallback sem asset | abrir página no browser | no TV normalmente não há browser: mostrar mensagem (opcionalmente QR para a página) |
| Publicação | release publicada antes dos ficheiros | **draft → carregar tudo → verificar → publicar** (fecha S3) |
| Permissões do CI | `contents: write` global | `contents: read` global; `contents: write` só no job de publicação; ações fixadas por SHA; `persist-credentials: false` |

### 5.3 `versionCode` monotónico derivado da versão

```
versionCode = MAJOR·10^8 + MINOR·10^6 + PATCH·10^4 + S
S = 9999           para estável X.Y.Z
S = N              para X.Y.Z-dev.N, com 0 ≤ N ≤ 9998
Limites: MAJOR ≤ 20, MINOR ≤ 99, PATCH ≤ 99  → máximo 2 099 999 999 < 2 100 000 000 (limite Android/Play)
```

Exemplos: `0.1.0-dev.7` → 1 000 007; `0.1.0` → 1 009 999; `0.1.1-dev.8` → 1 010 008; `1.4.3` → 104 039 999.
Propriedades: dentro da mesma base cresce com N; qualquer dev < estável da mesma base (N ≤ 9998 < 9999); estável `X.Y.Z` < qualquer dev de `X.Y.(Z+1)` (diferença ≥ 1); transporte de PATCH/MINOR sem sobreposição. Coincide com a ordem semver para o subconjunto suportado.
Regras de CI: falhar se a versão tiver outra pré-release que não `dev.N`, se algum limite for excedido (incluindo `GITHUB_RUN_NUMBER > 9998`), ou se `aapt2 dump badging` do APK não mostrar o `versionCode`/`versionName` esperados. A mesma função existe no Gradle e num teste unitário que verifica a monotonia numa amostra.
Risco conhecido: `GITHUB_RUN_NUMBER` não reinicia; se um dia passar 9998, trocar N por um contador por base (decisão futura, não agora).

### 5.4 Nomes de assets e manifesto JSON (opcional mas recomendado)

Por release:
- `OrbisLinkTV-<versionName>.apk` (ex.: `OrbisLinkTV-0.2.0-dev.41.apk`)
- `OrbisLinkTV-<versionName>.apk.sha256`
- `update-manifest.json` (nome fixo, para que `https://github.com/<owner>/<repo>/releases/latest/download/update-manifest.json` sirva o canal estável sem gastar rate limit da API)

```json
{
  "schemaVersion": 1,
  "packageName": "<applicationId>",
  "versionName": "0.2.0-dev.41",
  "versionCode": 2000041,
  "channel": "beta",
  "minSdk": 23,
  "apk": {
    "name": "OrbisLinkTV-0.2.0-dev.41.apk",
    "size": 12345678,
    "sha256": "<64 hex minúsculas>"
  },
  "signingCertSha256": ["<64 hex>"],
  "commit": "<git sha>",
  "publishedAt": "2026-12-06T12:00:00Z"
}
```

Regras do cliente: o URL de download vem do `browser_download_url` do asset da API cujo `name == apk.name` (o manifesto não traz URLs); `signingCertSha256` é informativo (o cliente fixa-se no certificado **instalado**, nunca no do manifesto); prioridade do hash: manifesto → `.sha256` → (nunca as notas, para não depender de texto editável); `minSdk` > `Build.VERSION.SDK_INT` → `IncompatibleSdk`. `minSdk` real: a decidir com o agente de build (o valor acima é ilustrativo).

### 5.5 Verificações antes de instalar (ordem)

1. Download para `cacheDir/updates/<name>.part`, SHA-256 calculado em streaming; tamanho == `apk.size`/`asset.size`; hash == esperado; renomear para `.apk`. Qualquer falha → apagar.
2. `PackageManager.getPackageArchiveInfo(path, GET_SIGNING_CERTIFICATES)` (API 28+; `GET_SIGNATURES` abaixo de 28):
   - `packageName == context.packageName`;
   - `longVersionCode == manifest.versionCode` e `> PackageInfo.longVersionCode` instalado;
   - `applicationInfo.minSdkVersion ≤ SDK_INT` (API 24+);
   - conjunto SHA-256 dos certificados do assinante atual do arquivo == conjunto do pacote instalado (`getPackageInfo(packageName, GET_SIGNING_CERTIFICATES).signingInfo`); se o arquivo tiver histórico de rotação (v3), aceitar só se o histórico contiver o assinante instalado.
   - Nota: a extração de assinaturas de arquivos não instalados varia entre versões do Android/fabricantes; validar em dispositivos-alvo e, se necessário, usar `com.android.tools.build:apksig` (decisão de dependência).
3. Na sessão do PackageInstaller, voltar a calcular o SHA-256 sobre os bytes efetivamente escritos em `session.openWrite(...)` e abortar (`session.abandon()`) se divergir — fecha o TOCTOU.

### 5.6 Permissão e fluxo "unknown sources" no Android TV

- `AndroidManifest.xml`: `INTERNET`, `REQUEST_INSTALL_PACKAGES`. Sem armazenamento externo.
- API 26+: se `packageManager.canRequestPackageInstalls() == false`, devolver `NeedsUnknownSourcesPermission` com `Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName"))`; em várias builds de Android TV esta atividade pode não existir (`ActivityNotFoundException`) → ecrã de instruções navegável por D-pad (o caminho exato nas Definições varia por fabricante; a confirmar nos dispositivos-alvo).
- API < 26: depende da definição global "Unknown sources".
- Se a app vier a ser distribuída na Play Store, `REQUEST_INSTALL_PACKAGES` está sujeita a política restrita → o updater deve existir só num flavor "github" (decisão).
- Stable e Beta **têm de ser assinados com a mesma chave de release** e o mesmo `applicationId`; caso contrário a mudança de canal falha (`INSTALL_FAILED_UPDATE_INCOMPATIBLE`). Builds debug (outra chave) devem desativar o updater ou mostrar `SignerMismatch` claro.

### 5.7 FileProvider vs PackageInstaller.Session

| | `FileProvider` + `ACTION_VIEW`/`ACTION_INSTALL_PACKAGE` | `PackageInstaller.Session` (recomendado) |
|---|---|---|
| Estado/erros | sem callback de resultado | `STATUS_PENDING_USER_ACTION`, `STATUS_SUCCESS`, `STATUS_FAILURE_*` via `IntentSender` |
| Bytes instalados | o instalador relê o ficheiro pelo URI | a app escreve os bytes que verificou (TOCTOU fechado) |
| Futuro | `ACTION_INSTALL_PACKAGE` obsoleto desde API 29 | API suportada; API 31+ `setRequireUserAction(USER_ACTION_NOT_REQUIRED)` só tem efeito quando a app é o instalador registado (em geral não é, após sideload) — contar com confirmação do utilizador |
| Requisitos | `REQUEST_INSTALL_PACKAGES` + unknown sources | idem; `PendingIntent` com `FLAG_MUTABLE` (API 31+) para o sistema preencher os extras |

Proposta: `PackageInstaller.Session` como caminho único; `FileProvider` só como fallback se a sessão falhar sistematicamente num dispositivo-alvo (decisão após testes). Após sucesso o processo é terminado pelo sistema; `ACTION_MY_PACKAGE_REPLACED` pode mostrar "atualizado para X".

### 5.8 Verificação, rede e comportamento

- Endpoint: `GET https://api.github.com/repos/{owner}/{repo}/releases?per_page=20`, cabeçalhos iguais ao desktop + `User-Agent: OrbisLinkTV/<versionName>` + `If-None-Match` (ETag guardado por canal). 304 → reutilizar a última lista em cache. Respeitar `X-RateLimit-Remaining`/`X-RateLimit-Reset`/`Retry-After` → `RateLimited(resetAt)`. Sem autenticação.
- Quando: ao arranque (após o primeiro ecrã, com o mesmo atraso de cortesia) se `autoCheck`, com intervalo mínimo entre verificações automáticas (proposta 6 h; `force=true` ignora); manual em Definições. Periódico em segundo plano: não (paridade) — a confirmar.
- Nunca mostrar o diálogo nem descarregar durante uma sessão Remote Play ativa; adiar para o fim da sessão.
- Canal Stable filtra por `prerelease == false` **e** sem pré-release semver (corrige S9).
- Download cancelável (cancelamento de coroutine), timeouts: ligação 15-20 s, leitura 60 s (paridade com `LOW_SPEED_TIME`), retoma via `Range` opcional.

### 5.9 Repositório de releases e workflow do TV

- **Recomendação (a confirmar)**: releases no repositório próprio `OrbisLinkTV` (o `origin` local de `/home/user/OrbisLinkTV` aponta para `github.com/NosferatuZodd7/OrbisLinkTV`), separado do `OrbisLink`. Razão concreta: o updater desktop considera **qualquer** release do seu repositório, mesmo sem asset da plataforma (`update_checker.cpp:78-141`; `tests/test_update.cpp:265-273`), por isso releases do TV com tags `vX.Y.Z` no repositório desktop seriam oferecidas aos utilizadores desktop; além disso as linhas de versão são independentes.
- Esboço do `release.yml` do TV (a implementar noutro sprint): `version` (decide `vX.Y.Z[-dev.N]`, valida tag ↔ `VERSION_NAME`, calcula `versionCode`) → `build` (`contents: read`; assina com keystore num environment protegido) → `publish` (`contents: write`; cria release **draft**, carrega APK + `.sha256` + manifesto, confirma com `apksigner verify --print-certs` que o certificado é o esperado (variável de repositório com o SHA-256 do certificado), depois publica) → poda dos dev (5).
- Secrets propostos (ainda não existem; só nomes): `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`. Variável (não secreta): `RELEASE_CERT_SHA256`.

---

## 6. Esboço de interfaces Kotlin (tipos e estados; sem implementação)

```kotlin
// ---- Canal e versão -------------------------------------------------------

enum class UpdateChannel(val key: String) {
    STABLE("stable"),
    BETA("beta");

    companion object {
        /** "beta"/"testing"/"testes" → BETA; "stable"/"estavel" → STABLE; resto → fallback. */
        fun fromKey(key: String?, fallback: UpdateChannel = STABLE): UpdateChannel = TODO()
    }
}

/** X.Y.Z ou X.Y.Z-dev.N; aceita "v" inicial, ignora "+meta". Ordem = semver = versionCode. */
data class AppVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val devBuild: Int?,            // null = estável
) : Comparable<AppVersion> {
    val versionName: String get() = TODO()
    /** MAJOR·10^8 + MINOR·10^6 + PATCH·10^4 + (devBuild ?: 9999) — ver §5.3. */
    val versionCode: Long get() = TODO()
    override fun compareTo(other: AppVersion): Int = TODO()

    companion object {
        fun parse(text: String): AppVersion? = TODO()
    }
}

// ---- Release e asset ------------------------------------------------------

data class ApkAsset(
    val name: String,              // OrbisLinkTV-<versionName>.apk
    val downloadUrl: String,       // browser_download_url da API
    val sizeBytes: Long,
    val sha256: String?,           // do manifesto
    val sha256Url: String?,        // "<name>.sha256"
)

data class UpdateInfo(
    val tag: String,               // "v0.2.0-dev.41"
    val version: AppVersion,
    val versionCode: Long,         // do manifesto; tem de coincidir com version.versionCode
    val channel: UpdateChannel,    // canal pelo qual foi escolhida
    val prerelease: Boolean,
    val title: String,
    val notes: String,             // markdown, mostrado como texto
    val releasePageUrl: String,
    val publishedAt: java.time.Instant?,
    val minSdk: Int?,
    val apk: ApkAsset?,            // null → não instalável (só informativo)
) {
    val installable: Boolean get() = apk != null && (apk.sha256 != null || apk.sha256Url != null)
}

// ---- Verificação ----------------------------------------------------------

enum class VerificationCheck { SIZE, SHA256, PACKAGE_NAME, SIGNING_CERT, VERSION_CODE_NEWER, MIN_SDK }

/** Resultado de downloadUpdate (SIZE+SHA256) e de verifyUpdate (restantes). */
data class VerifiedApk(
    val update: UpdateInfo,
    val file: java.io.File,        // cacheDir/updates/…  (privado)
    val sizeBytes: Long,
    val sha256: String,
    val packageName: String? = null,
    val versionCode: Long? = null,
    val signerCertSha256: Set<String> = emptySet(),
    val passed: Set<VerificationCheck>,
) {
    val readyToInstall: Boolean get() = passed.containsAll(VerificationCheck.entries)
}

// ---- Erros e estados ------------------------------------------------------

sealed interface UpdateError {
    data object NotConfigured : UpdateError                       // BuildConfig.UPDATE_REPOSITORY vazio
    data class Offline(val cause: Throwable?) : UpdateError
    data class RepositoryUnavailable(val httpStatus: Int) : UpdateError   // 404
    data class RateLimited(val resetAt: java.time.Instant?) : UpdateError // 403/429
    data class HttpError(val httpStatus: Int) : UpdateError
    data object MalformedResponse : UpdateError
    data object NoApkAsset : UpdateError
    data object ChecksumUnavailable : UpdateError                  // fail-closed
    data class ChecksumMismatch(val expected: String, val actual: String) : UpdateError
    data class SizeMismatch(val expected: Long, val actual: Long) : UpdateError
    data class PackageMismatch(val expected: String, val actual: String?) : UpdateError
    data object SignerMismatch : UpdateError
    data class NotNewer(val installedVersionCode: Long, val offeredVersionCode: Long) : UpdateError
    data class IncompatibleSdk(val required: Int, val device: Int) : UpdateError
    data class Storage(val cause: Throwable?) : UpdateError
    data object Cancelled : UpdateError
}

class UpdateException(val error: UpdateError) : Exception()       // transportado em Result.failure

/** Equivalência com o desktop: idle, checking, up-to-date, available, downloading, ready, error. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data class UpToDate(val channel: UpdateChannel, val newerOnOtherChannel: UpdateInfo?) : UpdateState
    data class Available(val update: UpdateInfo) : UpdateState
    data class Downloading(val update: UpdateInfo, val bytes: Long, val totalBytes: Long) : UpdateState
    data class Verifying(val update: UpdateInfo) : UpdateState
    data class ReadyToInstall(val apk: VerifiedApk) : UpdateState
    data class AwaitingUserAction(val apk: VerifiedApk, val reason: UserActionReason) : UpdateState
    data class Installing(val apk: VerifiedApk) : UpdateState
    data class Failed(val error: UpdateError, val update: UpdateInfo?) : UpdateState
}

enum class UserActionReason { ENABLE_UNKNOWN_SOURCES, CONFIRM_INSTALL }

// ---- Preferências ---------------------------------------------------------

data class UpdatePreferences(
    val channel: UpdateChannel = UpdateChannel.STABLE,
    val autoCheck: Boolean = true,
    val lastCheckEpochMs: Long = 0,
    val etagByChannel: Map<UpdateChannel, String> = emptyMap(),
    val skippedVersionCode: Long? = null,   // só se o utilizador aprovar "ignorar esta versão"
)

// ---- Contratos pedidos ----------------------------------------------------

interface UpdateRepository {
    fun observeUpdateState(): kotlinx.coroutines.flow.Flow<UpdateState>
    /** success(null) = sem novidades; failure(UpdateException). force ignora intervalo mínimo e ETag. */
    suspend fun checkForUpdates(channel: UpdateChannel, force: Boolean = false): Result<UpdateInfo?>
    /** Descarrega, valida SIZE e SHA256; fail-closed sem hash. */
    suspend fun downloadUpdate(update: UpdateInfo): Result<VerifiedApk>
    /** PACKAGE_NAME, SIGNING_CERT, VERSION_CODE_NEWER, MIN_SDK contra a app instalada. */
    suspend fun verifyUpdate(file: VerifiedApk): Result<VerifiedApk>
}

sealed interface InstallRequestResult {
    data class Committed(val sessionId: Int) : InstallRequestResult
    data class PendingUserAction(val confirmIntent: android.content.Intent) : InstallRequestResult
    data class NeedsUnknownSourcesPermission(val settingsIntent: android.content.Intent?) : InstallRequestResult
    data class Rejected(val error: UpdateError) : InstallRequestResult   // ex.: !apk.readyToInstall
    data class Failed(val status: Int, val message: String?) : InstallRequestResult // STATUS_FAILURE_*
}

interface ApkInstaller {
    /** Recusa (Rejected) se !apk.readyToInstall; volta a calcular o SHA-256 ao escrever na sessão. */
    suspend fun requestInstall(apk: VerifiedApk): InstallRequestResult
}
```

---

Estado: concluído

## Decisões para o utilizador

1. **Repositório de releases do TV**: confirmar releases no repositório próprio `OrbisLinkTV` (recomendado; evita que o updater desktop ofereça releases do TV).
2. **Fórmula do `versionCode`** (§5.3) e limites (MAJOR ≤ 20, PATCH/MINOR ≤ 99, N ≤ 9998): aprovar ou ajustar. Versão inicial do TV (ex. `0.1.0`) independente do desktop?
3. **Nome do canal beta**: chave `beta` com rótulo "Beta", e manter o sufixo `-dev.N` (paridade) ou mudar para `-beta.N`?
4. **APK universal vs split por ABI** (armeabi-v7a/arm64-v8a, por causa das libs nativas do chiaki): começar com universal?
5. **Repositório editável na UI do TV**: proposta é não (fixo no `BuildConfig`).
6. **Fail-closed sem hash** no TV (proposto) — divergência deliberada do desktop.
7. **Manifesto `update-manifest.json`**: adotar já (recomendado) ou ficar só com `.sha256`? Assinar o manifesto (ex. Ed25519, como o catálogo homebrew.page em `store_catalog.h:75`) fica como defesa extra opcional.
8. **Distribuição na Play Store** no futuro? Se sim, o updater fica num flavor separado.
9. **Verificação periódica** em segundo plano (WorkManager) ou só ao arranque + manual (paridade)? Intervalo mínimo proposto: 6 h.
10. **"Ignorar esta versão"**: não existe no desktop; adicionar no TV?
11. **Dependência `apksig`** se `getPackageArchiveInfo` não devolver assinaturas fiáveis nos dispositivos-alvo.
12. **Endurecer o desktop** (S1-S6) é fora do âmbito deste sprint; abrir tarefa no repositório OrbisLink?
