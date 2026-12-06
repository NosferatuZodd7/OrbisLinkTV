# Arquitetura — OrbisLink TV (proposta, Sprint 0)

> Estado: **proposta para aprovação (Gate 0)**. Nada disto está implementado.
> Base factual: `docs/audit.md` e os relatórios em `docs/audit/`.
> Decisões que exigem aprovação estão marcadas com **[DECISÃO]** e resumidas em `docs/audit.md` §8.

## 1. Objetivo

App Android TV (Kotlin + Jetpack Compose for TV) que faz PS5 Remote Play na rede local usando o
core C do chiaki-ng (`chiaki-lib`) via JNI, com comando DualSense, e um updater próprio
(GitHub Releases, canais Stable/Beta) que reproduz o comportamento do updater do OrbisLink desktop.

## 2. Módulos (mínimo necessário)

```text
OrbisLinkTV/
  third-party/chiaki-ng/        submódulo git, pinado no mesmo commit que o OrbisLink (a9a2805)  [DECISÃO D3]
  app/                          :app — Activity única, Compose for TV, navegação, ViewModels, wiring
  remoteplay/                   :remoteplay — Android library: CMake → chiaki-lib + JNI próprio,
                                  RemotePlayRepository (Kotlin), decoder MediaCodec, áudio, input
  updater/                      :updater — Android library: UpdateRepository, ApkInstaller
```

Porquê só três módulos: são as três fronteiras que o `CLAUDE.md` §6.1 exige isolar (UI, Remote Play/JNI,
updater). Mais módulos (`:domain`, `:designsystem`, `:data`…) só quando houver código que os justifique;
dentro de cada módulo, os pacotes `ui/`, `domain/`, `data/` mantêm as camadas.

Dependências permitidas:

```text
:app ──► :remoteplay   (só interfaces/estados públicos)
:app ──► :updater      (só interfaces/estados públicos)
:remoteplay ✕ :updater (sem dependência entre eles)
```

## 3. Camadas e fronteiras

| Camada | Onde | Regra |
|---|---|---|
| UI (Composables) | `:app` `ui/` | recebe estado imutável, emite intenções; sem rede, JNI ou I/O |
| ViewModel | `:app` | coordena casos de uso; expõe `StateFlow<UiState>`; `viewModelScope` |
| Domain | interfaces + tipos em `:remoteplay` / `:updater` | `RemotePlayRepository`, `UpdateRepository`, `ApkInstaller`, estados selados |
| Data/platform | implementações em `:remoteplay` / `:updater` | JNI, MediaCodec, AudioTrack/Oboe, HTTP, PackageInstaller |
| Native | `:remoteplay/src/main/cpp` + `third-party/chiaki-ng/lib` | callbacks chiaki → JNI → `Flow`; nunca tocam em UI |

## 4. Contratos iniciais

Os contratos do `CLAUDE.md` §6.2 são o ponto de partida. Ajustes concretos ficam para o Sprint 1/2,
depois de confirmados contra a API real do chiaki-lib (ver `docs/audit/chiaki-ng.md`) e do updater
(ver `docs/audit/updater.md`).

```kotlin
interface RemotePlayRepository {
    fun observeSessionState(): Flow<SessionState>
    suspend fun discoverConsoles(): Result<List<Console>>
    suspend fun addConsole(address: String): Result<Console>
    suspend fun registerConsole(consoleId: String, pin: String): Result<Unit>
    suspend fun connect(consoleId: String, options: StreamOptions): Result<Unit>
    suspend fun disconnect(): Result<Unit>
    suspend fun sendControllerInput(input: ControllerInput)
}

interface UpdateRepository {
    fun observeUpdateState(): Flow<UpdateState>
    suspend fun checkForUpdates(channel: UpdateChannel, force: Boolean = false): Result<UpdateInfo?>
    suspend fun downloadUpdate(update: UpdateInfo): Result<VerifiedApk>
    suspend fun verifyUpdate(file: VerifiedApk): Result<VerifiedApk>
}

interface ApkInstaller {
    suspend fun requestInstall(apk: VerifiedApk): InstallRequestResult
}
```

## 5. Estado, threads e ciclo de vida

- Sessão Remote Play e update modelados como `sealed interface` de estados explícitos; erros como tipos, não strings.
- Threads do chiaki (sessão, takion, áudio, vídeo) chamam o JNI; o JNI só converte e publica para um
  `Channel`/`MutableStateFlow` — nenhum trabalho pesado nem chamadas à UI dentro do callback.
- O `Surface` do vídeo pertence à Activity: é entregue ao decoder quando criado e retirado em `surfaceDestroyed`
  antes de a Activity morrer; a sessão é parada no `onStop` (TV: sair para o launcher termina a sessão).
- Singletons (repositórios) só guardam `applicationContext`.
- Nada de I/O na main thread; `Dispatchers.IO` para rede/disco; o decoder tem a sua própria thread.

## 6. Dados sensíveis

Credenciais de registo (chaves de registo, account ID PSN) são segredos: armazenamento cifrado com chave
no Android Keystore, `allowBackup=false`, nunca em logs. Detalhe e alternativas em `docs/security-review.md`.

## 7. Decisões de arquitetura (todas **propostas**, ver `docs/decisions/`)

| ADR | Tema | Proposta |
|---|---|---|
| ADR-0001 | Integração Remote Play | Opção B: chiaki-lib intocado + CMake próprio + JNI novo; port dos módulos STL do OrbisLink |
| ADR-0002 | Licença | AGPL-3.0-or-later; código-fonte público antes do primeiro APK |
| ADR-0003 | Updater e releases | canais `stable`/`beta` (`-dev.N`), repo público próprio, fail-closed, verificação de package, certificado e `versionCode`, `PackageInstaller.Session` |
| ADR-0004 | Plataforma | `applicationId` a decidir, minSdk 28, `armeabi-v7a`+`arm64-v8a`, deps nativas fixadas com hash, H.264 por omissão, DualSense como DS4 no MVP |

## 8. Regras obrigatórias vindas da auditoria

- **Display sink sempre definido** antes de `chiaki_session_start`. Sem isto há crash quando a PS5 mostra conteúdo protegido (`ctrl.c:995/1005/1467`).
- **Nunca registar chaves:**
  - o log nativo passa por um filtro que descarta hexdumps de registo e sessão (port de `OrbisLink/src/orbislink/stream/chiaki_log_bridge.cpp:81-112`);
  - em release não há nível VERBOSE.
- **Credenciais** cifradas com uma chave do Keystore, `allowBackup=false`, sem exportação.
- **Updater fail-closed** e nunca ativo durante uma sessão Remote Play.
