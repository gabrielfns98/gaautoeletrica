/* ============================================================
   Vídeo completo — captura das telas

   O vídeo longo (completa.html) acompanha quatro amostras de solo do
   balcão ao laudo, etapa por etapa, nas telas reais do sistema. Esta
   captura faz esse caminho num navegador limpo, com a demonstração,
   e fotografa cada momento: a tela antes do clique, a tela depois, e
   as sequências que o vídeo passa como se alguém digitasse (a busca
   do cliente e a grade de lançamento).

   Uso (com o sistema rodando: npx vite --config vite.bancada.config.ts --port 8090,
   com VITE_BANCADA_DEMO=1):
     node marketing/motion/capturar-completa.mjs [http://127.0.0.1:8090]

   Saída em marketing/motion/assets/completa/ (fora do repositório):
   PNGs, as sequências em subpastas e manifesto.js com o tamanho de
   cada imagem e as caixas (pixels CSS) que a câmera do vídeo usa.
   ============================================================ */

import { mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const aqui = dirname(fileURLToPath(import.meta.url));
const SAIDA = resolve(aqui, 'assets/completa');
const BASE = (process.argv[2] ?? 'http://127.0.0.1:8090').replace(/\/$/, '');
const PW = process.env.PLAYWRIGHT_PATH ?? '/opt/node-tools/node_modules/playwright/index.js';
const { default: playwright } = await import(PW);

const LARGURA = 1280;
const ALTURA = 800;

rmSync(SAIDA, { recursive: true, force: true });
mkdirSync(SAIDA, { recursive: true });

const navegador = await playwright.chromium.launch();
const contexto = await navegador.newContext({
  viewport: { width: LARGURA, height: ALTURA },
  deviceScaleFactor: 2,
  timezoneId: 'America/Sao_Paulo',
  locale: 'pt-BR',
});
await contexto.addInitScript(() => {
  localStorage.setItem('bancada:tema:v2', 'light');
  // A impressão abre a janela do sistema operacional; aqui ela só conta.
  window.print = () => {};
});
const p = await contexto.newPage();
const errosDaPagina = [];
p.on('pageerror', (e) => { errosDaPagina.push(e.message); console.error('erro na página:', e.message); });

const espera = (ms) => p.waitForTimeout(ms);

/* O selo "Dados de demonstração" e o botão de ajuda são verdadeiros,
   mas no vídeo só distraem: a legenda avisa que os dados são fictícios. */
const limpar = () => p.addStyleTag({
  content: `
    header > div:has(svg.lucide-flask-conical) { visibility: hidden !important; }
    button[aria-label="Abrir assistente de ajuda"] { display: none !important; }
    * { caret-color: transparent !important; }
    [data-sonner-toaster] { --offset: 24px !important; }
  `,
});

const menu = async (nome) => {
  await p.locator('aside nav').getByRole('link', { name: new RegExp(`^${nome}\\b`) }).first().click();
  await espera(1100);
  await p.evaluate(() => window.scrollTo(0, 0));
  await espera(200);
  await limpar();
};

/** Caixa de um elemento em pixels CSS; null se ele não estiver na tela. */
const caixa = async (locator, nome = '?') => {
  try {
    const b = await locator.first().boundingBox({ timeout: 2500 });
    if (b && b.width > 0 && b.height > 0) return { x: b.x, y: b.y, w: b.width, h: b.height };
  } catch { /* cai no aviso abaixo */ }
  console.log(`    (sem caixa: ${nome})`);
  return null;
};

const unir = (...cs) => {
  const v = cs.filter(Boolean);
  if (!v.length) return null;
  const x = Math.min(...v.map((c) => c.x));
  const y = Math.min(...v.map((c) => c.y));
  const x2 = Math.max(...v.map((c) => c.x + c.w));
  const y2 = Math.max(...v.map((c) => c.y + c.h));
  return { x, y, w: x2 - x, h: y2 - y };
};

/** Rola a janela para que o elemento fique a `margem` pixels do topo. */
const rolarAte = async (locator, margem) => {
  await locator.first().scrollIntoViewIfNeeded();
  const b = await caixa(locator, 'rolar');
  if (b) await p.evaluate((dy) => window.scrollBy(0, dy), b.y - margem);
  await espera(350);
};

/** Rola o primeiro elemento rolável de dentro do diálogo aberto. */
const rolarDialogo = async (onde) => {
  await p.evaluate((onde) => {
    const d = [...document.querySelectorAll('[role="dialog"]')].pop();
    const rolavel = [d, ...(d?.querySelectorAll('*') ?? [])].find((el) => el && el.scrollHeight > el.clientHeight + 30
      && ['auto', 'scroll'].includes(getComputedStyle(el).overflowY));
    if (rolavel) rolavel.scrollTop = onde === 'fim' ? rolavel.scrollHeight : onde;
  }, onde);
  await espera(400);
};

const aviso = () => p.locator('[data-sonner-toast]').first();
const semAvisos = async () => {
  await p.evaluate(() => document.querySelectorAll('[data-sonner-toast] button[aria-label="Close toast"]').forEach((b) => b.click()));
  await p.locator('[data-sonner-toast]').first().waitFor({ state: 'detached', timeout: 12_000 }).catch(() => {});
};

const manifesto = {};
const limparCaixas = (caixas) => Object.fromEntries(Object.entries(caixas).filter(([, v]) => v));
const fotografar = async (nome, caixas = {}, extra = {}) => {
  await p.screenshot({ path: `${SAIDA}/${nome}.png` });
  manifesto[nome] = { largura: LARGURA, altura: ALTURA, caixas: limparCaixas(caixas), ...extra };
  console.log(`  ${nome}.png  [${Object.keys(manifesto[nome].caixas).join(', ')}]`);
};

/** Sequência: uma foto por passo, numeradas, na subpasta `nome`. */
const sequencia = (nome) => {
  mkdirSync(`${SAIDA}/${nome}`, { recursive: true });
  let n = 0;
  return {
    async foto() { await p.screenshot({ path: `${SAIDA}/${nome}/${String(n).padStart(3, '0')}.png` }); n++; },
    fechar(caixas = {}, extra = {}) {
      manifesto[nome] = { largura: LARGURA, altura: ALTURA, quadros: n, caixas: limparCaixas(caixas), ...extra };
      console.log(`  ${nome}/  ${n} quadros  [${Object.keys(manifesto[nome].caixas).join(', ')}]`);
    },
  };
};

const cabecalho = () => p.locator('header.sticky');
const botaoUsuario = () => cabecalho().getByRole('button')
  .filter({ hasText: /Responsável|Analista|Recep|Admin|Comercial/ }).filter({ hasNotText: /Ver como/ }).last();
const operarComo = async (nome) => {
  await botaoUsuario().click();
  await espera(350);
  await p.getByRole('menuitem').filter({ hasText: nome }).first().click();
  await espera(900);
  await limpar();
};
const secao = (titulo) => p.locator('section.panel').filter({ has: p.locator('h2', { hasText: titulo }) }).first();

console.log('Capturando as telas do vídeo completo de', BASE);
await p.goto(`${BASE}/`, { waitUntil: 'networkidle' });
await p.waitForSelector('aside nav', { timeout: 60_000 });
await espera(2500);
await limpar();

/* ---------- Painel ---------- */
{
  const indicadores = await p.evaluate(() => {
    const rotulos = ['Amostras em análise', 'Determinações hoje', 'Aguardando revisão', 'Aguardando aprovação'];
    const cs = rotulos.map((r) => [...document.querySelectorAll('main .panel')].find((x) => x.textContent?.includes(r))
      ?.getBoundingClientRect()).filter(Boolean);
    if (!cs.length) return null;
    const x = Math.min(...cs.map((c) => c.x)); const y = Math.min(...cs.map((c) => c.y));
    return { x, y, w: Math.max(...cs.map((c) => c.right)) - x, h: Math.max(...cs.map((c) => c.bottom)) - y };
  });
  await fotografar('painel', {
    indicadores,
    menu: await caixa(p.locator('aside nav'), 'menu'),
    usuario: await caixa(botaoUsuario(), 'usuário'),
    prazo: await caixa(p.locator('main').getByText(/amostras fora do prazo/).first(), 'prazo'),
  });
}

/* ---------- Etapa 1: Recepção ---------- */
await menu('Recepção');
const grupo = p.getByRole('combobox', { name: 'Grupo de análise' });
const campoCliente = p.getByRole('combobox', { name: 'Empresa / cliente' });
const escopo = p.locator('main div.mt-6').filter({ hasText: 'Escopo de ensaios' }).first();
await fotografar('recepcao', {
  novo: await caixa(secao('Novo protocolo'), 'novo protocolo'),
  grupo: await caixa(grupo, 'grupo'),
  cliente: await caixa(campoCliente, 'cliente'),
  quantidade: await caixa(p.locator('main div').filter({ has: p.getByText('Quantidade de amostras', { exact: true }) }).filter({ has: p.locator('input') }).last(), 'quantidade'),
  pop: await caixa(secao('Conferência na entrada'), 'conferência'),
});

/* A lupa: o cliente pela busca, letra por letra. */
await campoCliente.click();
await espera(400);
const opcoes = (await p.getByRole('option').allInnerTexts()).map((t) => t.split('\n').map((x) => x.trim()).filter(Boolean));
const nomes = opcoes.map((o) => o[1] ?? o[0]);
const CLIENTE = nomes.find((n) => /Terra Viva/i.test(n)) ?? nomes[0];
const BUSCA = /Terra Viva/i.test(CLIENTE) ? 'terra viva' : CLIENTE.split(/\s+/).slice(0, 2).join(' ').toLowerCase();
console.log('  cliente:', CLIENTE, '· busca:', BUSCA);
{
  const seq = sequencia('busca');
  const lista = p.locator('[cmdk-list], [role="listbox"]').last();
  await seq.foto();
  for (const letra of BUSCA) {
    await p.keyboard.type(letra);
    await espera(140);
    await seq.foto();
  }
  await espera(300);
  await seq.foto();
  seq.fechar({
    campo: await caixa(p.locator('[cmdk-input]').last(), 'campo da busca'),
    lista: await caixa(lista, 'lista'),
    opcao: await caixa(p.getByRole('option').first(), 'opção'),
    novo: await caixa(p.getByText('Cadastrar cliente novo').first(), 'cadastrar novo'),
    popover: await caixa(p.locator('[data-radix-popper-content-wrapper]').last(), 'popover'),
  });
}
await p.getByRole('option').first().click();
await espera(400);

/* Quatro amostras, pelo botão −. */
const qtd = p.locator('main input[type="number"]').first();
for (let i = Number(await qtd.inputValue()); i > 4; i--) {
  await p.getByRole('button', { name: 'Diminuir' }).click();
  await espera(120);
}
await rolarAte(secao('Novo protocolo'), 84);
await fotografar('recepcao-pronta', {
  grupo: await caixa(grupo, 'grupo'),
  cliente: await caixa(campoCliente, 'cliente'),
  quantidade: await caixa(qtd.locator('xpath=ancestor::div[1]'), 'quantidade'),
  escopo: await caixa(escopo, 'escopo'),
  diminuir: await caixa(p.getByRole('button', { name: 'Diminuir' }), 'diminuir'),
});
const protocolar = p.getByRole('button', { name: /Protocolar lote/ });
await rolarAte(protocolar, 520);
await fotografar('recepcao-protocolar', {
  escopo: await caixa(escopo, 'escopo'),
  conforme: await caixa(p.locator('main div.mt-6').filter({ hasText: 'Amostras conformes na entrada' }).first(), 'conformes'),
  botao: await caixa(protocolar, 'protocolar'),
});
await protocolar.click();
await espera(800);
await fotografar('recepcao-aviso', {
  aviso: await caixa(aviso(), 'aviso'),
  imprimir: await caixa(aviso().getByRole('button', { name: /Imprimir protocolo/ }), 'imprimir'),
});
await aviso().getByRole('button', { name: /Imprimir protocolo/ }).click();
await espera(1000);
const dialogo = () => p.locator('[role="dialog"]').last();
const textoProtocolo = await dialogo().innerText();
const AMOSTRAS = [...new Set(textoProtocolo.match(/\b\d{2}\.\d{6}\b/g) ?? [])].sort();
console.log('  amostras:', AMOSTRAS.join(', '));
if (AMOSTRAS.length !== 4) throw new Error('o protocolo não trouxe 4 amostras');
{
  const folha = dialogo().locator('.folha-protocolo').first();
  await fotografar('protocolo', {
    dialogo: await caixa(dialogo(), 'diálogo'),
    folha: await caixa(folha, 'folha'),
    amostras: await caixa(dialogo().locator('table').first(), 'tabela de amostras'),
    imprimir: await caixa(dialogo().getByRole('button', { name: /Imprimir protocolo/ }), 'imprimir'),
  });
  await rolarDialogo('fim');
  await fotografar('protocolo-fim', {
    folha: await caixa(folha, 'folha'),
    amostras: await caixa(dialogo().locator('table').first(), 'tabela de amostras'),
    total: await caixa(dialogo().getByText(/Total|Valor/).last(), 'total'),
  });
}
await p.keyboard.press('Escape');
await espera(600);
await semAvisos();
{
  const pedidos = secao('Pedidos recebidos');
  await rolarAte(pedidos, 90);
  const linha = pedidos.locator('tbody tr, li, [role="button"]').filter({ hasText: CLIENTE.split(/\s+/).slice(0, 2).join(' ') }).first();
  await fotografar('pedidos', {
    secao: await caixa(pedidos, 'pedidos'),
    linha: await caixa(linha, 'linha do pedido'),
  });
}

/* ---------- Etapa 2: Etiquetas ---------- */
await menu('Etiquetas');
await p.locator('main input').first().fill(CLIENTE.split(/\s+/).slice(0, 2).join(' '));
await espera(700);
await p.getByRole('tab', { name: '2×' }).click();
await espera(400);
const etiqueta = (n) => p.locator(`main [role="button"][aria-label^="${n}"]`).first();
await fotografar('etiquetas', {
  busca: await caixa(p.locator('main input').first(), 'busca'),
  porAmostra: await caixa(p.getByRole('tablist').filter({ hasText: '2×' }).first(), 'por amostra'),
  folha: await caixa(p.locator('main .folha-etiquetas, main [role="button"][aria-label^="26."]').first(), 'folha'),
  primeira: await caixa(etiqueta(AMOSTRAS[0]), 'primeira etiqueta'),
});
for (const n of AMOSTRAS) { await etiqueta(n).click(); await espera(150); }
await espera(300);
const imprimirEtq = p.getByRole('button', { name: /Imprimir selecionadas/ });
const marcadas = unir(...await Promise.all(AMOSTRAS.map((n) => caixa(etiqueta(n), `etiqueta ${n}`))));
await fotografar('etiquetas-marcadas', {
  selecao: await caixa(p.locator('main').getByText(/amostras? selecionadas?/).first(), 'seleção'),
  imprimir: await caixa(imprimirEtq, 'imprimir'),
  marcadas,
});
await imprimirEtq.click();
await espera(1100);
await semAvisos();
await fotografar('etiquetas-impressas', {
  marcadas: unir(...await Promise.all(AMOSTRAS.map((n) => caixa(etiqueta(n), `etiqueta ${n}`)))),
  primeira: await caixa(etiqueta(AMOSTRAS[0]), 'primeira etiqueta'),
});

/* ---------- Papéis: o menu de quem entra ---------- */
const menuHelena = await caixa(p.locator('aside nav'), 'menu helena');
await botaoUsuario().click();
await espera(400);
await fotografar('usuario-menu', {
  menu: await caixa(p.getByRole('menu').last(), 'menu do usuário'),
  operar: await caixa(p.getByRole('menu').last().getByText(/Operar como/).first(), 'operar como'),
  ricardo: await caixa(p.getByRole('menuitem').filter({ hasText: 'Ricardo' }).first(), 'ricardo'),
  navHelena: menuHelena,
});
await p.getByRole('menuitem').filter({ hasText: 'Ricardo' }).first().click();
await espera(900);
await limpar();
await menu('Resultados');
await fotografar('ricardo', {
  nav: await caixa(p.locator('aside nav'), 'menu ricardo'),
  usuario: await caixa(botaoUsuario(), 'usuário'),
});

/* ---------- Etapa 3: Planilhas ---------- */
await p.locator('#f-ini').fill(AMOSTRAS[0]);
await p.locator('#f-fim').fill(AMOSTRAS[AMOSTRAS.length - 1]);
await p.getByRole('button', { name: /Pesquisar/ }).click();
await espera(900);
await fotografar('resultados-filtro', {
  faixa: unir(await caixa(p.locator('#f-ini'), 'ini'), await caixa(p.locator('#f-fim'), 'fim')),
  codigo: await caixa(p.getByLabel(/Código de barras/).first(), 'código de barras'),
  filtros: await caixa(p.locator('main form, main section.panel').first(), 'filtros'),
  pesquisar: await caixa(p.getByRole('button', { name: /Pesquisar/ }), 'pesquisar'),
  planilha: await caixa(p.getByRole('button', { name: /Planilha de trabalho/ }), 'planilha'),
});
await p.getByRole('button', { name: /Planilha de trabalho/ }).click();
await espera(1000);
const folhas = () => dialogo().locator('[role="group"][aria-label="Folhas para imprimir"]');
await fotografar('planilha-setor', {
  dialogo: await caixa(dialogo(), 'diálogo'),
  abas: await caixa(dialogo().getByRole('tablist').first(), 'abas'),
  setor: await caixa(dialogo().locator('#planilha-setor'), 'setor'),
  folhas: await caixa(folhas(), 'folhas'),
});
await dialogo().locator('#planilha-setor').click();
await espera(300);
await p.locator('[cmdk-input]').last().fill('foliar');
await espera(350);
await p.getByRole('option', { name: /FOLIAR/ }).first().click();
await espera(700);
await fotografar('planilha-foliar', {
  setor: await caixa(dialogo().locator('#planilha-setor'), 'setor'),
  folhas: await caixa(folhas(), 'folhas'),
  previa: await caixa(dialogo().locator('.folha-planilha').first(), 'prévia'),
});
await dialogo().getByRole('tab', { name: /Da corrida/ }).click();
await espera(900);
await fotografar('planilha-corrida', {
  dialogo: await caixa(dialogo(), 'diálogo'),
  previa: await caixa(dialogo().locator('.folha-planilha').first(), 'prévia'),
  amostras: await caixa(dialogo().locator('table').first(), 'tabela'),
});
await p.keyboard.press('Escape');
await espera(600);

/* ---------- Etapas 4 e 5: a leitura vira resultado ---------- */
await p.getByRole('tab', { name: /Lançamento/ }).click();
await espera(1000);
const grade = p.locator('main table').first();
await rolarAte(grade, 150);
const ROTULOS = ['pH em água', 'pH em CaCl', 'Índice SMP', 'pH em KCl', 'Matéria orgânica', 'Fósforo'];
const TABELA = [
  ['5,6', '5,0', '6,2', '4,8', '76', '80'],
  ['5,1', '4,5', '5,9', '4,3', '80', '86'],
  ['6,0', '5,3', '6,6', '5,1', '70', '70'],
  ['5,4', '4,8', '6,1', '4,6', '78', '83'],
];
const casa = (i, rotulo) => grade.locator('tbody tr').nth(i).locator(`input[aria-label^="${rotulo}"]:not([readonly])`).first();
const modo = p.getByRole('radiogroup').filter({ hasText: 'Digitar a leitura' }).first();
const modoLoc = (await modo.count()) ? modo : p.getByText('Digitar a leitura').first().locator('xpath=..');
await fotografar('lancamento', {
  grade: await caixa(grade, 'grade'),
  modo: await caixa(modoLoc, 'modo'),
  cabecalho: await caixa(grade.locator('thead'), 'cabeçalho'),
  mo: await caixa(grade.locator('thead th').filter({ hasText: /^MO/ }).first(), 'coluna MO'),
});
{
  const seq = sequencia('digitacao');
  await seq.foto();
  for (const [c, rotulo] of ROTULOS.entries()) {
    await casa(0, rotulo).click();
    for (let i = 0; i < 4; i++) {
      await p.keyboard.type(TABELA[i][c], { delay: 30 });
      await p.keyboard.press('Enter');
      await espera(120);
      await seq.foto();
    }
  }
  // Tira o foco da última casa sem rolar a página.
  await p.evaluate(() => document.activeElement?.blur());
  await espera(400);
  await seq.foto();
  const tdMO = casa(0, 'Matéria orgânica').locator('xpath=ancestor::td[1]');
  const tdP = casa(0, 'Fósforo').locator('xpath=ancestor::td[1]');
  seq.fechar({
    grade: await caixa(grade, 'grade'),
    linhas: await caixa(grade.locator('tbody'), 'linhas'),
    mo: await caixa(tdMO, 'MO 24,8'),
    p: await caixa(tdP, 'P 7,1'),
    colunaPh: unir(await caixa(casa(0, 'pH em água'), 'pH 1'), await caixa(casa(3, 'pH em água'), 'pH 4')),
  });
}
const textoGrade = await grade.innerText();
if (!/24,8/.test(textoGrade) || !/7,1/.test(textoGrade)) throw new Error('a grade não mostrou 24,8 e 7,1');
const gravar = p.getByRole('button', { name: /Gravar e enviar para revisão/ });
await fotografar('lancamento-cheio', {
  grade: await caixa(grade, 'grade'),
  mo: await caixa(casa(0, 'Matéria orgânica').locator('xpath=ancestor::td[1]'), 'MO 24,8'),
  gravar: await caixa(gravar, 'gravar'),
});
await gravar.click();
await espera(1000);
await fotografar('lancamento-gravado', { aviso: await caixa(aviso(), 'aviso') });
await semAvisos();

/* Conferência dos dados brutos: Ca alto pede repetir. */
{
  await menu('Resultados');
  await p.getByRole('button', { name: /limpar filtros/i }).click();
  await espera(400);
  const escolher = async (gatilho, busca, opcao) => {
    await gatilho.click();
    await espera(250);
    await p.locator('[cmdk-input]').last().fill(busca);
    await espera(300);
    await p.getByRole('option', { name: opcao }).first().click();
    await espera(300);
  };
  await escolher(p.locator('#f-grupo'), 'solo', /SOLO/);
  await escolher(p.locator('#f-tipo'), 'fertilidade', /Fertilidade completa/);
  await p.getByRole('button', { name: /Pesquisar/ }).click();
  await espera(900);
  await p.getByRole('tab', { name: /Lançamento/ }).click();
  await espera(900);
  const g2 = p.locator('main table').first();
  const ca = g2.locator('tbody tr').first().locator('input[aria-label^="Cálcio"]:not([readonly])').first();
  await ca.scrollIntoViewIfNeeded();
  await ca.fill('5,2');
  await espera(600);
  await p.evaluate(() => window.scrollTo(0, 0));
  await espera(200);
  const g2b = await caixa(g2, 'grade');
  if (g2b) await p.evaluate((dy) => window.scrollBy(0, dy), g2b.y - 170);
  await espera(300);
  const alerta = p.locator('main').getByText(/repetir Ca/).first();
  await fotografar('conferencia', {
    alerta: await caixa(alerta, 'repetir Ca'),
    ca: await caixa(ca.locator('xpath=ancestor::td[1]'), 'casa do Ca'),
    linha: await caixa(g2.locator('tbody tr').first(), 'linha'),
    grade: await caixa(g2, 'grade'),
  });
  await p.getByRole('button', { name: /^descartar$/ }).click();
  await espera(400);
}

/* ---------- Etapa 6: o responsável técnico libera ---------- */
await operarComo('Helena');
await menu('Resultados');
// A conferência deixou o filtro em Fertilidade completa; a faixa é outra pesquisa.
await p.getByRole('button', { name: /limpar filtros/i }).click();
await espera(400);
await p.locator('#f-ini').fill(AMOSTRAS[0]);
await p.locator('#f-fim').fill(AMOSTRAS[AMOSTRAS.length - 1]);
await p.getByRole('button', { name: /Pesquisar/ }).click();
await espera(900);
await p.getByRole('tab', { name: /^Lista/ }).click();
await espera(700);
const marcar = p.getByRole('button', { name: /Marcar todas as prontas/ });
await rolarAte(marcar, 300);
const tabelaLista = p.locator('main table').first();
await fotografar('liberar-lista', {
  marcar: await caixa(marcar, 'marcar'),
  tabela: await caixa(tabelaLista, 'tabela'),
});
await marcar.click();
await espera(500);
const liberar = p.getByRole('button', { name: /Liberar resultados/ });
await fotografar('liberar-marcadas', {
  liberar: await caixa(liberar, 'liberar'),
  tabela: await caixa(tabelaLista, 'tabela'),
  marcar: await caixa(marcar, 'marcar'),
});
await liberar.click();
await espera(600);
await fotografar('liberar-dialogo', {
  dialogo: await caixa(p.getByRole('alertdialog'), 'diálogo'),
  botao: await caixa(p.getByRole('alertdialog').getByRole('button', { name: /^Liberar$/ }), 'liberar'),
});
await p.getByRole('alertdialog').getByRole('button', { name: /^Liberar$/ }).click();
await espera(1300);
await fotografar('liberado', {
  aviso: await caixa(aviso(), 'aviso'),
  tabela: await caixa(tabelaLista, 'tabela'),
});
await semAvisos();

/* Revisão: a regra de quem lançou não aprova. */
await menu('Revisão');
await fotografar('revisao', {
  titulo: await caixa(p.locator('main').getByText(/ninguém aprova o próprio resultado/).first(), 'regra'),
  bloqueados: await caixa(p.locator('main .panel').filter({ hasText: 'Bloqueados para você' }).first(), 'bloqueados'),
  indicadores: unir(
    await caixa(p.locator('main .panel').filter({ hasText: 'Aguardando revisão' }).first(), 'aguardando'),
    await caixa(p.locator('main .panel').filter({ hasText: 'Bloqueados para você' }).first(), 'bloqueados'),
  ),
});

/* ---------- Etapa 7: Laudo ---------- */
await menu('Laudos');
await p.locator('main').getByRole('tab', { name: /Rascunhos/ }).click();
await espera(600);
const linhaLaudo = p.locator('main tbody tr').filter({ hasText: CLIENTE.split(/\s+/).slice(0, 2).join(' ') }).first();
await fotografar('laudos', {
  abas: await caixa(p.locator('main').getByRole('tablist').first(), 'abas'),
  linha: await caixa(linhaLaudo, 'linha do laudo'),
});
await linhaLaudo.click();
await espera(1500);
await limpar();
const numeroLaudo = (await dialogo().getByText(/^LA-\d{4}-\d+$/).first().innerText().catch(() => '')).trim();
console.log('  laudo:', numeroLaudo);
await fotografar('laudo-aberto', {
  dialogo: await caixa(dialogo(), 'diálogo'),
  resultados: await caixa(dialogo().locator('table').first(), 'resultados'),
}, { numero: numeroLaudo });
await rolarDialogo('fim');
const assinar = dialogo().getByRole('button', { name: /Assinar e emitir/ });
await fotografar('laudo-assinar', {
  botao: await caixa(assinar, 'assinar'),
  dialogo: await caixa(dialogo(), 'diálogo'),
}, { numero: numeroLaudo });
await assinar.click();
await espera(1100);
await fotografar('laudo-emitido', {
  aviso: await caixa(aviso(), 'aviso'),
  imprimir: await caixa(dialogo().getByRole('button', { name: /Imprimir \/ salvar PDF/ }), 'imprimir'),
  dialogo: await caixa(dialogo(), 'diálogo'),
}, { numero: numeroLaudo });
await semAvisos();

/* O PDF: as páginas como o cliente recebe. */
await p.emulateMedia({ media: 'print' });
await espera(700);
{
  const paginas = p.locator('.folha-laudo .pagina-laudo');
  const n = Math.max(1, await paginas.count());
  const lista = [];
  for (let i = 0; i < n; i++) {
    const pagina = (await paginas.count()) ? paginas.nth(i) : p.locator('.folha-laudo').first();
    const nome = `laudo-pdf-${i + 1}`;
    await pagina.screenshot({ path: `${SAIDA}/${nome}.png` });
    const cp = await caixa(pagina, 'página');
    const rel = (b) => (b && cp ? { x: b.x - cp.x, y: b.y - cp.y, w: b.w, h: b.h } : null);
    const dentro = async (loc, rotulo) => rel(await caixa(loc, rotulo));
    manifesto[nome] = {
      largura: cp.w, altura: cp.h, numero: numeroLaudo,
      caixas: limparCaixas({
        cabecalho: await dentro(pagina.locator('header').first(), 'cabeçalho'),
        resultados: await dentro(pagina.locator('table').first(), 'tabela'),
        interpretacao: await dentro(pagina.locator('th', { hasText: 'Interpretação' }).first(), 'interpretação'),
        referencias: await dentro(pagina.getByText('Referências de interpretação').first().locator('xpath=..'), 'referências'),
        metodos: await dentro(pagina.getByText('Métodos empregados').first().locator('xpath=..'), 'métodos'),
        assinatura: await dentro(pagina.locator('div.shrink-0.text-center').last(), 'assinatura'),
        rodape: await dentro(pagina.locator('footer').last(), 'rodapé'),
      }),
    };
    lista.push(nome);
    console.log(`  ${nome}.png  ${Math.round(cp.w)}×${Math.round(cp.h)}  [${Object.keys(manifesto[nome].caixas).join(', ')}]`);
  }
  manifesto['laudo-pdf'] = { paginas: lista, numero: numeroLaudo };
}
await p.emulateMedia({ media: 'screen' });
await espera(400);
await p.keyboard.press('Escape');
await espera(600);

/* ---------- Etapa 8: Arquivo ---------- */
await menu('Arquivo');
await p.fill('#arq-busca', AMOSTRAS[0]);
await espera(700);
{
  const localizar = p.locator('#arq-busca').locator('xpath=ancestor::section[1]');
  await fotografar('arquivo', {
    localizar: await caixa(localizar, 'localizar'),
    busca: await caixa(p.locator('#arq-busca'), 'busca'),
    achou: await caixa(p.locator('main').getByText(/caixa SOL-/).first().locator('xpath=ancestor::div[1]'), 'achou'),
    indicadores: await caixa(p.locator('main .panel').filter({ hasText: 'No arquivo' }).first(), 'no arquivo'),
  });
  const caixas = secao('Caixas em ordem cronológica');
  await rolarAte(caixas, 90);
  await fotografar('arquivo-caixas', {
    secao: await caixa(caixas, 'caixas'),
    regra: await caixa(caixas.getByText(/Guarda: solo 90 dias/).first(), 'regra de guarda'),
  });
}

/* ---------- Qualidade, gestão e configuração ---------- */
await menu('Qualidade');
await fotografar('qualidade', {
  indicadores: await caixa(p.locator('main .grid').first(), 'indicadores'),
  carta: await caixa(secao('Carta de Levey-Jennings'), 'carta'),
  abas: await caixa(p.locator('main').getByRole('tablist').first(), 'abas'),
});
await p.locator('main').getByRole('tab', { name: /Proficiência/ }).click();
await espera(900);
await limpar();
await fotografar('proficiencia', {
  conteudo: await caixa(p.locator('main section.panel').first(), 'conteúdo'),
});

await menu('Equipamentos');
await fotografar('equipamentos', {
  indicadores: await caixa(p.locator('main .grid').first(), 'indicadores'),
  cartao: await caixa(p.locator('main .panel').filter({ hasText: 'PHM-01' }).first(), 'cartão'),
});

await menu('Estoque');
await fotografar('estoque', {
  indicadores: await caixa(p.locator('main .grid').first(), 'indicadores'),
  tabela: await caixa(p.locator('main table').first(), 'tabela'),
});

await menu('Auditoria');
await fotografar('auditoria', {
  tabela: await caixa(p.locator('main table').first(), 'tabela'),
  topo: await caixa(p.locator('main tbody tr').first(), 'primeira linha'),
  exportar: await caixa(p.getByRole('button', { name: /Exportar CSV/ }), 'exportar'),
});

await menu('Cadastros');
await fotografar('cadastros', {
  catalogo: await caixa(p.locator('main').getByText('Catálogo analítico').first().locator('xpath=ancestor::*[contains(@class,"panel")][1]'), 'catálogo'),
});
await p.locator('main').getByRole('button', { name: /^Fórmula/ }).first().click().catch(async () => {
  await p.locator('main').getByText(/^Fórmula$/).first().click();
});
await espera(900);
await limpar();
await fotografar('cadastros-formula', {
  catalogo: await caixa(p.locator('main').getByText('Catálogo analítico').first().locator('xpath=ancestor::*[contains(@class,"panel")][1]'), 'catálogo'),
  lista: await caixa(p.locator('main table').first(), 'tabela de fórmulas'),
  pmel: await caixa(p.locator('main tbody tr').filter({ hasText: 'P-MEL' }).first(), 'P-MEL'),
  calculados: unir(
    await caixa(p.locator('main tbody tr').filter({ hasText: /^\s*SB/ }).first(), 'SB'),
    await caixa(p.locator('main tbody tr').filter({ hasText: 'H+AL' }).first(), 'H+AL'),
  ),
});

await menu('Configurações');
await fotografar('configuracoes', {
  abas: await caixa(p.locator('main').getByRole('tablist').first(), 'abas'),
  identificacao: await caixa(secao('Identificação'), 'identificação'),
});

await menu('Importação');
await fotografar('importacao', {
  area: await caixa(p.locator('main section.panel').first(), 'área'),
});

await menu('Painel');
await fotografar('painel-fim', {
  indicadores: await caixa(p.locator('main .panel').filter({ hasText: 'Amostras em análise' }).first(), 'indicadores'),
});

writeFileSync(`${SAIDA}/manifesto.js`, `window.MANIFESTO = ${JSON.stringify({ ...manifesto, _cliente: CLIENTE, _amostras: AMOSTRAS }, null, 2)};\n`);
console.log(errosDaPagina.length ? `Erros na página: ${errosDaPagina.join(' | ')}` : 'Sem erros na página.');
console.log('Manifesto gravado em', `${SAIDA}/manifesto.js`);
await navegador.close();
