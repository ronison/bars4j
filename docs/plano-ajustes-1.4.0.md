# Plano de ajustes — Bars4J 1.4.0

Origem: avaliação da versão 1.3.0 (commit `34dd6bc`). Cada código gerado foi conferido com um decodificador independente (zxing-cpp 2.x).
Objetivo: resolver os problemas encontrados sem quebrar a API pública. A versão alvo é **1.4.0**: há funcionalidade nova, mas nada muda de forma incompatível.

## Resumo

| # | Item | Prioridade | Tipo | Esforço |
|---|------|-----------|------|---------|
| 1 | ECI do QR Code grava `0000` em vez de `0111` | **Alta** | Bug | P |
| 2 | Charset e nível de correção do QR não estão na API pública | Alta | Feature | P |
| 3 | Interleaved 2 of 5 sem opção para desligar o dígito verificador (impede o boleto) | **Alta** | Feature | M |
| 4 | `barWidth`/`barHeight` ignorados nos formatos lineares | Média | Feature | M |
| 5 | Validações frouxas (QR com texto vazio; I2of5 com verificador implícito) | Média | Bug | P |
| 6 | Codabar não aceita os caracteres de início e fim A/B/C/D | Baixa | Bug | P |
| 7 | README e AGENTS.md citam `io.github.ronison:bars4j:1.0.1`, que não existe | Baixa | Docs | P |
| 8 | Paridade com o port Node (`@bars4j/core`) | Média | Paridade | M |

P = até meio dia · M = 1 a 2 dias

---

## 1. Bug: indicador de modo ECI no QR Code

**Problema.** Em `QRCodeEncoder.encode`, o segmento ECI começa com `stream.append(0, 4)`. Pela ISO/IEC 18004, `0000` é o **terminador** e o indicador de ECI é `0111`. Por isso, todo QR gerado com charset diferente de ISO-8859-1 sai ilegível, mesmo com texto só em ASCII.

**Reprodução (1.3.0):**
```java
new QRCodeEncoder(QrEccLevel.M, StandardCharsets.UTF_8, null).encode("hello world 12345");
// → o zxing-cpp não decodifica
```

**Correção.**
- `src/main/java/org/bars4j/encode/matrix/QRCodeEncoder.java`: trocar `stream.append(0, 4)` por `stream.append(0b0111, 4)`.
- Ver se `chooseVersion` conta os 12 bits do ECI (4 do modo + 8 da designação) no cálculo de capacidade. Se não contar, um texto no limite da versão pode estourar.
- Designações ECI maiores que 127 precisam de 2 ou 3 bytes (§7.4.2.2). Hoje só existem UTF-8 (26) e UTF-16BE (25), mas convém validar ou lançar exceção acima de 127.

**Testes** (`QRCodeCrossValidationTest`, já usa ZXing):
- Round-trip com UTF-8 para `"hello"`, `"Ação São João"`, `"– € ✓"` e um texto que ocupe exatamente a capacidade de uma versão.
- Teste dourado com o bitstream esperado do cabeçalho: `0111 00011010` para UTF-8.

---

## 2. Charset e ECC do QR na API pública

**Problema.** O formato `QRCODE` usa sempre ECC M e ISO-8859-1. Um caractere fora do Latin-1 vira `?` sem aviso, porque `String.getBytes` faz a substituição em silêncio. Para mudar isso hoje é preciso usar `encode.matrix`, que o `module-info` não exporta.

**Proposta** (sem quebrar a API):
- Criar o record `org.bars4j.render.MatrixOptions(QrEccLevel ecc, Charset charset)` ou métodos específicos em `BarcodeGenerator`:
  ```java
  BarcodeGenerator.of("QRCODE").withCharset(StandardCharsets.UTF_8).withEcc(EccLevel.H)
  ```
  `withCharset` também vale para AZTEC, que já entende ECI. DATAMATRIX e PDF417 lançam `UnsupportedOperationException` até ganharem ECI.
- Mover ou expor `QrEccLevel` num pacote exportado (`org.bars4j.encode.api` ou um novo `org.bars4j.option`).
- **Escolha automática do charset:** se o texto não couber em ISO-8859-1 (`CharsetEncoder.canEncode`), usar UTF-8 com ECI. Assim nada se perde em silêncio. Se o usuário fixar ISO-8859-1 explicitamente e o texto não couber, lançar `UnsupportedTextException`.

**Testes:** sem `withCharset`, `"– €"` agora decodifica como o original; `withEcc(H)` gera uma versão maior que M para o mesmo texto.

**Depende do item 1.**

---

## 3. Interleaved 2 of 5 sem dígito verificador (boleto / FEBRABAN)

**Problema.** `INTERLEAVED2OF5` está registrado com `checkDigit=true` e não há como desligar. O código de barras do boleto tem **44 dígitos, sem verificador de I2of5**: o DV geral fica dentro do próprio número, na posição 5. O resultado hoje é `Invalid text length (45)`.

Comportamento atual de `LinearBarcodeFormat.resolve`: o verificador é acrescentado sempre, a menos que o comprimento seja igual a `completeLength()`. No I2of5, que tem comprimento variável, isso nunca acontece.

**Proposta:**
- Adicionar `boolean checkDigit` ao `RenderSpec`, ou criar `LinearOptions` público com o método `BarcodeGenerator.withCheckDigit(boolean)`. Valerá para os formatos de verificador opcional: I2of5, Standard/IATA/Matrix/Datalogic 2of5, Code 39, Code 11, MSI.
  EAN, UPC e ITF-14 continuam com verificador obrigatório. Neles, `withCheckDigit(false)` lança `IllegalArgumentException`.
- Registrar um formato pronto **`BOLETO`** (alias `FEBRABAN`) com estas características:
  - I2of5 sem verificador, exatamente 44 dígitos numéricos;
  - narrow/wide 1:3, altura 13 mm, X ≈ 0,25–0,43 mm;
  - validação opcional do DV geral por módulo 11 (posição 5), com mensagem clara;
  - sem texto legível (HRI), porque a linha digitável é impressa à parte.
- Tornar públicos os construtores de `FormatSpec`. Hoje `BarcodeRegistry.linear`/`matrix` são package-private, e quem precisa registrar um formato próprio fica sem saída.

**Testes:**
- `BOLETO` com um código real de 44 dígitos: decodifica igual, com tipo ITF.
- 43 ou 45 dígitos e DV inválido: `InvalidSymbolException`.
- `withCheckDigit(false)` em `INTERLEAVED2OF5` com `"1234"`: decodifica `"1234"`.

---

## 4. Dimensões nos formatos lineares

**Problema.** Nos formatos lineares, `RenderSpec.barWidth`, `barHeight` e `wideRatio` são ignorados. Fica valendo a geometria registrada, e `toImage` gera 1 px por módulo (o EAN-13 sai com 116 px de largura). Para imprimir em etiqueta, o usuário tem que ampliar a imagem por conta própria.

**Proposta:**
- Fazer valer `barWidth` (px por módulo estreito), `barHeight` e `wideRatio` quando forem informados. O padrão continua sendo a geometria registrada, para não mudar a saída de quem já usa.
  - Opção: valor `0` ou `RenderSpec.DEFAULT` significa "usar o do formato".
- Adicionar o atalho `withResolution(int dpi, double xDimensionMm)`, que calcula px por módulo arredondando para inteiro, sem anti-aliasing.
- Documentar que `ImageUtil.encode` grava os metadados de DPI, ou expor isso em `BarcodeGenerator.toPng(text, dpi)`.

**Testes:** com `barWidth=3`, a largura da imagem é 3× o padrão e a decodificação continua correta; os testes dourados de SVG atuais seguem iguais (o padrão não muda).

---

## 5. Validações

| Caso | Hoje | Esperado |
|------|------|----------|
| `QRCODE` com `""` | gera um símbolo vazio | `InvalidSymbolException` (manter a permissão só se houver motivo e documentar) |
| `INTERLEAVED2OF5` com `"123"` | aceito: com o verificador fica com 4 dígitos | continua válido, mas a mensagem para comprimento ímpar com verificador desligado precisa ser clara (ver item 3) |
| Entrada com espaços nas pontas | — | definir: `trim()` ou rejeitar, de forma consistente |

Acrescentar os casos em `LinearBoundaryTest` e `MatrixBoundaryTest`.

---

## 6. Codabar com início e fim

**Problema.** `"A40156B"` é rejeitado com "not suported chars (A)". No Codabar, A, B, C e D são os caracteres de início e fim.

**Proposta:** se o primeiro e o último caractere estiverem em `[ABCD]` (ignorando maiúsculas e minúsculas), usá-los como início e fim. Se não, manter o padrão atual (A…B). Corrigir também a grafia "suported/unsuported" nas mensagens de todos os encoders: `grep -rn "suported" src/`.

**Testes:** `"A40156B"`, `"C123D"` e `"40156"` decodificam corretamente; `"A40B56B"` (letra no meio) é rejeitado.

---

## 7. Documentação

- README e AGENTS.md: trocar `1.0.1` pela versão atual. Melhor ainda, usar uma variável de release ou um badge do Maven Central (`maven-central/v/io.github.ronison/bars4j`).
- Documentar no AGENTS.md:
  - charset padrão do QR e como usar UTF-8 (item 2);
  - o formato `BOLETO` e `withCheckDigit` (item 3);
  - controle de dimensões e DPI (item 4).
- Atualizar a tabela de formatos com a coluna "verificador opcional".
- Abrir `CHANGELOG.md` com a entrada da 1.4.0.

---

## 8. Paridade com o port Node

O `node/src/encode/matrix/qr-code-encoder.ts` não tem ECI hoje, então o bug 1 não existe lá. Mesmo assim, as funcionalidades novas precisam ser replicadas:

- [ ] `withCharset` / `withEcc` (QR com ECI correto desde o início)
- [ ] `withCheckDigit` e o formato `BOLETO`
- [ ] Controle de dimensões dos lineares
- [ ] Validações e Codabar
- [ ] Bump de `@bars4j/core` acompanhando a versão Java

Reutilizar os vetores de teste: guardar os casos em `src/test/resources/vectors/*.json` e ler o mesmo arquivo nas duas suítes.

---

## Ordem de execução sugerida

1. **PR 1 — fix(qr): indicador ECI** (item 1). Pequeno e isolado; pode sair num patch **1.3.1**.
2. **PR 2 — feat: `withCheckDigit` + formato `BOLETO` + `FormatSpec` público** (itens 3 e 5).
3. **PR 3 — feat(qr): charset e ECC na API pública** (item 2).
4. **PR 4 — feat(linear): dimensões e DPI** (item 4).
5. **PR 5 — fix(codabar) + mensagens + docs** (itens 6 e 7).
6. **PR 6 — port Node** (item 8), seguido da release **1.4.0** nos dois ecossistemas.

## Critérios de aceite da release

- `mvn verify` passa, incluindo o `PerformanceIT` sem regressão acima de 10% no p50.
- Todos os casos novos fazem round-trip com ZXing (Java) e com zxing-cpp (verificação manual ou CI).
- Os testes dourados de SVG e HTML existentes continuam iguais (prova de compatibilidade).
- Quality gate do SonarCloud verde.
- README, AGENTS.md e CHANGELOG atualizados.
