# Baseline — Sprint 0

Registo do estado de build/testes **antes** de qualquer alteração. Data: 2026-12-06.

## Ambiente

| Item | Valor |
|---|---|
| Máquina | contentor cloud Linux x86_64, 4 vCPU, 15 GB RAM (Ubuntu 24.04) |
| JDK | OpenJDK 21.0.13 |
| GCC / CMake / Ninja (host) | 13.3.0 / 3.28.3 / sistema |
| Android SDK | `/opt/android-sdk`: cmdline-tools 17093898, platform-tools, `platforms;android-35`, `build-tools;35.0.0` |
| Android NDK | 28.2.13676358 (a versão que o chiaki-ng Android pede) |
| CMake (SDK) | 3.22.1 (a versão que o chiaki-ng Android pede) |
| Rede | proxy com allowlist; `dl.google.com` adicionado nesta sessão (aprovado pelo utilizador). Maven Central responde 429 a muitas ligações paralelas → Gradle com `--max-workers=1` e retries. |
| Hardware alvo | **não disponível**: sem computador/ADB ligado à sessão; box Xiaomi e PS5 não acessíveis |

## Repositórios

| Repo | Branch | Commit | Notas |
|---|---|---|---|
| `NosferatuZodd7/OrbisLinkTV` | `claude/serene-lamport-2cajw9` (= `main`) | `a41ea36` "Initial commit" | só `README.md`; **repositório privado**, sem licença declarada |
| `NosferatuZodd7/OrbisLink` | `claude/serene-lamport-2cajw9` (= `main` local) | `919685e` | público, AGPL-3.0; última stable `v1.4.3`, última dev `v1.4.4-dev.148` |
| `streetpea/chiaki-ng` (submódulo do OrbisLink) | detached | `a9a2805` (`v1.10.0-85-ga9a2805`) | submódulos aninhados: oboe, nanopb, jerasure, gf-complete, curl, munit, borealis, cpp-steam-tools |

Sem alterações locais por commitar em nenhum dos repos no início. Sem LFS. Tags no clone local: nenhuma (clone raso).

## 1. OrbisLink — job `linux` do CI (`.github/workflows/ci.yml`)

Reproduz o job "Linux (GCC)" (sem GUI Qt — o CI também tem um job GUI separado, não reproduzido).

```sh
git submodule update --init --recursive --depth 1     # o CI usa submodules: recursive
apt-get install -y cmake ninja-build libcurl4-openssl-dev libopus-dev libjson-c-dev \
  libminiupnpc-dev libevent-dev libssl-dev libavcodec-dev libavutil-dev libavformat-dev \
  protobuf-compiler python3-protobuf
cmake -S . -B build -G Ninja -DCMAKE_BUILD_TYPE=RelWithDebInfo \
  -DORBISLINK_WARNINGS_AS_ERRORS=ON -DORBISLINK_ENABLE_STREAM=ON
cmake --build build -j3
ctest --test-dir build --output-on-failure
```

| Passo | Resultado |
|---|---|
| Configure (sem submódulos aninhados) | ❌ `third-party/chiaki-ng/third-party/nanopb does not contain a CMakeLists.txt` — falha do ambiente (faltava `--recursive`), não do código |
| Configure (com submódulos) | ✅ — Qt 6 ausente → só core + CLI (comportamento previsto pelo CMake) |
| Build | ✅ 186 alvos, 1m05s; `liborbislink_stream.a` gerada (Remote Play compilado) |
| Testes | ✅ **27/27** (inclui `integration_mock_console`, 10.5 s) |

Não reproduzido: job `linux-gui` (Qt 6 + screenshots), jobs Windows, `scripts/check-*.py`.

## 2. chiaki-ng — app Android (`third-party/chiaki-ng/android`)

Construída numa cópia em scratch (para não sujar o submódulo do OrbisLink).

```sh
echo "sdk.dir=/opt/android-sdk" > local.properties
./gradlew --no-daemon --max-workers=1 assembleDebug
```

| Passo | Resultado |
|---|---|
| Tentativa 1 (`--max-workers=2`) | ❌ `429 Too Many Requests` do Maven Central através do proxy (rede, não código) |
| Tentativa 2 (`--max-workers=1`, retries) | ❌ dependências Gradle resolvidas; o configure nativo falha: `downloading 'https://github.com/json-c/json-c/archive/…' failed … 403` — o proxy bloqueia `codeload.github.com`, e `www.openssl.org` não responde |
| Tentativa 3 (fontes nativas locais, ver abaixo) | ✅ **BUILD SUCCESSFUL**. `app-debug.apk` de 31,6 MB com `libchiaki-jni.so`, `liboboe.so` e `libc++_shared.so` para `arm64-v8a`, `armeabi-v7a`, `x86` e `x86_64`. 2824 avisos do compilador, quase todos de dependências de terceiros |
| Alinhamento ELF (arm64) | ✅ todos os segmentos `LOAD` a `0x4000` (16 KB) — `llvm-readelf -lW` |
| `./gradlew testDebugUnitTest` | ✅ **16/16** (MacAddressJsonTest 3, MacAddressTest 9, ControllerStateTest 4) |
| `./gradlew lintDebug` | ✅ 0 erros, 152 avisos. Os mais frequentes: VectorRaster 42, GradleDependency 36, VectorPath 18, ContentDescription 15 |
| Testes nativos (`chiaki-unit`, munit) | não corridos. Estão desligados na build Android (`-DCHIAKI_ENABLE_TESTS=OFF`) e não há CI upstream que os corra (`docs/testing.md` §1) |
| Testes instrumentados / dispositivo | não existem (`androidTest` vazio) e não há dispositivo |

**Desvio de ambiente (só na cópia scratch, nunca no submódulo):**

- Os URLs dos 3 ExternalProjects foram apontados para ficheiros locais:
  - OpenSSL 1.1.1w: tarball oficial descarregado do asset de release no GitHub. O `sha256` (`cf309895…76ac8`) é **igual** ao `URL_HASH` do chiaki-ng, que se manteve ativo.
  - json-c `json-c-0.17-20230812` e miniupnp `miniupnpc_2_2_8`: obtidos por `git clone --branch <tag>` + `git archive`. Os originais não têm hash para comparar.
- Conclusão: a build Android do chiaki-ng **funciona** com NDK 28.2. Para builds reprodutíveis, o OrbisLinkTV não deve depender de downloads sem hash no configure (ADR-0004).

## 3. OrbisLinkTV

Nada para construir (repo vazio). Sem testes, lint ou CI.
