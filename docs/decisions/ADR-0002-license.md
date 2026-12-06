# ADR-0002 — Licença do OrbisLink TV: AGPL-3.0-or-later

- Estado: **Aceite** pelo utilizador em 2026-12-06 (AGPL-3.0-or-later)
- Data: 2026-12-06
- Evidência: `docs/licenses.md` (Agente E); `chiaki-ng/COPYING:1-2, 663-672` (verificado pelo lead)

## Contexto

- O chiaki-lib é `AGPL-3.0-only`, com uma permissão adicional (§7) para ligar ao OpenSSL. A etiqueta SPDX é `LicenseRef-AGPL-3.0-only-OpenSSL`.
- O OrbisLink é AGPL-3.0-or-later.
- O APK do OrbisLink TV junta o chiaki-lib, numa `.so` JNI, e o código Kotlin no mesmo processo. Isso faz dele uma obra combinada.
- O repositório `NosferatuZodd7/OrbisLinkTV` é **privado** e não tem licença.

## Decisão (proposta)

1. O código próprio do OrbisLink TV fica sob **AGPL-3.0-or-later**, a mesma do OrbisLink. Inclui a mesma permissão adicional de ligar ao OpenSSL, enquanto se usar OpenSSL 1.1.1.
2. Cada release publica o código-fonte correspondente completo: um arquivo com os submódulos e as fontes nativas que o CMake usaria. O zip automático do GitHub não chega.
3. A app tem um ecrã "Acerca/Licenças" navegável por D-pad, com:
   - copyright;
   - aviso de ausência de garantia;
   - o texto da AGPL;
   - os avisos das dependências (Apache-2.0 do AndroidX e do Oboe, etc.);
   - o link para o código-fonte.
4. Nem o nome, nem o ícone, nem o `applicationId` usam marcas da Sony ("PlayStation", "PS5", "DualSense", "Remote Play"). Fica apenas uma nota de compatibilidade e de marcas.
5. **Nenhum APK é dado a terceiros** enquanto o código-fonte não estiver publicamente acessível (decisão D2 de `docs/audit.md`).

## Consequências

- (+) A licença fica compatível com o chiaki-ng e o OrbisLink. Pode partilhar-se código com o desktop.
- (−) Não há distribuição de código fechado. O repositório (ou um espelho do código-fonte) tem de ser público antes do primeiro APK.
- (−) Migrar para OpenSSL 3.x (Apache-2.0) remove a necessidade da exceção. Com o ADR-0001 não é preciso fazer patch ao submódulo, porque é o nosso CMake que escolhe a OpenSSL.

> Nota: isto é análise de engenharia e não aconselhamento jurídico.
