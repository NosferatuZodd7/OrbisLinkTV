# ADR-0001 — Integração do Remote Play: app Compose nova + chiaki-lib intocado + JNI próprio

- Estado: **Aceite** pelo utilizador em 2026-12-06 (opção "App nova + core intocado")
- Data: 2026-12-06
- Evidência: `docs/audit/chiaki-ng.md` §2–§4

## Contexto

Há três caminhos para pôr o Remote Play numa app Android TV:

- **A.** Adaptar a app Android que vem no chiaki-ng (`third-party/chiaki-ng/android`).
- **B.** App Compose for TV nova; reutilizar só o `chiaki-lib` (C) com um JNI novo, escrito a partir dos padrões do `chiaki-jni.c`.
- **C.** Reutilizar o wrapper C++ do OrbisLink desktop (`src/orbislink/stream/`) através de JNI.

Factos confirmados no código:

- A app Android do chiaki-ng usa UI em View/XML. Não tem CI, e o upstream ainda a lista como port planeado (`docs/updates/planned.md:3`).
- O package `com.metallic.chiaki` está fixo nos nomes JNI (`chiaki-jni.h:8-9`).
- A app tem defeitos graves:
  - Nunca define o display sink. Isso dá crash quando a PS5 mostra conteúdo protegido (`ctrl.c:995/1005/1467`; confirmado pelo lead).
  - Há um deadlock em `set_surface(NULL)`.
  - Há um `return` com o mutex ainda bloqueado no decoder de áudio.
- O `session.cpp` do OrbisLink depende do FFmpeg e expõe `AVFrame` na API pública.
- O OrbisLink já compila o `chiaki-lib` sem alterar uma linha do submódulo. Usa um CMake próprio (`cmake/ChiakiLib.cmake:144-145`).

## Decisão (proposta)

**Opção B, reutilizando peças de C escolhidas uma a uma:**

1. O submódulo `third-party/chiaki-ng` fica no mesmo commit que o OrbisLink (`a9a2805`) e **sem alterações**.
2. Um CMake nosso no módulo `:remoteplay` compila `lib/` e `third-party/` do chiaki-ng, como faz o `ChiakiLib.cmake` do OrbisLink. Não usa o CMake raiz do chiaki-ng, que faria `add_subdirectory(android/app)`.
3. JNI novo em C/C++. Corrige à partida o display sink, o attach persistente por thread, os mutexes e usa MediaCodec assíncrono com chaves de baixa latência. A sessão fica independente do `onPause`.
4. Os módulos do OrbisLink que só usam STL (discovery, registration, account_id, log bridge) são portados ou copiados. Partilhar o `session.cpp` com o desktop fica como decisão separada, porque mexe no desktop.

## Consequências

- (+) Arquitetura e UI próprias desde o início. Os bugs conhecidos não são herdados. Atualizar o chiaki-ng é só mudar o commit do submódulo.
- (−) Há mais trabalho inicial no JNI e no media. Estimativa grosseira do Agente B: 4 a 7 semanas por dev até haver paridade LAN.
- (−) As dependências nativas (OpenSSL 1.1.1w, que está em EOL, json-c e miniupnpc) são descarregadas na fase de configure. Isto exige rede no CI, ou fontes guardadas no repo. Ver ADR-0004.
