# Agent Progress

## Current phase
Sprint 1 — Fundação e build

## Status
Em curso. Gate 0 aprovado pelo utilizador em 2026-12-06:
- D3: opção B, ADR-0001 aceite;
- D4: AGPL-3.0-or-later, ADR-0002 aceite;
- D5: `io.github.nosferatuzodd7.orbislinktv`;
- D2: repo público;
- requisito "qualquer Android TV minimamente recente".

## Completed
### Sprint 0
- [x] Auditoria (B, C, D, E), baseline, `docs/audit.md`, arquitetura e ADRs. Detalhe no histórico git (`49ec1c7`)
- [x] Baseline OrbisLink 27/27; chiaki-ng Android build OK, 16/16 JUnit, lint 0 erros

### Sprint 1
- [x] `LICENSE` (AGPL-3.0 + permissão OpenSSL), README com licença e nota de marcas (`9cd7933`)
- [x] Esqueleto Gradle (`9cd7933`, `fd7dff2`):
  - wrapper 9.9.3 com SHA-256 oficial, AGP 9.5.3, Kotlin Compose 2.5.0, Compose BOM 2026.12.00, tv-material 1.1.0;
  - módulos `:app` e `:remoteplay`;
  - minSdk 28, compileSdk 37.1 (exigido pelo Compose 1.13), targetSdk 37;
  - backups desligados;
  - **Build verified**: `assembleDebug` OK; lint 2 avisos (ícone, banner vetorial: à espera de design).
- [x] Submódulo `third-party/chiaki-ng` @ `a9a2805`
- [x] CI `.github/workflows/ci.yml` (`15c6930`):
  - job Android (build, testes, lint, artefactos);
  - job `chiaki-unit` no host;
  - token só de leitura e Actions fixadas por SHA.
  - Localmente, `chiaki-unit` passa **110/110** no host.

## In progress
- [ ] Agente B: build nativa do chiaki-lib + JNI mínimo no `:remoteplay`
- [ ] Agente A: shell Compose for TV (navegação D-pad, tema/tokens, ecrã Acerca/Licenças, testes Robolectric)
- [ ] Primeira execução do CI no GitHub

## Blocked
- [ ] Dados por ADB do dispositivo de referência `MITV-AFKR0` (Android TV 11): ABI, codecs, DualSense (D11)
- [ ] `PLAN_OrbisLink_TV.md` não existe (D1). Até ser fornecido, o `CLAUDE.md` serve de plano.

## Decisions required
Ver `docs/audit.md` §10. Abertas e sem bloquear o Sprint 1:
- D1;
- D6 (OpenSSL);
- D8 (contrato do updater, ADR-0003: aprovar antes do Sprint 4);
- D9/D9b/D9c;
- D10;
- D11;
- D12.

minSdk 28 e as ABIs do ADR-0004 seguem como proposta conservadora (reversível).

## Latest builds/tests
| Comando | Resultado | Ambiente |
|---|---|---|
| OrbisLinkTV: `./gradlew assembleDebug lintDebug` (esqueleto) | ✅ build; lint 0 erros, 2 avisos | contentor Linux, JDK 21, SDK 37.1 |
| chiaki-ng: `cmake -DCHIAKI_ENABLE_TESTS=ON … && ctest` (host) | ✅ 110/110 testes munit | GCC 13.3, OpenSSL 3.0.13 do sistema |
| Dispositivo / PS5 | ❌ não testado (sem hardware ligado) | — |

## Active agent tasks
| Agent | Task | Branch/worktree | Status | Deliverable |
|---|---|---|---|---|
| B — Chiaki-ng/Native | Build nativa do `:remoteplay` | `feature/chiaki-remote-play` @ `/home/user/wt/chiaki-remote-play` | em curso (retomado depois do limite de API) | `.so` em 3 ABIs, JNI mínimo |
| A — Android TV/Compose | Shell UI | `feature/android-tv-shell` @ `/home/user/wt/android-tv-shell` | em curso (retomado depois do limite de API) | ecrãs, tema, testes |

## Risks
Ver `docs/audit.md` §9. Os principais:
- crash do display sink (Sprint 2);
- chaves de registo em logs (Sprint 2);
- latência dos decoders e variedade de hardware;
- OpenSSL em EOL.

## Next actions
1. Rever e integrar as branches dos Agentes A e B. Correr build, testes e lint integrados.
2. Agente D: alargar os testes de foco D-pad sobre a shell integrada.
3. Emulador Android TV no CI (decidir se se justifica já).
4. Instalar no dispositivo de referência quando houver ADB.
