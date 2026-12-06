# ADR-0003 — Updater e contrato de releases

- Estado: **Proposto**. Só o ponto 2 (repo público) foi decidido pelo utilizador, em 2026-12-06. O resto aguarda aprovação antes do Sprint 4
- Data: 2026-12-06
- Evidência: `docs/audit/updater.md` (Agente C), `docs/testing.md` §3, metadados do GitHub lidos pelo lead

## Contexto

O updater desktop do OrbisLink funciona assim:

- Fica em `src/orbislink/update/` e `qt/app_controller.cpp:3729-3922`.
- Consulta `GET api.github.com/repos/{repo}/releases?per_page=20` sem autenticação.
- Tem dois canais, Stable e Testing. A tag `vX.Y.Z-dev.N` é publicada em cada push para `beta`.
- Compara as versões por semver e verifica o SHA-256.

Há duas lacunas confirmadas pelo lead:

- **Fail-open.** Sem hash publicado, o updater instala na mesma (`app_controller.cpp:3897-3903`, só fica um aviso no log).
- **Autenticidade.** Fora do TLS, a autenticidade não é verificada: o hash vem da mesma release que o binário.

Há ainda um facto novo:

- **O repositório `NosferatuZodd7/OrbisLinkTV` era privado durante a auditoria** (público desde 2026-12-06). A API de releases devolve 404 a pedidos anónimos e os assets não se descarregam sem token. Meter um token no APK é inaceitável, porque o token fica exposto a quem tiver o APK.

## Decisão (proposta)

1. **Mesmo modelo de canais e versões que o desktop:**
   - `stable` corresponde a `vX.Y.Z`.
   - `beta` corresponde a `vX.Y.Z-dev.N`, com N igual ao número da execução do CI e um push por branch `beta`.
   - Comparação semver. Nunca há downgrade.
2. **As releases do TV ficam no repositório `OrbisLinkTV`, que é público desde 2026-12-06** (opção (a), escolhida pelo utilizador), e nunca no repo do OrbisLink desktop. O updater desktop oferece qualquer release do seu repo, mesmo sem asset (`update_checker.cpp:78-141`). Opções consideradas:
   - **(a)** Tornar o `OrbisLinkTV` público. É coerente com a AGPL e dá Actions ilimitadas.
   - **(b)** Manter o código privado e publicar só os APKs num repo público `OrbisLinkTV-releases`. A AGPL continua a obrigar a disponibilizar o código-fonte a quem recebe o APK (ver ADR-0002).
3. **Verificação fail-closed.** O APK só é instalado se todas estas condições se verificarem:
   - O SHA-256 existe, vem do manifesto ou do `.sha256`, e coincide.
   - O tamanho coincide.
   - O `packageName` é igual ao da app instalada.
   - O conjunto de certificados de assinatura é igual ao da app instalada.
   - O `versionCode` é maior do que o da app instalada.
4. A instalação é feita com `PackageInstaller.Session`. A app escreve os bytes que verificou, o que fecha o TOCTOU, e pede sempre a confirmação do utilizador. Não há instalação silenciosa.
5. **`versionCode = MAJOR·10^8 + MINOR·10^6 + PATCH·10^4 + S`**, com `S = 9999` para estáveis e `S = N` para `-dev.N` (`N ≤ 9998`, `MAJOR ≤ 20`).
6. **O CI publica primeiro como draft.** Carrega o APK, o `.sha256` e o `update-manifest.json`, e confirma o certificado com `apksigner`. Só depois publica a release. `contents: write` fica limitado ao job de publicação.
7. Stable e Beta são assinados com a **mesma** chave de release. As builds debug desligam o updater.
8. O repositório de updates é fixo no `BuildConfig`. Não é editável na UI.

## Consequências

- (+) Fecha as lacunas do desktop (fail-open, corrida na publicação, TOCTOU, repo editável) sem infraestrutura de assinatura extra. O certificado do APK é a âncora de confiança e o próprio Android a aplica.
- (−) Se a chave de release se perder, deixa de haver atualizações para os utilizadores existentes, que têm de reinstalar. O backup da keystore é uma responsabilidade do utilizador e fica fora do repositório.
- (−) A opção (b) obriga a manter dois repos e a garantir que o código-fonte correspondente a cada APK está disponível.
