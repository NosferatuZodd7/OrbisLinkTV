# Agent Progress

## Current phase
Sprint 0 — Auditoria → **Gate 0 (a aguardar aprovação do utilizador)**

## Status
Sprint 0 concluído. Implementação bloqueada até haver decisões D2, D3 e D5 (ver `docs/audit.md` §10).

## Completed
- [x] Inspeção do ambiente: repos, branches, submódulos, workflows, toolchain (`docs/baseline.md`)
- [x] Android SDK/NDK instalados (host `dl.google.com` autorizado pelo utilizador)
- [x] Auditoria chiaki-ng: Agente B, `docs/audit/chiaki-ng.md`. Afirmações críticas verificadas pelo lead
- [x] Auditoria do updater OrbisLink: Agente C, `docs/audit/updater.md`. Fail-open verificado pelo lead
- [x] Licenças e segurança: Agente E, `docs/licenses.md` e `docs/security-review.md`. SEC-01 e COPYING verificados pelo lead
- [x] Estratégia de testes: Agente D, `docs/testing.md`. Afirmação do D-pad verificada pelo lead
- [x] Baseline OrbisLink: build OK, 27/27 testes
- [x] Baseline chiaki-ng Android: build debug OK (4 ABIs, 16 KB), 16/16 JUnit, lint 0 erros / 152 avisos
- [x] Relatório integrado `docs/audit.md`, `docs/architecture.md` (proposta), ADR-0001…0004 (propostos)

## In progress
- (nada — à espera do Gate 0)

## Blocked
- [ ] Dados por ADB do dispositivo de referência `MITV-AFKR0` (Android TV 11): ABI, codecs, DualSense. Modelo e versão já conhecidos (D11)
- [ ] `PLAN_OrbisLink_TV.md` não existe (D1)
- [ ] Distribuição de qualquer APK: falta o ficheiro `LICENSE` (D4). O repo já é público (D2 resolvida)

## Decisions required
Ver `docs/audit.md` §10 (D1–D12). As que bloqueiam o Sprint 1 são **D3** (abordagem Remote Play) e **D5** (`applicationId`). D2 bloqueia a primeira distribuição.

## Latest builds/tests
| Comando | Resultado | Ambiente |
|---|---|---|
| OrbisLink: `cmake … -DORBISLINK_ENABLE_STREAM=ON && cmake --build && ctest` | ✅ 27/27 | contentor Linux x86_64, GCC 13.3 |
| chiaki-ng Android: `./gradlew assembleDebug` | ✅ (fontes nativas locais, hash da OpenSSL verificado) | NDK 28.2, CMake 3.22.1, JDK 21 |
| chiaki-ng Android: `./gradlew testDebugUnitTest lintDebug` | ✅ 16/16; lint 0 erros | idem |
| Dispositivo / PS5 | ❌ não testado (sem hardware) | — |

## Active agent tasks
| Agent | Task | Branch/worktree | Status | Deliverable |
|---|---|---|---|---|
| B — Chiaki-ng/Native | Auditoria | só leitura | ✅ concluído, revisto | `docs/audit/chiaki-ng.md` |
| C — Updater/CI | Auditoria + contrato Android | só leitura | ✅ concluído, revisto. Faltava o facto "repo privado", acrescentado pelo lead no ADR-0003 | `docs/audit/updater.md` |
| E — Security/Licensing | Licenças + segurança | só leitura | ✅ concluído, revisto | `docs/licenses.md`, `docs/security-review.md` |
| D — QA | Inventário e estratégia | só leitura | ✅ concluído, revisto | `docs/testing.md` |

## Risks
Ver `docs/audit.md` §9. Os principais:
- Repo privado vs AGPL e updater anónimo.
- Crash do display sink.
- Chaves de registo em logs.
- Latência do decoder Amlogic.
- Userspace de 32 bits.
- OpenSSL em EOL.

## Next actions — plano do Sprint 1 (depois do Gate 0)
1. **Lead:** esqueleto Gradle partilhado (`settings.gradle.kts`, version catalog, módulos `:app`, `:remoteplay`, `:updater`, `applicationId` de D5, minSdk 28, JDK 21) e submódulo `third-party/chiaki-ng` @ `a9a2805`. É feito primeiro e em série, porque todos os agentes dependem destes ficheiros.
2. Em paralelo, em worktrees separados:
   - **Agente B** (`feature/chiaki-remote-play`): CMake próprio do `:remoteplay` que compila o chiaki-lib com deps fixadas (json-c e miniupnpc como submódulos, OpenSSL com `URL_HASH`), ABIs `armeabi-v7a`/`arm64-v8a`/`x86_64`. Inclui um JNI mínimo (`nativeVersion()`) e um teste que carrega a `.so`.
   - **Agente A** (`feature/android-tv-shell`): Activity única + Compose for TV, NavHost com 3 ecrãs placeholder (Consolas, Definições, Acerca/Licenças), foco D-pad, tema base, previews.
3. **Agente D:** testes Compose de foco D-pad sobre o shell; job `chiaki-unit` no host.
4. **Lead:** CI GitHub Actions (build, testes unitários, lint, ctest do chiaki-unit), com ações fixadas por SHA e `contents: read`.
5. Instalar e arrancar na box Xiaomi quando houver ADB (D11). Até lá, só emulador Android TV.
