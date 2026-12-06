# ADR-0004 — Base da plataforma: package, SDKs, ABIs, toolchain, deps nativas

- Estado: **Proposto** (precisa de dados da box Xiaomi e de aprovação)
- Data: 2026-12-06
- Evidência: `docs/audit/chiaki-ng.md` §1.3, §5; `docs/baseline.md`

## Decisões propostas

| Tema | Proposta | Porquê | Irreversível? |
|---|---|---|---|
| `applicationId` | **[DECISÃO do utilizador]** p. ex. `io.github.nosferatuzodd7.orbislinktv` | Não pode ser `com.metallic.chiaki`. Depois da primeira build distribuída já não muda: os utilizadores teriam de reinstalar | **Sim** |
| minSdk | 28 (Android 9) | MediaCodec assíncrono no NDK (API 28). Android 9 é a versão mais antiga comum em boxes Xiaomi (inferência, a confirmar por ADB) | Subir é fácil, descer não |
| targetSdk / compileSdk | o mais recente suportado pelo AGP estável no Sprint 1 | Requisito do Android, sem impacto na box | Não |
| ABIs | `armeabi-v7a` + `arm64-v8a` (APK universal) | Muitas boxes Amlogic têm userspace só de 32 bits (inferência, a confirmar por `ro.product.cpu.abilist`). `x86_64` só para o emulador de CI | Não |
| Toolchain (Sprint 1) | Gradle 9.x, AGP 9.5.x estável, Kotlin 2.5.x, Compose BOM 2026.12.00, `androidx.tv:tv-material` 1.1.0, NDK 28.2.13676358, CMake 3.22.1+, JDK 21 | Versões estáveis atuais (consultadas no Maven do Google e no portal do Gradle em 2026-12-06) | Não |
| Deps nativas | Fontes **fixadas e verificadas**: submódulos git para json-c e miniupnpc, OpenSSL por tarball com `URL_HASH` (o que já existe) | Hoje json-c e miniupnpc são descarregados sem hash (supply chain). O proxy desta sessão bloqueia `codeload.github.com` | Não |
| TLS/cripto do chiaki-lib | **[DECISÃO]** manter OpenSSL 1.1.1w (EOL) no MVP ou passar a OpenSSL 3.x/mbedTLS (`CHIAKI_LIB_ENABLE_MBEDTLS`) | O 1.1.1w já não recebe correções de segurança. A migração tem de ser testada contra uma PS5 real | Não |
| Codec por omissão | H.264 até haver medições na box; HEVC como opção | O desktop OrbisLink usa H.264 e está validado em consola real; a latência do HEVC em Amlogic está por medir | Não |
| DualSense (MVP) | Apresentar como DS4 (`enable_dualsense=false`) + rumble via `InputDevice.getVibratorManager()` (API 31+) quando existir | Sem API pública para haptics e gatilhos adaptativos por Bluetooth (inferência) | Não |
