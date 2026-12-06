# Licenças e obrigações — OrbisLink TV (Sprint 0, auditoria)

> Estado: **auditoria concluída com pontos por verificar** (secção 7). Só leitura de código; sem rede, sem builds.
> Agente E (Security / Licensing). Data: 2026-12-06.
> Isto é uma análise técnica de licenças, **não é parecer jurídico**. As decisões finais de licença e marca são do titular do projeto.

Base factual (commits lidos):

| Repositório | Commit | Como confirmei |
|---|---|---|
| OrbisLink (referência) | `919685e413030dc9702157d2c7cc56b900807d2a` | `git log -1` em `/home/user/OrbisLink` |
| chiaki-ng (submódulo do OrbisLink) | `a9a2805884cfa83865fdfcc09ca3ddfcd628aa42` (`v1.10.0-85-ga9a2805`) | `git ls-tree HEAD third-party/` e `git submodule status` no OrbisLink; versão 1.10.0 em `third-party/chiaki-ng/CMakeLists.txt:41-43` |
| OrbisLink TV | só `README.md`; repositório **privado** e sem licença declarada | `docs/baseline.md:22` |

Caminhos abaixo são relativos a `/home/user/OrbisLink/` salvo indicação. `chiaki-ng/` = `third-party/chiaki-ng/`.

---

## 1. Conclusão (resumo)

1. **O chiaki-ng é AGPL-3.0-only com exceção de ligação ao OpenSSL** (SPDX usado no código: `LicenseRef-AGPL-3.0-only-OpenSSL`).
   - Texto AGPL v3: `chiaki-ng/COPYING:1-2`.
   - Exceção OpenSSL ("Additional permission under GNU AGPL version 3 section 7"): `chiaki-ng/COPYING:663-672`, igual a `chiaki-ng/LICENSES/AGPL-3.0-only-OpenSSL.txt:663-672`.
   - Etiqueta SPDX em 131 ficheiros de `lib/` e `android/`, por exemplo `chiaki-ng/lib/src/session.c:1` e `chiaki-ng/android/app/src/main/java/com/metallic/chiaki/common/RegisteredHost.kt:1`.
2. **O OrbisLink desktop é AGPL-3.0-or-later**: `LICENSE:1-2` (texto AGPL v3) e `README.md:553-555` ("AGPL-3.0-or-later"). O copyright é "the OrbisLink authors" (`README.md:557`). As fontes têm `SPDX-License-Identifier: AGPL-3.0-or-later` (por exemplo `src/orbislink/stream/credentials.h:1`).
3. **O OrbisLink TV tem de ser distribuído sob a AGPL-3.0.** Liga o `chiaki-lib` numa `.so` JNI dentro do mesmo APK e do mesmo processo, o que faz do APK uma obra combinada com código AGPL. Um APK de código fechado **não é possível** enquanto o chiaki-lib estiver no APK. Licença recomendada para o código próprio: **AGPL-3.0-or-later**, a mesma do OrbisLink (ver §3).
4. **O OpenSSL 1.1.1w** é o que o build Android do chiaki-ng descarrega (`chiaki-ng/cmake/OpenSSLExternalProject.cmake:35-37`).
   - Tem uma licença incompatível com a GPL. Só é permitido no conjunto graças à exceção do chiaki-ng, e essa exceção **não cobre o código próprio do OrbisLink TV**.
   - Além disso está em fim de vida (ver `security-review.md` SEC-07).
   - Recomendação: passar para **OpenSSL 3.x (Apache-2.0, compatível com (A)GPLv3)**. Isto resolve o problema de licença e o de segurança.
5. **Bloqueador de distribuição:** o repositório do OrbisLink TV é privado (`docs/baseline.md:22`). Antes do primeiro APK distribuído a terceiros, o código-fonte correspondente completo tem de estar acessível a quem recebe o APK. Isso implica um repositório público, ou um arquivo de fonte publicado junto de cada release.
   - O updater do OrbisLink também pressupõe um repositório público ("It needs no credentials: it assumes a public repository", `src/orbislink/update/update_checker.h:52-54`).

---

## 2. Inventário de componentes e licenças

Legenda:
- **No APK?**: se o componente acaba no APK do OrbisLink TV com a configuração do build Android do chiaki-ng (`chiaki-ng/android/app/build.gradle:35-50`).
- **Fechado?**: se, *isoladamente*, a licença permitiria um APK de código fechado.
- **AGPL?**: se a licença é compatível com distribuição num conjunto AGPL-3.0.

### 2.1 Núcleo nativo (chiaki-ng e dependências)

| Componente | Versão / commit | Licença (SPDX) | Fonte (onde confirmei) | No APK? | Obrigação | Fechado? | AGPL? |
|---|---|---|---|---|---|---|---|
| chiaki-ng (`chiaki-lib`, e JNI/Kotlin se reutilizados) | `a9a2805` (1.10.0+85) | `LicenseRef-AGPL-3.0-only-OpenSSL` (AGPL-3.0-only + exceção OpenSSL) | `chiaki-ng/COPYING:1-2,663-672`; `chiaki-ng/lib/src/session.c:1` | **Sim** (`libchiaki-jni.so`, `chiaki-ng/android/app/CMakeLists.txt:6-17`) | Fonte correspondente completa; avisos legais na UI; o conjunto fica sob AGPL-3.0; marcar as modificações (§5(a)) | **Não** | — |
| nanopb | `cad3c18` (`library.json:3` → 0.4.9.1) | `Zlib` | `chiaki-ng/third-party/nanopb/LICENSE.txt:1-8` | Sim (estático, `chiaki-ng/lib/CMakeLists.txt:208`) | Não deturpar a origem; manter o aviso nas fontes | Sim | Sim |
| jerasure | `505ccb4` (commit de 2019-08-19) | `BSD-3-Clause` | `chiaki-ng/third-party/jerasure/COPYING` | Sim (`chiaki-ng/lib/CMakeLists.txt:209`) | Reproduzir o copyright e a renúncia de garantia na documentação do binário | Sim | Sim |
| gf-complete | `fa54a46` (commit de 2019-08-19) | `BSD-3-Clause` | `chiaki-ng/third-party/gf-complete/COPYING` | Sim (via jerasure, `chiaki-ng/third-party/CMakeLists.txt:17-51`) | Igual à do jerasure | Sim | Sim |
| libcurl | `b1ef0e1` (`include/curl/curlver.h:35` → **8.11.0-DEV**, commit de 2024-11-06) | `curl` (partes: `ISC` em `lib/inet_ntop.c` e `lib/inet_pton.c`, `BSD-3-Clause` em `lib/krb5.c`) | `chiaki-ng/third-party/curl/COPYING`; `curl/LICENSES/` | Sim (`chiaki-ng/lib/CMakeLists.txt:188`; usado em `lib/src/remote/holepunch.c` e `lib/src/aia*.c`) | Aviso de copyright e permissão. `BSD-4-Clause-UC` (incompatível com GPL) só aparece em `tests/server/tftpd.c`, que não entra na lib | Sim | Sim |
| OpenSSL (libcrypto, estático) | **1.1.1w** | `OpenSSL` (licença dupla OpenSSL/SSLeay) — **não verificado localmente**, o tarball não foi descarregado | `chiaki-ng/cmake/OpenSSLExternalProject.cmake:35-37`; ativado por `-DCHIAKI_LIB_OPENSSL_EXTERNAL_PROJECT=ON` em `chiaki-ng/android/app/build.gradle:43` | Sim (`chiaki-ng/lib/CMakeLists.txt:200-201`) | Cláusulas de publicidade e aviso. A fonte correspondente tem de incluir a fonte do OpenSSL usado (`chiaki-ng/COPYING:670-672`) | Sim | **Só com exceção** (ver §3.3) |
| json-c | 0.17-20230812 | `MIT` — **não verificado localmente** | `chiaki-ng/cmake/JsoncExternalProject.cmake:10-12`; `build.gradle:44` | Sim (`chiaki-ng/lib/CMakeLists.txt:150-153`) | Aviso de copyright e permissão | Sim | Sim |
| miniupnpc | 2.2.8 | `BSD-3-Clause` — **não verificado localmente** | `chiaki-ng/cmake/MiniupnpcExternalProject.cmake:10-13`; `build.gradle:45` | Sim (`chiaki-ng/lib/CMakeLists.txt:165-167`) | Aviso e renúncia de garantia | Sim | Sim |
| Opus | — | `BSD-3-Clause` (não verificado) | Desligado no Android: `-DCHIAKI_LIB_ENABLE_OPUS=OFF` (`build.gradle:42`); só é usado se `CHIAKI_LIB_ENABLE_OPUS` (`chiaki-ng/lib/CMakeLists.txt:115-117,220`) | **Não** (passa a Sim se houver microfone, porque o encoder Opus é preciso) | — | Sim | Sim |
| cpp-steam-tools | `d36565f` | `GPL-3.0` | `chiaki-ng/third-party/cpp-steam-tools/LICENSE:1-2` | **Não** (`-DCHIAKI_ENABLE_STEAM_SHORTCUT=OFF`, `build.gradle:46`) | — | — | Sim |
| mbedTLS | v2.28.0 (`GIT_TAG 8b3f26a…`) | `Apache-2.0 OR GPL-2.0-or-later` (não verificado) | `chiaki-ng/CMakeLists.txt:30,143-146` | **Não** (a opção está OFF) | — | — | — |
| FFmpeg / PI decoder / libevent | — | LGPL/GPL (FFmpeg) | Desligados: `build.gradle:40-41`; libevent excluído no Android (`chiaki-ng/lib/CMakeLists.txt:174`) | **Não** | — | — | — |
| munit, borealis | `cfc3717`, `93c5d3b` | `MIT` (munit, não verificado) / n.a. | `chiaki-ng/.gitmodules` | **Não** (testes e Switch) | — | — | — |

### 2.2 Camada Android

As versões vêm do `libs.versions.toml` do chiaki-ng. As do OrbisLink TV ainda não existem.

| Componente | Versão / commit | Licença (SPDX) | Fonte (onde confirmei) | No APK? | Obrigação | Fechado? | AGPL? |
|---|---|---|---|---|---|---|---|
| Oboe (Maven/prefab `com.google.oboe:oboe`) | 1.10.0 | `Apache-2.0` (licença do projeto confirmada no submódulo; o POM Maven não foi verificado) | `chiaki-ng/android/gradle/libs.versions.toml:17,40`; `chiaki-ng/android/app/CMakeLists.txt:24-25` | Sim | Apache-2.0 §4: cópia da licença e `NOTICE`, se existir | Sim | Sim (só v3) |
| Oboe (submódulo) | `0ab5b12` (`include/oboe/Version.h:34-41` → 1.2.1) | `Apache-2.0` | `chiaki-ng/android/app/src/main/cpp/oboe/LICENSE` | Aparentemente **não** (o CMake usa o pacote prefab); não confirmado por build | — | Sim | Sim |
| AndroidX (activity, appcompat, core-ktx, constraintlayout, recyclerview, preference, lifecycle, room) | 1.9.3, 1.7.0, 1.13.1, 2.2.0, 1.3.2, 1.2.1, 2.8.7, 2.6.1 | `Apache-2.0` — **não verificado localmente** (sem cache Maven) | `chiaki-ng/android/gradle/libs.versions.toml:6-7,10-15,20-35` | Depende do que o OrbisLink TV usar | Apache-2.0 §4 | Sim | Sim |
| Material Components | 1.12.0 | `Apache-2.0` (não verificado) | `libs.versions.toml:16,26` | Provavelmente não (Compose for TV) | Apache-2.0 §4 | Sim | Sim |
| Kotlin stdlib / kotlinx-coroutines | 1.9.24 / 1.8.1 | `Apache-2.0` (não verificado) | `libs.versions.toml:3,5,31` | Sim | Apache-2.0 §4 | Sim | Sim |
| Moshi (+ Okio transitivo) | 1.15.2 | `Apache-2.0` (não verificado) | `libs.versions.toml:8,37-38`; Okio importado em `chiaki-ng/android/app/src/main/java/com/metallic/chiaki/common/SerializedSettings.kt:22-24` | Só se for reutilizado | Apache-2.0 §4 | Sim | Sim |
| JUnit | 4.13.2 | `EPL-1.0` | `chiaki-ng/android/app/build.gradle:135` (`testImplementation`) | **Não** | — | — | — |
| Compose, Compose for TV (`androidx.tv`), PackageInstaller (plataforma) | a definir | `Apache-2.0` esperado — **não verificado** (o projeto ainda não existe) | — | Sim | Apache-2.0 §4 | Sim | Sim |

### 2.3 Recursos do OrbisLink que podem ser reutilizados

| Componente | Versão / commit | Licença (SPDX) | Fonte (onde confirmei) | No APK? | Obrigação | Fechado? | AGPL? |
|---|---|---|---|---|---|---|---|
| Código do OrbisLink desktop (por exemplo o filtro de logs do chiaki, as regras de credenciais) | `919685e` | `AGPL-3.0-or-later` | `LICENSE:1-2`; `README.md:553-557` | Só se for portado | Manter o copyright "the OrbisLink authors" e o SPDX | **Não** | Sim |
| Figtree (fonte) | — | `OFL-1.1` | `third-party/figtree/LICENSE.txt:1-5` | Só se for reutilizado | Incluir o texto OFL; não vender a fonte sozinha; mudar o nome se for modificada (Reserved Font Name) | Sim | Sim |
| JetBrains Mono (fonte) | — | `OFL-1.1` | `third-party/jetbrains-mono/LICENSE.txt:1-5` | Igual | Igual à Figtree | Sim | Sim |
| Lucide (ícones) | — | `ISC` + `MIT` (ícones derivados do Feather) | `third-party/lucide/LICENSE:1-15,17-25` | Só se for reutilizado | Aviso ISC e, para os ícones da lista do Feather, aviso MIT | Sim | Sim |
| LibOrbisPkg (port C++) | — | `LGPL-3.0` | `third-party/liborbispkg/LICENSE:1-2`; `third-party/liborbispkg/README.md:3-6` | **Não** (fpkg não faz parte do Remote Play) | — | — | Sim |
| 7-Zip | — | LGPL + restrição unRAR | `README.md:575-581` | **Não** | — | — | — |

---

## 3. Que licença o OrbisLink TV tem de ter

### 3.1 Porquê

- O `chiaki-lib` é ligado estaticamente na `libchiaki-jni.so` (`chiaki-ng/android/app/CMakeLists.txt:6-17`). Essa `.so` é carregada no mesmo processo que o código Kotlin e troca estruturas de dados com ele por JNI.
- A FSF considera uma combinação destas, com ligação no mesmo espaço de endereços e partilha de estruturas, uma obra única. O APK é portanto uma "work based on" o chiaki-ng.
- A AGPL-3.0 §5(c) exige que a obra inteira seja licenciada sob a AGPL a quem a recebe. A §10 e a §12 proíbem impor restrições adicionais.
- Usar só o protocolo sem o código do chiaki-ng (por exemplo uma reimplementação "clean-room") mudaria esta conclusão. Fora do âmbito do Sprint 0.

### 3.2 Opções para o código próprio

Todas resultam num APK distribuído sob a AGPL-3.0.

| Opção | Efeito | Recomendação |
|---|---|---|
| **AGPL-3.0-or-later** | Igual ao OrbisLink: permite trocar código nos dois sentidos sem fricção. O conjunto fica efetivamente AGPL-3.0-only por causa do chiaki-ng. | **Recomendada** |
| AGPL-3.0-only | Fica alinhado com o chiaki-ng. Impede usar código do OrbisLink sob versões futuras da AGPL. | Aceitável |
| GPL-3.0-or-later | A GPL v3 §13 permite combinar com AGPL v3. O APK continua sujeito à §13 da AGPL e a fonte continua obrigatória. Não ganha nada na prática. | Não |
| Apache-2.0 / MIT | O código próprio poderia ser permissivo, mas o APK continua AGPL. Só se justifica se o código for reutilizado fora do APK. | Não, salvo decisão explícita |
| Proprietária / fechada | Incompatível com distribuir o chiaki-lib. | **Impossível** |

### 3.3 Exceção OpenSSL

- O build Android do chiaki-ng liga **OpenSSL 1.1.1w** (`chiaki-ng/cmake/OpenSSLExternalProject.cmake:36`). A licença OpenSSL/SSLeay tem cláusulas de publicidade incompatíveis com a GPL.
- O chiaki-ng resolve isto com a permissão adicional da §7 (`chiaki-ng/COPYING:663-672`). Essa permissão só vale para o código cujos autores a concedem.
- Se o código próprio do OrbisLink TV (ou código copiado do OrbisLink) ficar no mesmo binário que o OpenSSL 1.1.1 **sem** a mesma exceção, a combinação deixa de ser distribuível segundo a licença desse código.
- Soluções, por ordem de preferência:
  1. **Migrar para OpenSSL 3.x (Apache-2.0)**, compatível com a (A)GPLv3. Também resolve o fim de vida, ver `security-review.md` SEC-07. Implica alterar ou contornar `OpenSSLExternalProject.cmake`, ou seja, um patch ao submódulo ou uma toolchain própria.
  2. Acrescentar ao código próprio a mesma exceção OpenSSL da §7. É possível, mas mantém uma versão sem suporte.
- A exceção do chiaki-ng exige também que a fonte correspondente inclua as partes do OpenSSL usadas (`chiaki-ng/COPYING:670-672`).

---

## 4. Obrigações concretas (checklist para o primeiro release)

### 4.1 Código-fonte correspondente (AGPL §6)

- [ ] **Repositório público**, ou um local público equivalente, **antes** do primeiro APK distribuído a terceiros. Hoje o repo é privado (`docs/baseline.md:22`).
- [ ] Cada release (Stable e Beta) tem uma tag no commit exato do build. O APK e a fonte ficam no **mesmo local** (§6(d)), com indicação clara de onde está a fonte.
- [ ] **Arquivo de fonte completo anexado a cada GitHub Release.** O "Source code (zip)" automático do GitHub **não inclui submódulos**, por isso o chiaki-ng e os submódulos aninhados ficariam de fora. Tem de incluir também:
  - o próprio chiaki-ng e os submódulos aninhados (nanopb, jerasure, gf-complete, curl);
  - os tarballs de OpenSSL, json-c e miniupnpc que o CMake descarrega (`chiaki-ng/cmake/*ExternalProject.cmake`);
  - os scripts de build: Gradle, CMake e o workflow de CI.

  A §1 da AGPL define "Corresponding Source" como incluindo os scripts de compilação.
- [ ] Qualquer patch ao chiaki-ng fica num fork ou em ficheiros de patch versionados, com aviso de modificação e data (§5(a)).
- [ ] A fonte continua disponível enquanto o APK estiver disponível (§6(d)). Não apagar releases antigas sem apagar também os APKs.
- [ ] A chave de assinatura **não** faz parte da fonte correspondente. A obrigação de "Installation Information" (§6, User Products) só se aplica quando a app é distribuída com o dispositivo, que não é o caso. O utilizador pode instalar o seu próprio build assinado com outra chave, depois de desinstalar.

### 4.2 Avisos no ecrã "Acerca / Licenças" (AGPL §5(d), "Appropriate Legal Notices")

A AGPL exige que uma UI interativa mostre os avisos legais de forma visível e conveniente. O ecrã "Acerca" do OrbisLink TV deve ter:

- [ ] Nome, versão, `versionCode`, canal (Stable/Beta) e commit.
- [ ] Copyright do OrbisLink TV e "baseado no chiaki-ng, © os autores do chiaki-ng".
- [ ] Indicação de que o programa **não tem garantia** e é distribuído sob a **GNU AGPL v3**. O texto completo da licença tem de estar **dentro da app** (asset), legível sem rede.
- [ ] **Link para a fonte correspondente** da versão em execução: o URL da tag ou da release.
- [ ] Lista de componentes de terceiros com licença e avisos: §2 deste documento, filtrado pelo que estiver mesmo no APK. Inclui os textos BSD/MIT/Zlib/ISC/curl, o aviso OpenSSL (enquanto for 1.1.1) e Apache-2.0 + `NOTICE` dos artefactos AndroidX/Oboe/Kotlin.
  - Recomendação: gerar a lista automaticamente no build, por exemplo com um plugin de licenças, e acrescentar à mão a parte nativa, que o Gradle não vê.
- [ ] Nota de marcas (ver §5).
- Precedente: o chiaki-ng Android **não tem** ecrã "Acerca/licenças" (não encontrado em `chiaki-ng/android/app/src/main/java/**` nem em `res/values/strings.xml`). Não serve de modelo.

### 4.3 Cláusula de rede (AGPL §13)

- A §13 obriga a oferecer a fonte a quem **interage com o programa remotamente através de uma rede**. O OrbisLink TV é um cliente: o utilizador interage localmente (comando da TV / DualSense) e a consola é um par de protocolo, não um "utilizador".
- **Conclusão: a §13 não é acionada no uso previsto.** A obrigação de fonte vem da §6, porque o APK é distribuído.
- Passa a aplicar-se se o OrbisLink TV vier a expor uma interface a utilizadores remotos, por exemplo uma UI web de controlo na box ou um relay de streaming. Nesse caso essa interface tem de oferecer a fonte.
- O link para a fonte no ecrã "Acerca" (§4.2) cobre os dois casos.

### 4.4 Sem restrições adicionais (AGPL §7, §10, §12)

- [ ] Sem EULA ou termos que proíbam engenharia inversa, redistribuição, modificação ou uso comercial.
- [ ] O updater não pode impedir o utilizador de instalar um build próprio. Pode avisar que a assinatura é diferente (ver `security-review.md` SEC-05).
- [ ] Permitido: recusar direitos de marca sobre o nome e logótipo "OrbisLink TV" (§7(e)). Convém declará-lo no `README` e no `NOTICE`.

### 4.5 Cabeçalhos e ficheiros no repositório

- [ ] `LICENSE` (texto AGPL-3.0) na raiz do OrbisLink TV. Se se mantiver OpenSSL 1.1.1, juntar o texto da exceção.
- [ ] `SPDX-License-Identifier` em cada ficheiro próprio, como no OrbisLink.
- [ ] `NOTICE` / `THIRD_PARTY_NOTICES` com a tabela da §2.
- [ ] Não alterar os cabeçalhos de copyright do chiaki-ng nem do OrbisLink quando se copia código (prática já seguida em `README.md:563-564`).

---

## 5. Marcas (Sony e outras)

**Factos confirmados:**
- O chiaki-ng declara "This project is not endorsed or certified by Sony Interactive Entertainment LLC." (`chiaki-ng/README.md:11-12`).
- O `README.md` do OrbisLink **não tem** nota de marcas (a pesquisa por "trademark|affiliat" em `README.md` e `docs/*.md` não encontrou nada).

**Marcas a ter em conta:**
- Sony: "PlayStation", "PS5", "PS4", "PS" e logótipos, "DualSense", "DualShock", "PlayStation Network"/"PSN", "PS Remote Play"/"Remote Play" e os símbolos dos botões △ ○ × □.
- Google: "Android TV" e "Google TV".

Não verifiquei registos específicos. Esta é a lista habitual de marcas da Sony e da Google.

**Recomendações:**

1. **Nome da app:** "OrbisLink TV" não contém marcas da Sony. Sem "PS", "PS5", "PlayStation", "DualSense" ou "Remote Play" no nome, no `applicationId`, no ícone ou no banner da TV.
   - "Orbis" é o nome de código interno da PS4. Não verifiquei se é marca registada; convém confirmar antes de investir na marca.
2. **Ícone e banner Android TV:** desenho próprio. Sem logótipo PS, sem os símbolos △○×□, sem silhueta de DualSense que copie a trade dress da Sony e sem a combinação azul PlayStation com tipografia PS.
3. **Texto descritivo:** uso nominativo, só o necessário e em texto simples, por exemplo "cliente de Remote Play para consolas PS5 na rede local". Nunca sugerir que é oficial ou certificado.
4. **Nota de marcas obrigatória**, no "Acerca", no README e na página de releases. Exemplo:
   > "O OrbisLink TV é um projeto independente e não é afiliado, patrocinado, endossado nem certificado pela Sony Interactive Entertainment. PlayStation, PS5, DualSense e Remote Play são marcas da Sony Interactive Entertainment Inc. Android TV é marca da Google LLC."
5. **Glifos dos botões na UI:** risco baixo em ecrãs de ajuda ou mapeamento, mas evitar os símbolos △○×□ como elemento de marca. Nos ecrãs de mapeamento, preferir rótulos de texto ou glifos genéricos.
6. **Logótipos do chiaki-ng** (`chiaki-ng/assets/*.svg`): não reutilizar como marca do OrbisLink TV. É a marca do upstream, e a licença dos assets não foi verificada em separado.

**Risco legal fora das licenças (não avaliado):**
- A GUI desktop do chiaki-ng embute um client ID e um *client secret* OAuth de PSN (`chiaki-ng/gui/include/psnaccountid.h:19`, usado em `chiaki-ng/gui/src/psnaccountid.cpp:11` e `chiaki-ng/gui/src/psntoken.cpp:14`).
- Não encontrei uso disto no OrbisLink (pesquisa por `client_secret|CLIENT_ID|oauth` em `src/orbislink` sem resultados).
- **Recomendação:** não incluir login PSN, holepunch ou obtenção automática do Account ID na v1. O risco de termos de serviço e de credenciais não tem dono.

---

## 6. Decisões para o utilizador

| # | Decisão | Recomendação |
|---|---|---|
| L1 | Licença do código próprio (ADR-0002) | **AGPL-3.0-or-later** |
| L2 | Tornar público o repositório OrbisLink TV antes do primeiro APK distribuído (ou criar um repo público de releases + fonte) | **Sim**, obrigatório para cumprir a §6 e para o updater funcionar sem credenciais |
| L3 | OpenSSL: migrar para 3.x (patch ao chiaki-ng / toolchain própria) ou manter 1.1.1w com a exceção acrescentada ao código próprio | **Migrar para 3.x** (licença + segurança) |
| L4 | Fonte correspondente: anexar um arquivo completo (submódulos + tarballs externos) a cada release | **Sim**, automatizado no workflow |
| L5 | Nome, ícone e `applicationId` sem marcas da Sony; nota de marcas na UI e no README | **Sim** |
| L6 | Login PSN / holepunch (client secret da Sony) fora da v1 | **Fora** |

---

## 7. Ainda não verificado

- Licenças reais dos tarballs **OpenSSL 1.1.1w, json-c 0.17-20230812 e miniupnpc 2.2.8**: não foram descarregados (sem rede, sem pasta `_deps` no disco). As licenças indicadas são as conhecidas publicamente.
- Licenças e `NOTICE` dos **artefactos Maven** (AndroidX, Material, Kotlin, Moshi/Okio, Oboe 1.10.0): não há cache Gradle nem POMs inspecionados.
- Dependências de **Compose / Compose for TV** do OrbisLink TV: o projeto Gradle ainda não existe.
- Se o **submódulo Oboe** (`0ab5b12`) entra de facto no build. Pela leitura do CMake não entra (é usado o prefab Maven), mas não foi confirmado por build.
- **Backend TLS do curl no Android** e qual o OpenSSL ligado (só `OpenSSL_Crypto` aparece em `chiaki-ng/lib/CMakeLists.txt:200-201`). Afeta o inventário se o curl trouxer `libssl`.
- Se a licença dos **assets** do chiaki-ng (`chiaki-ng/assets/`, `android/app/src/main/res/`) é a AGPL do repositório ou outra.
- Situação de marca de "Orbis" e "OrbisLink".
- Risco legal das chaves e constantes do protocolo Remote Play no `chiaki-lib` (por exemplo `lib/src/rpcrypt.c`): não avaliado, porque é fora de licenças de software.
- Se existe uma opção CMake para excluir `holepunch.c` / curl / miniupnpc do `chiaki-lib`. Não encontrei nenhuma: `chiaki-ng/lib/CMakeLists.txt:43,90` incluem o holepunch sempre e a `:188` liga sempre o curl.
