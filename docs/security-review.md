# Revisão de segurança inicial — OrbisLink TV (Sprint 0)

> Estado: **concluída para o Sprint 0**, com limitações (secção 9). Só leitura de código; sem rede, sem builds, sem testes dinâmicos.
> Agente E (Security / Licensing). Data: 2026-12-06.
> O OrbisLink TV ainda não tem código. Os findings descrevem riscos **herdados** se o código de referência for portado tal como está, e **requisitos** para o primeiro release.
> Esta revisão **não** garante a ausência de vulnerabilidades. Reduz riscos conhecidos; não os elimina.

Referências lidas:
- `chiaki-ng/` = `/home/user/OrbisLink/third-party/chiaki-ng/` (commit `a9a2805`).
- `OrbisLink/` = `/home/user/OrbisLink/` (commit `919685e`).
- Kotlin do chiaki-ng: `chiaki-ng/android/app/src/main/java/com/metallic/chiaki/` (abreviado `…/chiaki/`).

---

## 1. Escala de severidade

| Severidade | Significado neste projeto |
|---|---|
| **Blocker** | Impede o primeiro release: o código não pode ser distribuído, ou existe comprometimento remoto sem interação do utilizador |
| **Critical** | Fuga de credenciais ou execução de código não autorizado num fluxo normal de utilização |
| **Major** | Fuga ou comprometimento que exige uma condição adicional (acesso ao dispositivo, à conta Google, ao CI ou à cadeia de build) |
| **Minor** | Defesa em profundidade, higiene, ou risco que só se materializa se uma funcionalidade opcional for ativada |
| **Nit** | Melhoria pequena, ou um bom padrão a preservar |

Não há findings **Blocker** de segurança: não existe código. O bloqueador de *licenciamento* (repositório privado / fonte correspondente) está em `docs/licenses.md` §1.5 e §4.1.

## 2. Ativos e modelo de ameaça (resumo)

**Ativos:**

| Ativo | O que é | Onde aparece no código de referência |
|---|---|---|
| `rp_regist_key` | 16 bytes, autentica o dispositivo na consola | `chiaki-ng/lib/include/chiaki/regist.h:58`; `CHIAKI_SESSION_AUTH_SIZE 0x10` em `chiaki-ng/lib/include/chiaki/session.h:73` |
| `rp_key` | 16 bytes; é passado como `morning` à sessão | `chiaki-ng/lib/include/chiaki/regist.h:60`; `…/chiaki/main/MainActivity.kt:183` passa `rpRegistKey`/`rpKey` a `ConnectInfo(registKey, morning)` em `…/chiaki/lib/Chiaki.kt:67-73` |
| `ap_key` | chave do AP da consola | `…/chiaki/common/RegisteredHost.kt:17`; vem de `chiaki-ng/lib/src/regist.c:856` |
| PSN Account ID | 8 bytes em base64; identificador pessoal (PII) | — |
| PIN | de registo (8 dígitos) e de login | — |
| Chave de assinatura do APK | — | — |
| Canal de updates | — | — |

**Atacantes considerados:**
- A1: app maliciosa no mesmo dispositivo.
- A2: pessoa com acesso físico, ADB ou cópia de segurança do dispositivo.
- A3: atacante na LAN.
- A4: atacante na rede entre a box e o GitHub.
- A5: comprometimento da conta GitHub ou do CI.
- A6: comprometimento de uma dependência ou da cadeia de download do build.

**Limitação de protocolo (informativo, não mitigável no cliente).** O `RP-Registkey` viaja **em claro** no pedido HTTP de sessão (`chiaki-ng/lib/src/session.c:887-895`). O *wakeup* envia `user-credential` derivado da chave de registo em UDP (`chiaki-ng/lib/src/discovery.c:83`; derivação em `…/chiaki/discovery/DiscoveryManager.kt:66-75`).
- Um atacante A3 que observe o tráfego obtém o `rp_regist_key`.
- Não confirmei se o `rp_key` alguma vez circula em claro.
- O modelo de ameaça do OrbisLink TV **assume uma LAN de confiança**. Isto deve ser dito ao utilizador e nunca deve haver exposição à WAN por omissão.

---

## 3. Findings

### Resumo

| ID | Severidade | Tema | Componente |
|---|---|---|---|
| SEC-01 | **Critical** | Log de registo contém `RP-RegistKey`/`RP-Key` decifrados e é partilhável | chiaki-lib + chiaki-ng Android |
| SEC-02 | **Major** | Credenciais Remote Play em claro (Room) com `allowBackup="true"` | chiaki-ng Android |
| SEC-03 | **Major** | Exportação/importação de credenciais em JSON em claro, partilhada com qualquer app | chiaki-ng Android |
| SEC-04 | **Major** | Logs de sessão verbose com `RP-Registkey`; todos os logs nativos vão para o logcat | chiaki-lib + chiaki-ng Android |
| SEC-05 | **Major** | Cadeia de confiança do updater de referência é *fail-open*; o hash está no mesmo domínio de confiança | OrbisLink updater |
| SEC-06 | **Major** | Gestão da chave de assinatura: debug assinado com a chave de release; CI com permissões largas; Beta publicado automaticamente | chiaki-ng Gradle + OrbisLink CI |
| SEC-07 | **Major** | OpenSSL 1.1.1w (fim de vida) ligado estaticamente | chiaki-ng CMake |
| SEC-08 | **Major** | json-c e miniupnpc descarregados no build sem hash | chiaki-ng CMake |
| SEC-09 | Minor | Gradle sem `verification-metadata.xml`; wrapper sem checksum | chiaki-ng Gradle |
| SEC-10 | Minor | libcurl num snapshot `8.11.0-DEV` (passa a Major se o PSN/holepunch for ativado) | chiaki-ng submódulo |
| SEC-11 | Minor | PIN: o de login é persistido em claro no OrbisLink; o de registo segue em `Parcelable`/Intent | OrbisLink + chiaki-ng |
| SEC-12 | Minor | Chaves passadas em extras de Intent entre Activities | chiaki-ng Android |
| SEC-13 | Minor | Padrões do OrbisLink desktop a não portar: permissões por omissão no ficheiro de credenciais, instalador em `/tmp`, redirects sem restrição de protocolo | OrbisLink |
| SEC-14 | Minor | Permissões a mais no manifesto do chiaki-ng para uso em TV | chiaki-ng Android |
| SEC-15 | Nit | Sem `network_security_config` explícito | chiaki-ng Android |
| SEC-16 | Nit | `Log.i` com hosts descobertos e com o objeto importado | chiaki-ng Android |
| SEC-17 | Nit (positivo) | Componentes exportados mínimos; FileProvider não exportado; repositórios Gradle restritos; submódulos pinados por commit | chiaki-ng |
| SEC-18 | Nit (positivo) | Filtro de hexdump e redação no OrbisLink: reutilizar | OrbisLink |

---

### SEC-01 — Critical — Log de registo expõe as chaves e é partilhável

**Componente:** chiaki-lib (`regist.c`) + app Android do chiaki-ng (`regist/`).

**Evidência:**
- `chiaki-ng/lib/src/regist.c:806-809`: decifra o payload da resposta de registo e faz `chiaki_log_hexdump(..., CHIAKI_LOG_VERBOSE, payload, ...)`.
- O payload contém os cabeçalhos `PS5-RegistKey`/`PS4-RegistKey`, `RP-Key` e `AP-Key`. Prova: são analisados logo a seguir, em `regist.c:856`, `:861` e `:880`.
- `…/chiaki/regist/RegistExecuteViewModel.kt:34`: o log de registo é criado com `ChiakiLog.Level.ALL`, que inclui VERBOSE. O filtro de VERBOSE está comentado na mesma linha.
- `…/chiaki/regist/RegistExecuteActivity.kt:85-91`: o botão "partilhar log" envia o texto completo com `ACTION_SEND` para qualquer app.
- `chiaki-ng/android/app/src/main/cpp/log.c:106-116`: o callback JNI também escreve cada linha no **logcat** (`log_cb_android`, `log.c:39`).

**Cenário:**
1. O registo falha ou o utilizador quer ajuda e partilha o log, por exemplo numa issue do GitHub ou num chat.
2. O log leva `RP-RegistKey` e `RP-Key` em hexadecimal.
3. Qualquer pessoa com acesso à LAN da consola consegue então autenticar-se como esse dispositivo: iniciar sessão Remote Play, ver o ecrã e controlar a consola.
4. O mesmo conteúdo fica no logcat, acessível por ADB, `bugreport` ou ferramentas de suporte.

**Recomendação (OrbisLink TV):**
1. Nunca ativar VERBOSE ou DEBUG do chiaki-lib em builds de release, nem no registo.
2. No callback de log JNI próprio, **descartar todas as linhas de hexdump** antes de qualquer destino (logcat, ficheiro, UI) e aplicar redação. Portar a lógica do OrbisLink (ver SEC-18): `OrbisLink/src/orbislink/stream/chiaki_log_bridge.cpp:81-112` (`isHexdumpLine` + `forward`) e `OrbisLink/src/orbislink/common/log.cpp:156-195` (`redactSensitive`).
3. A UI de registo mostra estados (a registar / PIN errado / sucesso), não o log bruto. Se houver "partilhar diagnóstico", só depois da redação.
4. **Teste obrigatório:** passar uma resposta de registo sintética e uma linha `RP-Registkey: …` pelo filtro e verificar que nenhum byte das chaves sai.

### SEC-02 — Major — Credenciais em claro em Room, com cópia de segurança ativa

**Componente:** app Android do chiaki-ng (`common/`, manifesto).

**Evidência:**
- `…/chiaki/common/RegisteredHost.kt:11-24`: a tabela `registered_host` tem `rp_regist_key` (BLOB, l.21), `rp_key` (BLOB, l.23) e `ap_key` (l.17), sem cifra.
- `…/chiaki/common/AppDatabase.kt:41-46`: `Room.databaseBuilder(..., "chiaki")` sem SQLCipher nem cifra de campos.
- `chiaki-ng/android/app/src/main/AndroidManifest.xml:18`: `android:allowBackup="true"`.
- Sem `dataExtractionRules` nem `fullBackupContent` na app (a pesquisa só encontrou estes atributos nos exemplos do Oboe).
- O Account ID PSN **não** é persistido pelo chiaki-ng Android: só existe em `RegistInfo` (`…/chiaki/lib/Chiaki.kt:466-473`), e não o encontrei em `Preferences.kt` nem em `RegisteredHost`.

**Cenário:**
- A2: a cópia de segurança da app (Auto Backup na nuvem, onde existir, ou transferência entre dispositivos) leva a base de dados com as chaves em claro para fora da box.
- O mesmo acontece com uma cópia do diretório de dados num dispositivo com root ou num build `debuggable`.

**Recomendação (OrbisLink TV):**
1. `android:allowBackup="false"`, `android:fullBackupContent="false"` (API ≤ 30) e `android:dataExtractionRules` a excluir **todos** os domínios de `cloud-backup` e `device-transfer` (API 31+).
2. Guardar os segredos (`rp_regist_key`, `rp_key`, `ap_key`, Account ID, PIN de login se for lembrado) **cifrados com AES-256-GCM, com uma chave não exportável do Android Keystore**.
   - Um blob por consola, ou um blob único, num ficheiro privado ou DataStore.
   - Metadados não secretos (nome, MAC/host id, target) podem ficar em claro para a listagem.
   - Alternativa: Tink (`AndroidKeysetManager` com chave mestra no Keystore, Apache-2.0).
   - **Não** adotar `EncryptedSharedPreferences` (`androidx.security:security-crypto`): a Google marcou-a como *deprecated*. Confirmar o estado atual antes de qualquer uso.
   - **Room em claro (padrão chiaki-ng): não recomendado.**
3. Tratar a perda da chave do Keystore (reset, Keystore corrompido em boxes baratas, `AEADBadTagException` / `KeyPermanentlyInvalidatedException`): apagar o blob e pedir novo registo, sem crash.
4. **Limite honesto:** o Keystore não protege contra root, nem contra código a correr com o UID da app. Protege contra cópias de ficheiros e cópias de segurança fora do dispositivo. As boxes sem TEE/StrongBox usam um Keystore por software.

### SEC-03 — Major — Exportação de definições com chaves em JSON em claro

**Componente:** chiaki-ng Android, `common/SerializedSettings.kt`.

**Evidência:**
- `…/chiaki/common/SerializedSettings.kt:28-53`: `rp_regist_key`, `rp_key` e `ap_key` são serializados (em base64, l.90).
- `:110-124`: exportação.
- `:126-146`: o ficheiro é escrito em `cacheDir/export_settings/chiaki-settings.json` e partilhado com `ACTION_SEND` para qualquer app escolhida. **O ficheiro não é apagado depois.**
- `chiaki-ng/android/app/src/main/res/xml/filepaths.xml:6-8` expõe essa pasta ao FileProvider.
- `:148-227`: a importação aceita chaves de qualquer ficheiro, depois de confirmação.

**Cenário:** o utilizador "faz backup" para o Google Drive ou para o e-mail. As chaves ficam em claro fora do dispositivo e numa conta de terceiros. A cópia em cache sobrevive no dispositivo.

**Recomendação (OrbisLink TV):**
- **Não ter exportação de credenciais na v1.** Re-registar é barato (PIN de 8 dígitos).
- Se vier a ser pedido: cifrar com uma frase-passe do utilizador (KDF lenta + AES-GCM), mostrar um aviso explícito, escrever em `cacheDir` e apagar logo após a partilha.

### SEC-04 — Major — Logs de sessão com segredos; todos os logs nativos vão para o logcat

**Componente:** chiaki-lib + JNI/Kotlin do chiaki-ng.

**Evidência:**
- `chiaki-ng/lib/src/session.c:887-895`: o pedido de sessão inclui `RP-Registkey: %s`. Em `:954-955` é feito hexdump VERBOSE desse pedido.
- `chiaki-ng/lib/src/ctrl.c:1313-1314`: hexdump VERBOSE do pedido *ctrl* (auth em base64).
- `chiaki-ng/android/app/src/main/cpp/chiaki-jni.c:214`: VERBOSE ativo quando `logVerbose`, que por omissão é falso (`…/chiaki/common/Preferences.kt:92-95`).
- Logs em ficheiro: `…/chiaki/session/StreamSession.kt:61`; ficheiros guardados em `filesDir/session_logs` (`…/chiaki/common/LogManager.kt:13,36`).
- Os logs são partilháveis com `ACTION_SEND` (`…/chiaki/settings/SettingsLogsFragment.kt:69-79`).
- `chiaki-ng/android/app/src/main/cpp/log.c:39`: **toda** a mensagem nativa vai para o logcat, independentemente do ficheiro.

**Cenário:** um utilizador ativa "log verbose" para diagnosticar um problema e partilha o ficheiro. O `rp_regist_key` vai junto. Mesmo sem verbose, IP, host id e nicknames aparecem no logcat.

**Recomendação:**
- Pelo mesmo filtro de SEC-01: descartar hexdumps e aplicar redação em todos os destinos.
- Nível por omissão INFO; VERBOSE só em builds `debug`.
- Em release, o logcat só recebe WARNING/ERROR já redigidos.
- Logs só em armazenamento privado, com rotação. Partilha só via FileProvider, do ficheiro já redigido.
- Nunca registar Account ID, PIN, `rp_key`, `morning`, `ap_key`, tokens, URLs com credenciais nem o caminho do APK descarregado com dados pessoais.

### SEC-05 — Major — Updater de referência: verificação *fail-open* e hash no mesmo domínio de confiança

**Componente:** OrbisLink `update/` e `qt/app_controller.cpp`. Só a parte de segurança; a auditoria funcional está em `docs/audit/updater.md`.

**Evidência:**
- `OrbisLink/src/orbislink/update/update_checker.h:25-32`: "Empty means "not published" — and then nothing is verified".
- `OrbisLink/src/orbislink/qt/app_controller.cpp:3843-3857`: se o pedido do `.sha256` falhar (erro de rede ou código não-2xx), `expected` fica vazio **sem erro**.
- `:3877-3886`: a comparação do hash só acontece se `expected` não estiver vazio.
- `:3897-3902`: sem hash, **só regista um aviso** ("only HTTPS vouched for the file") e continua.
- `:3912`: executa o instalador.
- O `.sha256` é gerado no mesmo job e publicado na mesma release que o binário (`OrbisLink/.github/workflows/release.yml:609-615`). Protege contra corrupção, **não** contra quem consiga publicar na release.
- Positivo: TLS verificado (`OrbisLink/src/orbislink/net/http_client.cpp:180-183`).

**Cenário:**
- A4 com capacidade de bloquear só o pedido `.sha256` desativa a verificação.
- A5 (conta ou token do GitHub comprometido) publica um binário e o `.sha256` correspondente.
- No Android, o sistema já recusa um update de mesmo `packageName` com outra assinatura. Mas um APK com **outro** `packageName` instala-se como app nova com o mesmo prompt.

**Recomendação para o OrbisLink TV:**

**Mínimo (gate do primeiro release):**
1. Só HTTPS: `cleartextTrafficPermitted="false"`, sem `TrustManager`/`HostnameVerifier` próprios e só CAs do sistema (o default para `targetSdk` ≥ 24).
2. SHA-256 do APK publicado na release e verificado **fail-closed**: sem hash, ou se o hash não for obtido, **não instala**.
3. Antes do `PackageInstaller`, `PackageManager.getPackageArchiveInfo(apk, GET_SIGNING_CERTIFICATES)` e confirmar que:
   - (a) `packageName` é igual ao `context.packageName`;
   - (b) o SHA-256 do certificado de assinatura pertence ao conjunto **fixado no código da app**;
   - (c) o `longVersionCode` é maior que o instalado (sem downgrade);
   - (d) o canal é coerente: o Beta não chega a quem está no Stable.
4. O APK é descarregado para armazenamento **privado** (`noBackupFilesDir`/`cacheDir`), nunca para armazenamento externo, e é verificado **e** instalado a partir do mesmo ficheiro, numa sessão `PackageInstaller` escrita a partir dele. Assim não há janela entre verificar e instalar em que o ficheiro possa ser trocado.
5. Confirmação do utilizador sempre (o Android exige-a para apps não privilegiadas). A permissão `REQUEST_INSTALL_PACKAGES` é pedida só quando é precisa.
6. Erros como tipos explícitos (hash diferente, assinatura diferente, downgrade), mostrados ao utilizador e não só no log.

**Forte (recomendado antes de abrir o canal Stable a terceiros):**
7. **Manifesto de release assinado** (por exemplo Ed25519/minisign) com `versionCode`, canal, SHA-256, tamanho, `minSdk` e data de expiração. A chave privada fica **fora do GitHub** e a chave pública vai fixada na app. Protege contra A5 mesmo sem acesso à chave do APK, incluindo *rollback* para versões antigas assinadas e o canal Beta servido no Stable.
8. Proteção contra congelamento: rejeitar manifestos expirados ou mais antigos do que o último visto.
9. Assinatura do APK **fora do GitHub** (máquina offline / HSM), ou pelo menos num GitHub Environment protegido (ver SEC-06). Assim o comprometimento do repo, por si só, não chega para produzir um APK aceite.
10. Opcional: atestação de proveniência do build (SLSA / artifact attestations).

### SEC-06 — Major — Chave de assinatura e CI

**Componente:** chiaki-ng Gradle; OrbisLink `release.yml` como padrão de CI.

**Evidência:**
- `chiaki-ng/android/app/build.gradle:88-104`: keystore e palavras-passe lidas de `local.properties`. Não é um problema em si, desde que não seja commitado.
- `:97`: `buildTypes.debug.signingConfig = signingConfigs.release`. **Os builds debug (`debuggable`) são assinados com a chave de release.**
- `OrbisLink/.github/workflows/release.yml:49-50`: `permissions: contents: write` ao nível do workflow, herdado por todos os jobs. Esses jobs incluem actions de terceiros fixadas por tag (por exemplo `jurplel/install-qt-action@v4`, `softprops/action-gh-release@v2` em `:620`) e um download sem hash (`:178`, FFmpeg "latest").
- `release.yml:8-15,24`: cada push à branch `beta` publica automaticamente uma prerelease que chega ao canal Testing.

**Cenário:**
- Um APK debug assinado com a chave de release, se sair do CI (artefacto, teste partilhado), instala-se **por cima** da app de release, porque a assinatura é a mesma. Com `debuggable`, `run-as` dá acesso aos dados e às credenciais.
- No OrbisLink TV, Beta e Stable no mesmo `applicationId` obrigam a usar a mesma chave. Um push à `beta`, ou um comprometimento de uma action de terceiros num job com segredos, produz um APK assinado e aceite por todos os utilizadores Beta.

**Recomendação:**
1. Keystore **nunca** no repositório. `.gitignore` com `*.jks`, `*.keystore`, `keystore.properties`, `local.properties` e `signing/`. Ativar secret scanning e push protection.
2. Segredos (`ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`) só num **GitHub Environment** `release` com *required reviewers* e *deployment branches* restritos a `main` e às tags `v*` (e `beta`, se a decisão D-S3 o permitir).
3. Um job de assinatura **separado** do build, sem actions de terceiros desnecessárias:
   - descodificar o keystore para `$RUNNER_TEMP` com `umask 077`;
   - passar as palavras-passe por variável de ambiente, nunca em argumentos de linha de comando;
   - `apksigner sign` (esquemas v2+v3);
   - `apksigner verify --print-certs` e comparar com o SHA-256 esperado (o build falha se for diferente);
   - apagar o keystore num passo `if: always()`.
4. Permissões mínimas: `permissions: contents: read` no topo e `contents: write` só no job que publica. Nunca `pull_request_target` com checkout do código do PR. As actions de terceiros ficam fixadas por **SHA de commit**, com Dependabot para as atualizar.
5. Builds debug usam a chave de debug, sempre. `debuggable` nunca é assinado com a chave de release.
6. Cópia de segurança offline do keystore em dois locais. Perder a chave obriga cada utilizador a desinstalar, e com isso perde as credenciais.
7. Planear a rotação com *signing certificate lineage* (APK Signature Scheme v3).

### SEC-07 — Major — OpenSSL 1.1.1w em fim de vida

**Evidência:**
- `chiaki-ng/cmake/OpenSSLExternalProject.cmake:35-37`: `openssl-1.1.1w.tar.gz` com `URL_HASH SHA256` (bom), ativado em `chiaki-ng/android/app/build.gradle:43`, ligado estaticamente (`chiaki-ng/lib/CMakeLists.txt:200-201`).
- O ramo 1.1.1 deixou de ter correções públicas em setembro de 2023 (facto público, não verificado nesta sessão).
- O OpenSSL é usado na criptografia do protocolo, e eventualmente no TLS do curl (não verificado).

**Cenário:** vulnerabilidades corrigidas só no 3.x, ou só no suporte pago do 1.1.1, ficam no APK para sempre.

**Recomendação:**
- Migrar para **OpenSSL 3.x LTS**, com `URL_HASH` e um mirror próprio. O URL do tarball 1.1.1w em `openssl.org/source/` pode deixar de existir, o que é um risco de disponibilidade do build.
- Isto também resolve o problema de licença (`docs/licenses.md` §3.3).
- Alternativa a avaliar: o backend mbedTLS do chiaki-lib. O atual (`chiaki-ng/CMakeLists.txt:143-146`, v2.28.0) também está em fim de vida; não verificado.

### SEC-08 — Major — Dependências nativas descarregadas sem hash

**Evidência:**
- `chiaki-ng/cmake/JsoncExternalProject.cmake:10-12` (json-c) e `chiaki-ng/cmake/MiniupnpcExternalProject.cmake:10-13` (miniupnpc): `FetchContent_Declare(URL …)` **sem `URL_HASH`**.
- Ativados em `chiaki-ng/android/app/build.gradle:44-45`.
- O OpenSSL tem hash (`OpenSSLExternalProject.cmake:37`). O mbedTLS está fixado por commit (`chiaki-ng/CMakeLists.txt:145`).

**Cenário:** A6. Um tarball de tag alterado (tag movida, comprometimento do repositório upstream ou do CDN) entra no APK assinado sem deteção.

**Recomendação:**
- Acrescentar `URL_HASH SHA256=…` a cada `FetchContent`/`ExternalProject`, ou trazer as fontes como submódulos pinados ou como *vendor* no repositório.
- Guardar os tarballs no arquivo de fonte da release (também é uma obrigação AGPL, `docs/licenses.md` §4.1).
- No OrbisLink TV isto obriga a um patch ao submódulo, ou a uma *toolchain* CMake própria que defina as dependências (decisão D3 / ADR-0001).

### SEC-09 — Minor — Gradle sem verificação de dependências

**Evidência:**
- Não existe `gradle/verification-metadata.xml` (pesquisa no chiaki-ng sem resultados).
- `chiaki-ng/android/gradle/wrapper/gradle-wrapper.properties:5`: `distributionUrl` sem `distributionSha256Sum`.
- Positivo: `chiaki-ng/android/settings.gradle:9-15` com `FAIL_ON_PROJECT_REPOS` e só `google()` e `mavenCentral()`.

**Recomendação (OrbisLink TV):**
- `./gradlew --write-verification-metadata sha256` (com assinaturas PGP onde as houver) e o ficheiro commitado.
- `distributionSha256Sum` no wrapper e validação do `gradle-wrapper.jar` no CI.
- Repositórios restritos como no chiaki-ng. Sem JitPack nem repositórios ad hoc.

### SEC-10 — Minor (Major se PSN/holepunch for ativado) — libcurl em snapshot de desenvolvimento

**Evidência:**
- `chiaki-ng/third-party/curl/include/curl/curlver.h:35`: `"8.11.0-DEV"`, commit `b1ef0e1` (2024-11-06).
- Ligado sempre (`chiaki-ng/lib/CMakeLists.txt:188`). Usado em `lib/src/remote/holepunch.c` e `lib/src/aia*.c`; `chiaki_aia_init` corre em `chiaki-ng/lib/src/common.c:108`.
- O miniupnpc (UPnP, abertura de portas no router) só é usado em `lib/src/remote/holepunch.c`.

**Cenário:** com Remote Play só na LAN, o código curl/UPnP fica no binário mas não é exercitado. Se o holepunch for ativado, um snapshot sem as correções de segurança posteriores fica exposto à Internet, e o UPnP abre portas no router.

**Recomendação:**
- PSN/holepunch fora da v1 (decisão D-S5).
- Se entrar: curl de uma release estável e atualizada, UPnP desligado por omissão, e a revisão de segurança refeita.

### SEC-11 — Minor — PIN

**Evidência:**
- PIN de registo (8 dígitos) em `RegistInfo` `Parcelable` (`…/chiaki/lib/Chiaki.kt:466-473`), passado por Intent (`…/chiaki/regist/RegistActivity.kt:132-135`). Não é persistido nem registado no log.
- OrbisLink: o PIN de login é guardado **em claro** em `settings.json` (`OrbisLink/src/orbislink/settings/settings_store.cpp:85,131`; campo descrito em `OrbisLink/src/orbislink/settings/settings_store.h:97-109`).
- Positivo: o OrbisLink só regista o *comprimento* do PIN (`OrbisLink/src/orbislink/stream/registration.cpp:206-207`).

**Recomendação (OrbisLink TV):**
- O PIN de registo existe só em memória durante o registo. Não vai para Intent, `SavedStateHandle`/`Bundle` nem disco, e é limpo do campo e do estado depois da tentativa.
- O PIN de login por omissão **não é lembrado**. Se o utilizador pedir, é guardado com os segredos de SEC-02.
- Nunca é registado no log; no máximo o comprimento, como no OrbisLink.

### SEC-12 — Minor — Chaves em extras de Intent

**Evidência:** `…/chiaki/main/MainActivity.kt:183-185`. `ConnectInfo` com `rpRegistKey`/`rpKey` é passado como extra a `StreamActivity`, que não é exportada (`AndroidManifest.xml:49-52`).

**Cenário:** os extras passam pelo `system_server` e ficam no registo da tarefa para recriar a Activity. O risco é baixo, mas é uma cópia desnecessária dos segredos fora do processo.

**Recomendação:** com a arquitetura de Activity única (`docs/architecture.md`), as chaves ficam no repositório em memória. A navegação passa só o id da consola.

### SEC-13 — Minor — Padrões do OrbisLink desktop a não portar

**Evidência e recomendação:**
- O ficheiro de credenciais `registered-consoles.json` em claro (`OrbisLink/src/orbislink/stream/credentials.cpp:167-193`) é escrito com `std::ofstream` e as permissões por omissão do `umask` (`OrbisLink/src/orbislink/common/util.cpp:286`), sem `0600`. Relevante para o desktop; no Android substituído por SEC-02.
- O instalador é descarregado para `QDir::tempPath()` com o nome vindo da API (`OrbisLink/src/orbislink/qt/app_controller.cpp:3828`). No Android: diretório privado e nome gerado pela app.
- O `CURLOPT_FOLLOWLOCATION` não restringe o protocolo do redirect (`OrbisLink/src/orbislink/net/http_client.cpp:178-179,264`; não há `CURLOPT_REDIR_PROTOCOLS_STR`). No Android, `cleartextTrafficPermitted="false"` bloqueia o redirect HTTPS→HTTP nas pilhas HTTP da plataforma (SEC-15).

### SEC-14 — Minor — Permissões

**Evidência (manifesto do chiaki-ng, `chiaki-ng/android/app/src/main/AndroidManifest.xml:12-15`):** `INTERNET`, `ACCESS_NETWORK_STATE`, `VIBRATE`, `HIGH_SAMPLING_RATE_SENSORS`. Não declara `RECORD_AUDIO`, `CHANGE_WIFI_MULTICAST_STATE`, `ACCESS_WIFI_STATE` nem `REQUEST_INSTALL_PACKAGES`.

**Recomendação:** ver a tabela da secção 4. `HIGH_SAMPLING_RATE_SENSORS` não tem justificação numa TV, porque se refere aos sensores do próprio dispositivo. Remover.

### SEC-15 — Nit — `network_security_config`

**Evidência:** não há `android:networkSecurityConfig` nem `usesCleartextTraffic` no manifesto (`AndroidManifest.xml:17-26`). Com `targetSdk 35` (`build.gradle:30`), o cleartext já está bloqueado por omissão nas pilhas HTTP da plataforma.

**Recomendação:** declarar um config explícito com `cleartextTrafficPermitted="false"` e só CAs do sistema, para não regredir.

Nota: este config **não** afeta os sockets nativos do chiaki-lib (TCP/UDP para a consola), por isso não parte o Remote Play.

### SEC-16 — Nit — Logs em Kotlin

**Evidência:**
- `…/chiaki/lib/Chiaki.kt:459`: `Log.i("Chiaki", "got hosts from native: $hostsList")` (IP, nickname, host id).
- `…/chiaki/common/SerializedSettings.kt:190`: `Log.i(... "would import: $settings")`. As chaves não aparecem porque `SerializedRegisteredHost` não é `data class` (`:29`). Um port descuidado que a transforme em `data class` passaria a registar as chaves.

**Recomendação:** sem `Log.i`/`Log.d` com objetos de domínio em release. Os `toString()` das classes com segredos devem ser explicitamente redigidos.

### SEC-17 — Nit (positivo) — Superfície exportada e cadeia de build

**Evidência:**
- Só a `MainActivity` é exportada (launcher, `AndroidManifest.xml:39-47`). As restantes Activities não têm `intent-filter` (`:49-71`).
- O FileProvider tem `exported="false"` (`:28-37`).
- Repositórios Gradle restritos (`chiaki-ng/android/settings.gradle:9-15`).
- O submódulo chiaki-ng está fixado por commit (`a9a2805`), e os submódulos aninhados também (`git submodule status`).

**Recomendação:**
- Manter: uma única Activity exportada (launcher + `LEANBACK_LAUNCHER`), sem deep links que iniciem registo, sessão ou instalação sem interação.
- Para garantir a disponibilidade, considerar um fork ou mirror do chiaki-ng sob a organização do projeto. Rever o diff a cada atualização do submódulo.

### SEC-18 — Nit (positivo) — Reutilizar os controlos do OrbisLink

**Evidência:**
- `OrbisLink/src/orbislink/stream/chiaki_log_bridge.cpp:81-112`: descarta as linhas de hexdump do chiaki porque "the dumps are registration replies and session requests, with the RP-Key and the registration key in them".
- `OrbisLink/src/orbislink/common/log.cpp:156-195`: redação por expressão regular (padrão em `:172`).
- `OrbisLink/src/orbislink/stream/credentials.h:11-16`: as credenciais ficam separadas das definições e fora dos diagnósticos.

**Recomendação:** portar estes três padrões para o JNI/Kotlin do OrbisLink TV, com testes. Notas:
- A redação por regex é uma rede de segurança, não o controlo principal. Se a expressão regular falhar, desliga-se e devolve o texto original (`log.cpp:162-164,175-182,190-193`).
- No OrbisLink TV, o filtro de hexdump e a não ativação de VERBOSE são o controlo primário.

---

## 4. Permissões mínimas recomendadas (OrbisLink TV)

| Permissão | Tipo | Precisa? | Justificação / condição |
|---|---|---|---|
| `INTERNET` | normal | **Sim** | Sockets do chiaki-lib e updater |
| `ACCESS_NETWORK_STATE` | normal | **Sim** | Detetar a rede / `ConnectivityManager`; o chiaki-ng já a tem (`AndroidManifest.xml:13`) |
| `ACCESS_WIFI_STATE` | normal | Só se necessário | Só para ler informação Wi-Fi (por exemplo o endereço de broadcast da interface). A descoberta do chiaki-ng usa `255.255.255.255` (`…/chiaki/discovery/DiscoveryManager.kt:86`; `SO_BROADCAST` em `chiaki-ng/lib/src/discovery.c:214`) e não precisa dela |
| `CHANGE_WIFI_MULTICAST_STATE` | normal | **Só se medido** | Só se, no hardware-alvo, as respostas de descoberta por broadcast forem filtradas sem `WifiManager.MulticastLock`. Ativar o lock só durante a descoberta. O chiaki-ng não a declara |
| `REQUEST_INSTALL_PACKAGES` | appop ("instalar apps desconhecidas") | **Sim** (updater) | Pedir o consentimento só quando o utilizador escolhe atualizar. Algumas boxes Android TV escondem esta definição: prever instruções |
| `RECORD_AUDIO` | runtime (perigosa) | **Só com microfone** | O chiaki-ng Android não a usa. Exige o encoder Opus (`docs/licenses.md` §2). Pedir no momento de uso, com explicação |
| `VIBRATE` | normal | A confirmar | Só se o rumble do comando passar pela API `Vibrator`/`VibratorManager` do `InputDevice` |
| `POST_NOTIFICATIONS` | runtime (API 33+) | Não, na v1 | Só se houver notificações de update |
| `HIGH_SAMPLING_RATE_SENSORS`, localização, Bluetooth, armazenamento externo, `FOREGROUND_SERVICE` | — | **Não** | Sem justificação para Remote Play em TV. Ler o SSID exigiria localização: não o fazer |

---

## 5. Requisitos de segurança derivados (para o backlog)

1. Segredos cifrados com uma chave do Keystore; `allowBackup=false` + `dataExtractionRules`; sem exportação (SEC-02, SEC-03).
2. Callback de log JNI com descarte de hexdump + redação + nível INFO em release, com teste unitário (SEC-01, SEC-04, SEC-18).
3. Updater: hash fail-closed, verificação de `packageName` + certificado fixado + `versionCode`, APK em armazenamento privado e `PackageInstaller` (SEC-05, mínimo).
4. CI: Environment protegido, assinatura num job separado, permissões mínimas, actions fixadas por SHA, verificação do certificado no fim (SEC-06).
5. OpenSSL 3.x; `URL_HASH` em todos os downloads de build; Gradle com `verification-metadata` (SEC-07 a SEC-09).
6. Permissões conforme a secção 4; `network_security_config` explícito (SEC-14, SEC-15).
7. Nota na UI e no README: o Remote Play assume uma rede local de confiança (secção 2).

## 6. Decisões para o utilizador

| # | Decisão | Recomendação |
|---|---|---|
| D-S1 | Armazenamento de credenciais: Keystore + AES-GCM (próprio) vs Tink vs Room em claro | **Keystore + AES-GCM** (ou Tink, se se aceitar a dependência) |
| D-S2 | Updater: só o mínimo (hash + certificado fixado) vs também um manifesto assinado com chave offline | **Mínimo no primeiro release; forte antes de abrir o Stable a terceiros** |
| D-S3 | Beta e Stable: mesmo `applicationId` e chave (Beta publicado com aprovação manual) vs `applicationId` `.beta` separado | **Mesmo id, com aprovação manual também no Beta**. A alternativa `.beta` isola as chaves, mas não permite passar de Beta para Stable sem reinstalar |
| D-S4 | Onde assinar: GitHub Environment com revisores vs máquina offline | **Environment com revisores** no início; offline quando houver utilizadores externos |
| D-S5 | PSN / holepunch / UPnP na v1 | **Fora** |
| D-S6 | Exportar/importar credenciais | **Não na v1** |

## 7. Positivos a preservar

- TLS verificado no cliente HTTP do OrbisLink (`http_client.cpp:180-183`).
- `.sha256` publicado no CI (`release.yml:609-615`).
- Download do 7-Zip verificado por SHA-256 (`OrbisLink/scripts/fetch-7zip.sh:31-34`).
- Filtro de hexdump e redação (SEC-18).
- PIN registado só pelo comprimento (`registration.cpp:206-207`).
- Superfície exportada mínima no chiaki-ng (SEC-17).
- Submódulos pinados por commit.

## 8. Relação com outros documentos

- `docs/licenses.md`: obrigações AGPL, OpenSSL e marcas.
- `docs/audit/updater.md` (agente C): comportamento funcional do updater e canais.
- `docs/audit/chiaki-ng.md` (agente B): integração do chiaki-lib e API JNI.
- `docs/architecture.md` §6: dados sensíveis (coerente com SEC-02).

## 9. Limitações e não verificado

- Sem análise dinâmica, fuzzing ou build. Os findings resultam de leitura de código.
- Não auditei a criptografia do protocolo (`rpcrypt.c`, `takion.c`, `ecdh.c`) nem o parsing de pacotes da rede (`takion.c`, `streamconnection.c`, `discovery.c`). Esse parsing é superfície de ataque A3 a correr em C no processo da app. **Recomenda-se uma revisão dedicada e fuzzing antes da v1.**
- Não verifiquei se o `rp_key`/`morning` circula em claro no protocolo.
- Não verifiquei o backend TLS nem o *CA store* do curl no Android, nem a lógica AIA (`chiaki-ng/lib/src/aia.c`, `aia_openssl.c`). Só é relevante com holepunch.
- Não verifiquei o estado atual de deprecação do `androidx.security:security-crypto` nem a disponibilidade de TEE/StrongBox na box-alvo (Xiaomi, modelo desconhecido; `docs/agent-progress.md`).
- Não verifiquei se a Auto Backup para a nuvem está ativa na box-alvo. A recomendação `allowBackup=false` vale em qualquer caso.
- Não analisei CVEs concretos das versões fixadas (OpenSSL 1.1.1w, curl 8.11.0-DEV, json-c 0.17, miniupnpc 2.2.8, Oboe 1.10.0): não havia acesso à rede.
