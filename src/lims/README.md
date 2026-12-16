# Bancada — Sistema de Gestão Laboratorial

Sistema de gestão para laboratório de análises agroindustriais (solo, foliar,
água, fertilizantes, corretivos, sementes…), com o módulo de **potenciometria
de pH** como núcleo da operação.

Montado em `/lab` dentro desta aplicação. O site institucional existente em `/`
continua intacto.

```
npm install
npm run dev     # a Bancada fica em http://localhost:8080/lab
```

---

## O módulo de pH

A leitura de pH não é um campo de formulário: é uma estação de bancada.

**`lib/ph.ts`** implementa a eletroquímica de verdade, e não uma aproximação:

- **Equação de Nernst** — slope teórico `S(T) = ln(10)·R·T/F`, que dá
  59,16 mV/pH a 25 °C e varia com a temperatura.
- **Tampões certificados** — valores de pH dos tampões 4,01 / 7,00 / 10,01 em
  função da temperatura (DIN 19266 / NIST), com interpolação linear.
- **Calibração multiponto** — regressão de mV sobre o pH real do tampão, com
  slope percentual, offset no ponto isopotencial, R² e os critérios de
  aceitação usuais (slope 95–105%, offset ±30 mV, R² ≥ 0,999).
- **Compensação de temperatura** — o slope é reescalado para a temperatura da
  amostra; depois o resultado é normalizado para 25 °C pelo coeficiente da
  matriz (suspensão de solo varia cerca de −0,006 pH/°C).
- **Detecção de estabilidade** — regressão da deriva na janela final do sinal;
  abaixo de 0,6 mV/min por 10 s a leitura é capturada sozinha.
- **Réplicas** — média, desvio padrão e RSD, com bloqueio acima de 2%.
- **Controle de qualidade** — regras de Westgard (1-3s, 2-2s, R-4s, 4-1s, 10x)
  sobre a série histórica do material de controle.
- **Interpretação agronômica** — CFSEMG para pH em água, Boletim 100 (IAC) para
  CaCl₂, índice SMP para acidez potencial e CONAMA 357/430 para água e efluente.

`lib/ph.test.ts` cobre tudo isso com 58 asserções numéricas:

```sh
npx tsx src/lims/lib/ph.test.ts
```

## Curva de calibração analítica

Potenciometria é a exceção: o pHmetro entrega o resultado quase pronto. O resto
do laboratório trabalha por comparação com padrões — o espectrofotômetro devolve
absorbância, o fotômetro de chama devolve intensidade, e é a **curva** que traduz
esse sinal em concentração.

`lib/curva.ts` implementa o ajuste e os limites do método:

- Regressão linear, com a opção de forçar pela origem quando o método garante
  sinal nulo em concentração zero.
- R² calculado sobre os resíduos do modelo efetivamente usado, para que o ajuste
  pela origem não ganhe um R² otimista.
- **Limite de detecção e de quantificação** derivados do desvio residual —
  3,3·s/a e 10·s/a (IUPAC/ICH).
- Descarte de ponto: o padrão mal preparado sai do ajuste e **fica no registro**.
- Situação do resultado: abaixo do LD, entre LD e LQ (o laudo diz "< LQ", não um
  número), quantificável, ou acima do maior padrão — aí é diluir e repetir.

Coberto por 34 asserções:

```sh
npx tsx src/lims/lib/curva.test.ts
```

## Recomendação de calagem e adubação

O laudo diz o que o solo tem. O cliente mandou a amostra para saber o que
fazer com ele, e é esse anexo que responde.

`lib/recomendacao.ts` implementa os três métodos que convivem no Brasil,
porque respondem a solos diferentes e um laboratório que atende mais de um
estado usa mais de um:

- **Saturação por bases** — `NC = T·(V₂−V₁)/100`. CFSEMG (MG) e Boletim 100 (SP).
- **Neutralização do alumínio** — `NC = Y·Al³⁺ + [X − (Ca+Mg)]`. Cerrado, onde a
  CTC é baixa e o método da saturação subestima a dose.
- **Curva SMP** — dose lida numa tabela, interpolada entre pontos. RS e SC.

Sobre os três vêm dois ajustes: o **PRNT** do corretivo que o cliente compra
(a tabela publica para 100% teórico) e a **profundidade de incorporação**
(corrigir 30 cm exige metade mais que corrigir 20).

Também sai **gessagem** pelo critério do CFSEMG — `NG = 50·argila(%)`, quando
há impedimento ao enraizamento em subsuperfície — e **adubação de
manutenção**: P₂O₅ e K₂O pela classe de teor no solo, escalados pela
produtividade esperada do talhão. O **nitrogênio não sai da análise**: nenhum
extrator mede N disponível de forma útil, porque ele mineraliza ao longo da
estação, então vem da cultura.

Nada disso é constante de código. Tabela, método, alvo por cultura e as
escadas de dose são cadastro (`/lab/cadastros` → Recomendação), porque a mesma
amostra recomendada pelo CFSEMG e pelo Boletim 100 dá duas doses e as duas
estão certas na sua região. O anexo cita qual tabela usou.

Dado ausente nunca vira dose zero: zero recomenda **não comprar calcário**, e
isso não pode sair de um CTC que ninguém mediu. Falta de dado produz "faltou
para calcular: CTC a pH 7,0" — e uma amostra de que nada se pode calcular não
ganha folha de anexo.

> O anexo sai em folha própria, com campo de assinatura separado.
> Recomendação é ato privativo de engenheiro agrônomo (CREA); o laudo é ensaio,
> assinado pelo RT do laboratório. Imprimir os dois sob a mesma assinatura
> faria o laboratório prescrever sem habilitação.

Coberto por 62 asserções:

```sh
npx vitest run src/lims/lib/recomendacao.test.ts
```

## Qualidade analítica

Duas perguntas diferentes, e por isso duas abas em `/lab/qualidade`:

**Controle interno** responde *a bancada está estável?* — carta de
Levey-Jennings sobre o material de referência, com as regras de Westgard.
Já existia, mas morava dentro do módulo de pH, como se fosse assunto de
eletrodo. É de todo ensaio.

**Proficiência** responde *a bancada está certa?* Só o programa
interlaboratorial responde isso, porque o valor verdadeiro vem de fora. Um
laboratório pode repetir o mesmo erro com desvio padrão exemplar durante
anos, e a carta de Levey-Jennings fica impecável o tempo todo. A ISO/IEC
17025 (7.7.2) exige participação — PAQLF (Embrapa), IAC e congêneres.

`lib/interlaboratorial.ts` implementa a leitura do resultado pela ISO 13528
/ ISO/IEC 17043:

- **z** = (x − X)/σ, classificado em ≤ 2 satisfatório, 2 a 3 questionável,
  ≥ 3 insatisfatório. Não é o erro: é o erro em unidades do desvio padrão
  que o programa considera aceitável para aquele ensaio, e por isso 0,3
  mg/dm³ pode ser excelente num ensaio e reprovação em outro.
- **z'** = (x − X)/√(σ² + u_X²), quando a incerteza do valor designado não é
  desprezível. Sem ele, programa com poucos participantes reprova
  laboratório por imprecisão da própria rodada.
- **En** = (x − X)/√(U_lab² + U_X²), o único escore que avalia a incerteza
  que o laboratório declara. O limite do En é 1, não 2.
- **Tendência** — três rodadas seguidas do mesmo lado, com z médio acima de
  1 σ, é viés do método, não dispersão. É o que a rodada isolada não mostra
  e o controle interno nunca mostra.

Os escores não são gravados: saem da conta toda vez. O organizador reemite
relatório, e um z gravado continuaria afirmando o que a própria conta já
não confirma.

Coberto por 28 asserções:

```sh
npx vitest run src/lims/lib/interlaboratorial.test.ts
```

## Importação — o caminho principal de entrada

Amostras e resultados chegam em planilha, não digitados um a um. `lib/importacao.ts`
cuida do que precisa estar certo antes de qualquer tela ver o dado:

- **Separador detectado por consistência**, não por contagem: um endereço com
  vírgulas não faz a vírgula vencer num arquivo separado por ponto-e-vírgula.
- **Decimal conforme o separador** — com `;` ou tabulação a vírgula é decimal;
  com `,` só o ponto pode ser. `1.234,56` e `1,234.56` caem no mesmo número.
- **Cabeçalho** reconhecido pelo contraste texto/número e, quando a planilha é
  toda textual (o caso de uma relação de amostras), pela unicidade dos rótulos.
- Aspas escapadas, separador e quebra de linha dentro do campo, BOM e CRLF.
- **Mapeamento de coluna sugerido** por sinônimo do título, e confirmado na tela.
  Palpite, não decisão.

Coberto por 44 asserções:

```sh
npx tsx src/lims/lib/importacao.test.ts
```

A tela fica em `/lab/importacao`, com dois fluxos — amostras e resultados — e a
mesma sequência: colar ou subir, conferir colunas, revisar linha a linha, gravar.
Linha com erro não entra; linha com ressalva entra só na parte aproveitável.
Colar direto do Excel funciona: o Ctrl+C da planilha produz TSV.

> Planilha `.xlsx` ainda não é lida direto — exige uma dependência nova. Por ora
> o caminho é salvar como CSV ou colar as células.

### Aquisição do sinal — `lib/serial.ts`

A leitura ao vivo do pHmetro continua disponível e é o caminho mais rastreável,
mas é o secundário: a operação entra por importação.

Três caminhos, intercambiáveis pela mesma interface `FontePh`:

| Modo | Como funciona |
|---|---|
| **Instrumento** | pHmetro físico pela **Web Serial API** (USB/RS-232). Parsers para Mettler Toledo, Hanna, Digimed, Tecnal e ASCII genérico. Exige Chrome ou Edge em HTTPS. |
| **Bancada virtual** | Simulador que reproduz a resposta do eletrodo de vidro: aproximação exponencial do equilíbrio com ruído e deriva. Serve para treino e demonstração. |
| **Importação** | Lê o CSV/TSV exportado pelo instrumento e concilia cada linha com um ensaio pendente pelo protocolo ou pela identificação de campo. |

---

## Módulos

| Rota | O que faz |
|---|---|
| `/lab` | Painel: fluxo de amostras, acidez do solo, produtividade da bancada, estado dos pHmetros |
| `/lab/recepcao` | Protocolo de lotes, conferência de conformidade, abertura automática dos ensaios |
| `/lab/importacao` | **Importação de amostras e resultados** a partir de planilha |
| `/lab/amostras` | Acervo, ficha completa com curva de estabilização e interpretação agronômica |
| `/lab/ph` | **Bancada, calibração, controle de qualidade e importação** |
| `/lab/resultados` | **Lançamento em grade** — filtra a corrida e digita por coluna |
| `/lab/ensaios` | Lista de trabalho, revisão técnica e aprovação em lote |
| `/lab/qualidade` | **Controle interno** (Levey-Jennings, Westgard) e **proficiência** interlaboratorial |
| `/lab/cadastros` | Tipo de Análise, Elemento, Metodologia, **Curva**, **Legenda**, **Fórmula**, **Recomendação**, Bandeja, Profundidade, Cultura, Convênio, Desconto, Observação Fixa, Modelo do Laudo |
| `/lab/laudos` | Compilação dos resultados, assinatura do RT e código de verificação |
| `/lab/crm` | **Clientes** — cadastro de quem manda amostra; primeiro passo antes da recepção |
| `/lab/estoque` | Reagentes e padrões, lotes com validade, produtos controlados |
| `/lab/equipamentos` | Parque instalado, estado metrológico, desgaste do eletrodo, manutenção |
| `/lab/usuarios` | Usuários e matriz de permissões por módulo × ação |
| `/lab/auditoria` | Trilha de auditoria com exportação em CSV |
| `/lab/configuracoes` | Unidade, catálogo de ensaios, critérios metrológicos, aparência |
| `/lab/duvidas` | **Perguntas frequentes**, pública: abre sem login e sem a demonstração. É o link que vai ao laboratório (`/duvidas` no build próprio) |

---

## Assistente de uso

O botão **Ajuda**, no canto inferior direito de toda tela, abre uma conversa sobre
como usar o sistema. A pergunta vai para `api/assistente.ts`, uma função no
servidor do Vercel que consulta o Claude (`claude-opus-5-5`) e devolve a resposta
em streaming. Junto com a pergunta vão a tela aberta, o papel de quem pergunta, os
menus que esse papel enxerga e se os dados estão sendo gravados, para a resposta
caber na situação real.

O conhecimento do assistente é `src/lims/assistente/guia.ts`: o sistema descrito
tela por tela, com os nomes de menu e de botão que aparecem na interface. **Ao
mudar uma tela, mude o guia** — um assistente que manda clicar num botão que não
existe é pior que nenhum.

- A chave da API fica só no servidor, na variável `ANTHROPIC_API_KEY` do projeto
  no Vercel. Nunca vai para o navegador.
- Sem a chave, ou com o serviço fora do ar, o widget responde pelo próprio guia,
  procurando o trecho que casa com a pergunta, e diz que está fazendo isso.
- O contexto que vem do navegador entra nas instruções do modelo só depois de
  conferido contra listas fechadas: tela, papel e menus são nomes conhecidos,
  contagens são números. Texto livre não passa.
- O widget não aparece na impressão do laudo.

## Fora do escopo por enquanto

O laboratório pediu foco na parte do analista e deixou o financeiro para
depois. **Financeiro**, **Fiscal** e a parte comercial do CRM (funil e
propostas) continuam no código, testados, mas não aparecem: nem no menu, nem
por endereço digitado (que volta ao Painel), nem como indicador no Painel. O
papel Financeiro também deixa de ser oferecido ao cadastrar alguém.

A decisão mora num arquivo só, `src/lims/escopo.ts`. Voltar com um módulo é
tirar o nome dele de lá.

## Permissões

O modelo é `papel → conjunto de permissões "modulo:acao"`, com 14 módulos e 6
ações. Sete papéis de fábrica: Administrador, Responsável Técnico, Analista de
bancada, Recepção, Comercial, Financeiro e Portal do cliente.

Uma regra não depende da matriz e **não pode ser desligada por permissão**:
quem leu um ensaio não pode aprová-lo. A segregação de funções exigida pela
ISO/IEC 17025 (7.8.1) é verificada na interface, numa *constraint* de tabela e
num gatilho do banco.

O menu do topo permite **operar como** qualquer usuário, para ver o sistema
pelos olhos de cada papel — módulos sem permissão somem da barra lateral e a
rota é bloqueada.

---

## Dados

O sistema sobe **vazio**, como um laboratório o recebe.

`data/catalogo.ts` é o que acompanha a instalação: 16 grupos de análise, 103
elementos com método, unidade e LQ, 20 pacotes, 69 faixas de interpretação
(CFSEMG, Boletim 100, CEPLAC), 8 fórmulas de calculados, modelos de laudo,
famílias de equipamento e as 4 tabelas de recomendação. São normas publicadas e
convenções do setor, todas editáveis nos Cadastros — sem elas prontas, o
primeiro dia de uso seria cadastrar trezentos registros antes de lançar um
resultado.

Não há cliente, amostra, laudo, equipamento, título nem movimento de estoque.
Uma instalação que nasce com movimento inventado convida alguém a emitir
documento a partir de dado que ninguém mediu.

`data/demonstracao.ts` é um laboratório fictício completo — cerca de 120 lotes,
990 amostras, 2.900 ensaios, 1.100 leituras de pH, laudos, equipamentos,
estoque e seis rodadas de proficiência — gerado por um PRNG determinístico: a
mesma semente produz sempre o mesmo laboratório, o que torna telas e gráficos
reprodutíveis e deixa os testes de contrato afirmarem coisas verificáveis.

Ela **não carrega sozinha**. Três portas, em ordem de precedência:

| Porta | Para quem |
|---|---|
| `?demo=0` / `?demo=1` no endereço | mandar o link já no estado que se quer mostrar |
| Botão em **Configurações → Dados** | quem está com o sistema aberto |
| `VITE_BANCADA_DEMO=1` | quem publica, define o padrão |

O endereço também grava a escolha, senão ela se perderia no primeiro clique do
menu — que troca de rota e descarta a busca. O carregamento é `import()` dinâmico,
então o gerador fica num pedaço separado do pacote (37 kB) e uma instalação que
nunca pede demonstração não chega a baixá-lo. Quando está carregada, a barra do
topo diz **Dados de demonstração** em toda tela — massa fictícia não pode passar
por laudo real.

O estado vive **em memória**. Os traces de estabilização somam alguns megabytes
e não caberiam com folga no `localStorage`; só tema, operador ativo e a escolha
da demonstração são persistidos.

### Ligar no Supabase

O esquema de produção já está escrito e testado:

- `supabase/migrations/` — 51 tabelas `lab_*` com RLS, gatilhos de integridade
  do processo e os papéis de fábrica, em dez migrações.
- `supabase/tests/bancada_rls.test.sql` — 14 testes contra um Postgres de
  verdade (ver `supabase/tests/README.md`).

As funções de `data/store.tsx` (`useAcoes`) já têm a assinatura que terão
quando chamarem o Supabase, então a troca da fonte não altera as telas.

O banco não confia na interface: a calibração vencida bloqueia a leitura, o pH
fora de 0–14 é recusado, a saída maior que o saldo é recusada e a transição de
status gera auditoria automática — tudo no servidor.

---

## Design

Tema duplo. **Painel de instrumento** (escuro, grafite, para bancada com pouca
luz) e **caderno de bancada** (claro, papel quente). Tipografia: Instrument
Serif nos títulos, IBM Plex Sans na interface, IBM Plex Mono em todo número.

A escala de pH é a linguagem cromática do sistema: a rampa do indicador
universal (`--ph-0` a `--ph-14`) é a mesma no chip do resultado, na régua da
amostra, no mostrador da bancada e no histograma do painel. Um valor de pH tem
sempre a mesma cor em todo o sistema.

> **Nota sobre JSX genérico:** não escreva `<Tabela<Amostra> …>`. O
> transformador de desenvolvimento do Lovable injeta atributos nas tags e não
> consegue analisar argumentos de tipo explícitos em JSX — o `npm run build`
> passa e o `npm run dev` quebra. `Tabela` e `Segmentos` usam `NoInfer` para
> que o tipo seja inferido de `dados`/`opcoes` sem anotação.
