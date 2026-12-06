# ADR-0004 — Base da plataforma: package, SDKs, ABIs, toolchain, deps nativas

- Estado: **Parcialmente aceite** (2026-12-06): o utilizador decidiu o requisito de compatibilidade e o `applicationId` = `io.github.nosferatuzodd7.orbislinktv`. As restantes linhas continuam propostas
- Data: 2026-12-06
- Evidência: `docs/audit/chiaki-ng.md` §1.3, §5; `docs/baseline.md`; manifests das AARs no Maven do Google (lidos pelo lead)

## Requisito (utilizador, 2026-12-06)

> A app deve funcionar em **qualquer Android TV minimamente recente**, independentemente do modelo e da marca.

Consequências de engenharia:

- Nada de lógica específica de fabricante como caminho principal. Os codecs, o áudio e o input são detetados em runtime (`MediaCodecList`, `InputDevice`, `AudioManager`). As heurísticas por SoC só entram como fallback documentado.
- H.264 por omissão, porque todos os decoders Android TV o suportam. O HEVC só é usado se existir um decoder.
- O manifest tem de servir qualquer launcher de TV:
  - `LEANBACK_LAUNCHER` + `android:banner`;
  - `uses-feature android.hardware.touchscreen required=false`;
  - `android.software.leanback required=false`.
- O input aceita qualquer gamepad HID (o DualSense é um caso, não o único). A UI é sempre navegável só com o comando da TV (D-pad).

### Dispositivo de referência (o do utilizador, screenshot "Acerca de")

| Campo | Valor |
|---|---|
| Modelo | `MITV-AFKR0` (Xiaomi) |
| Android TV OS | 11 (API 30) |
| Patch de segurança | 2023-09-05 |
| Kernel | `5.4.210-android12-9-gf43fb24e1fd8-ab737` (GKI 5.4 → kernel 64 bits; ABI do userspace por confirmar) |
| Build | `RTT0.211222.001.737 release-keys` |

É o dispositivo de validação física (`Device verified`), mas não define o alvo: o alvo é qualquer Android TV ≥ minSdk.

## Decisões propostas

| Tema | Proposta | Porquê | Irreversível? |
|---|---|---|---|
| `applicationId` | **[DECISÃO do utilizador]** p. ex. `io.github.nosferatuzodd7.orbislinktv` | Não pode ser `com.metallic.chiaki`. Depois da primeira build distribuída já não muda: os utilizadores teriam de reinstalar | **Sim** |
| minSdk | **28 (Android TV 9, 2018+)** | "Minimamente recente". O piso técnico seria 24, porque o Compose 1.13.1 (BOM 2026.12.00) declara `minSdkVersion=24` e o `tv-material` 1.1.0 declara 23. O 28 traz `GET_SIGNING_CERTIFICATES` para o updater e `AMediaCodec_setAsyncNotifyCallback` no NDK. O dispositivo de referência é API 30 | Não: pode baixar-se até 24, com fallbacks no updater e no decoder |
| targetSdk / compileSdk | o mais recente suportado pelo AGP estável no Sprint 1 | Requisito do Android, sem impacto no dispositivo | Não |
| ABIs | `armeabi-v7a` + `arm64-v8a` + `x86_64` (APK universal) | Qualquer marca: há TVs e boxes com userspace só de 32 bits, por isso o `armeabi-v7a` é obrigatório. O `x86_64` cobre emuladores e as raras TVs Intel. O `x86` fica de fora (sem dispositivos TV relevantes; reavaliar se alguém o pedir) | Não |
| Rumble do comando | `InputDevice.getVibratorManager()` (API 31+) com fallback para `InputDevice.getVibrator()` (API 16+) | O dispositivo de referência é API 30, abaixo de 31 | Não |
| Toolchain (Sprint 1) | Gradle 9.x, AGP 9.5.x estável, Kotlin 2.5.x, Compose BOM 2026.12.00, `androidx.tv:tv-material` 1.1.0, NDK 28.2.13676358, CMake 3.22.1+, JDK 21 | Versões estáveis atuais (consultadas no Maven do Google e no portal do Gradle em 2026-12-06) | Não |
| Deps nativas | Fontes **fixadas e verificadas**: submódulos git para json-c e miniupnpc, OpenSSL por tarball com `URL_HASH` (o que já existe) | Hoje json-c e miniupnpc são descarregados sem hash (supply chain). O proxy desta sessão bloqueia `codeload.github.com` | Não |
| TLS/cripto do chiaki-lib | **[DECISÃO]** manter OpenSSL 1.1.1w (EOL) no MVP ou passar a OpenSSL 3.x/mbedTLS (`CHIAKI_LIB_ENABLE_MBEDTLS`) | O 1.1.1w já não recebe correções de segurança. A migração tem de ser testada contra uma PS5 real | Não |
| Codec por omissão | H.264 até haver medições na box; HEVC como opção | O desktop OrbisLink usa H.264 e está validado em consola real; a latência do HEVC em Amlogic está por medir | Não |
| DualSense (MVP) | Apresentar como DS4 (`enable_dualsense=false`) + rumble (ver linha "Rumble do comando") | Sem API pública para haptics e gatilhos adaptativos por Bluetooth (inferência) | Não |
