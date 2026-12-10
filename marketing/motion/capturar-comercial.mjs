/* ============================================================
   Vídeo comercial — captura das telas

   O vídeo de apresentação comercial mostra o sistema funcionando,
   não só parado. Por isso esta captura faz o fluxo inteiro com um
   cliente novo e fotografa cada momento duas vezes, antes e depois
   do clique: o protocolo do lote, a aprovação que libera as
   amostras, a assinatura do laudo. A leitura de pH é gravada quadro
   a quadro enquanto o sinal estabiliza, para o vídeo passá-la
   acelerada.

   O navegador roda no fuso de Tóquio: lá é manhã enquanto aqui é
   noite, e o painel cumprimenta com "Bom dia". O resto do sistema
   não muda — só a hora em que a cena foi gravada.

   Uso (com o sistema rodando: npx vite --config vite.bancada.config.ts --port 8090):
     node marketing/motion/capturar-comercial.mjs [http://127.0.0.1:8090]

   Saída em marketing/motion/assets/comercial/ (fora do repositório):
   PNGs, a sequência da bancada em bancada/ e manifesto.js com o
   tamanho de cada imagem e as caixas (pixels CSS) que o vídeo usa.
   ============================================================ */

import { mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const aqui = dirname(fileURLToPath(import.meta.url));
const SAIDA = resolve(aqui, 'assets/comercial');
const BASE = (process.argv[2] ?? 'http://127.0.0.1:8090').replace(/\/$/, '');
const PW = process.env.PLAYWRIGHT_PATH ?? '/opt/node-tools/node_modules/playwright/index.js';

const { default: playwright } = await import(PW);

const LARGURA = 1280;
const ALTURA = 800;

rmSync(SAIDA, { recursive: true, force: true });
mkdirSync(resolve(SAIDA, 'bancada'), { recursive: true });

const navegador = await playwright.chromium.launch();
const contexto = await navegador.newContext({
  viewport: { width: LARGURA, height: ALTURA },
  deviceScaleFactor: 2,
  timezoneId: 'Asia/Tokyo',
  locale: 'pt-BR',
});
await contexto.addInitScript(() => localStorage.setItem('bancada:tema:v2', 'light'));
const p = await contexto.newPage();
p.on('pageerror', (e) => console.error('erro na página:', e.message));

const espera = (ms) => p.waitForTimeout(ms);

/* O selo "Dados de demonstração" e o botão de ajuda são verdadeiros,
   mas no vídeo só distraem: a legenda avisa que os dados são fictícios. */
const limpar = () => p.addStyleTag({
  content: `
    header > div:has(svg.lucide-flask-conical) { visibility: hidden !important; }
    button[aria-label="Abrir assistente de ajuda"] { display: none !important; }
    * { caret-color: transparent !important; }
  `,
});

const menu = async (nome) => {
  await p.locator('aside nav').getByRole('link', { name: new RegExp(`^${nome}\\b`) }).first().click();
  await espera(1100);
  await p.evaluate(() => window.scrollTo(0, 0));
  await espera(200);
  await limpar();
};

const caixa = async (locator) => {
  const b = await locator.boundingBox();
  if (!b) throw new Error('elemento sem caixa');
  return { x: b.x, y: b.y, w: b.width, h: b.height };
};

const unir = (...cs) => {
  const x = Math.min(...cs.map((c) => c.x));
  const y = Math.min(...cs.map((c) => c.y));
  const x2 = Math.max(...cs.map((c) => c.x + c.w));
  const y2 = Math.max(...cs.map((c) => c.y + c.h));
  return { x, y, w: x2 - x, h: y2 - y };
};

/** Rola a janela para que o elemento fique a `margem` pixels do topo. */
const rolarAte = async (locator, margem) => {
  await locator.scrollIntoViewIfNeeded();
  const b = await caixa(locator);
  await p.evaluate((dy) => window.scrollBy(0, dy), b.y - margem);
  await espera(300);
};

const aviso = () => p.locator('[data-sonner-toast]').first();
const semAvisos = async () => {
  await p.locator('[data-sonner-toast]').first().waitFor({ state: 'detached', timeout: 12_000 }).catch(() => {});
};

const manifesto = {};
const fotografar = async (nome, caixas = {}, extra = {}) => {
  await p.screenshot({ path: `${SAIDA}/${nome}.png` });
  manifesto[nome] = { largura: LARGURA, altura: ALTURA, caixas, ...extra };
  console.log(`  ${nome}.png`);
};

const operarComo = async (nome) => {
  await p.locator('header').getByRole('button')
    .filter({ hasText: /Responsável|Analista|Técnic|Recep|Admin|Gerente|Coorden/ }).last().click();
  await espera(300);
  await p.getByRole('menuitem').filter({ hasText: nome }).first().click();
  await espera(700);
  await limpar();
};

console.log('Capturando telas do vídeo comercial de', BASE);
await p.goto(`${BASE}/?demo=1`, { waitUntil: 'networkidle' });
await p.waitForSelector('aside nav', { timeout: 60_000 });
await espera(2500);
await limpar();

/* ---------- Painel ---------- */
const kpis = await p.evaluate(() => {
  const rotulos = ['Amostras em análise', 'Determinações hoje', 'Aguardando revisão', 'Aguardando aprovação'];
  return rotulos.map((r) => {
    const el = [...document.querySelectorAll('main .panel')].find((x) => x.textContent?.includes(r));
    const b = el?.getBoundingClientRect();
    return b ? { x: b.x, y: b.y, w: b.width, h: b.height } : null;
  }).filter(Boolean);
});
await fotografar('painel', { indicadores: unir(...kpis) });

/* ---------- Cliente novo ---------- */
await menu('Clientes');
await p.getByRole('button', { name: /^Novo/ }).first().click();
const dlg = p.locator('[role="dialog"]');
await dlg.getByLabel('Razão social', { exact: true }).fill('Fazenda Santa Clara Ltda.');
await dlg.getByLabel('Nome fantasia', { exact: true }).fill('Fazenda Santa Clara');
await dlg.getByLabel('CNPJ / CPF', { exact: true }).fill('12.345.678/0001-95');
await dlg.getByLabel('E-mail', { exact: true }).fill('agronomia@santaclara.agr.br');
await dlg.getByLabel('Município', { exact: true }).fill('Uberlândia');
await dlg.getByLabel('UF', { exact: true }).fill('MG');
// O pé do diálogo, com o botão Salvar à vista.
await p.evaluate(() => {
  const d = document.querySelector('[role="dialog"]');
  const rolavel = [d, ...(d?.querySelectorAll('*') ?? [])].find((el) => el && el.scrollHeight > el.clientHeight + 20
    && ['auto', 'scroll'].includes(getComputedStyle(el).overflowY));
  if (rolavel) rolavel.scrollTop = rolavel.scrollHeight;
});
await espera(400);
await fotografar('cliente', { botao: await caixa(dlg.getByRole('button', { name: 'Salvar' })) });
await dlg.getByRole('button', { name: 'Salvar' }).click();
await espera(600);
await semAvisos();

/* ---------- Recepção: protocolar o lote ---------- */
await menu('Recepção');
await p.locator('main button[role="combobox"]').nth(1).click();
await p.getByRole('option', { name: /Santa Clara/ }).first().click();
await p.locator('main input[inputmode="numeric"], main input[type="number"]').first().fill('3');
const protocolar = p.getByRole('button', { name: /Protocolar lote/ });
// O botão no pé da tela, com o formulário inteiro acima dele.
const bp = await caixa(protocolar);
await p.evaluate((dy) => window.scrollBy(0, dy), bp.y - 700);
await espera(300);
await fotografar('recepcao-antes', { botao: await caixa(protocolar) });
await protocolar.click();
await espera(650);
await fotografar('recepcao-depois', { aviso: await caixa(aviso()) });
await semAvisos();

/* Os protocolos das amostras do lote, para as cenas seguintes. */
await menu('Amostras');
await p.locator('main input').first().fill('Santa Clara');
await espera(600);
const amostras = (await p.locator('main tbody tr').allInnerTexts()).map((t) => t.trim().split(/\s+/)[0]);
console.log('  amostras do lote:', amostras.join(', '));

/* ---------- Etiquetas ---------- */
await menu('Etiquetas');
await p.locator('main input').first().fill('Santa Clara');
await espera(700);
await rolarAte(p.locator('.folha-etiquetas'), 150);
await fotografar('etiquetas', { etiqueta: await caixa(p.locator('.folha-etiquetas .etiqueta').first()) });

/* ---------- Bancada: o pHmetro entrega a leitura ---------- */
await operarComo('Ricardo');
await menu('Bancada');
const itemFila = p.locator('main button, main [role="button"], main li').filter({ hasText: amostras[0] }).first();
await itemFila.scrollIntoViewIfNeeded();
await itemFila.click();
await espera(700);
await p.evaluate(() => window.scrollTo(0, 0));
const mostrador = p.locator('.panel-sunken').filter({ hasText: 'Leitura potenciométrica' }).first();
await rolarAte(mostrador, 96);
const iniciar = p.getByRole('button', { name: /Iniciar leitura/ });
const caixaMostrador = await caixa(mostrador);
await fotografar('bancada-antes', { botao: await caixa(iniciar), mostrador: caixaMostrador });
await iniciar.click();

/* Um quadro a cada meio segundo até o sinal estabilizar, e mais
   dois segundos depois, com o aviso de leitura capturada. */
let quadros = 0;
let estavelEm = null;
const inicio = Date.now();
for (;;) {
  const t = Date.now();
  await p.screenshot({ path: `${SAIDA}/bancada/${String(quadros).padStart(3, '0')}.png` });
  quadros++;
  const estavel = await p.locator('[data-sonner-toast]').filter({ hasText: 'Leitura estável capturada' }).count();
  if (estavel && estavelEm === null) estavelEm = quadros - 1;
  if (estavelEm !== null && quadros - estavelEm >= 5) break;
  if (Date.now() - inicio > 150_000) throw new Error('a leitura não estabilizou');
  await espera(Math.max(0, 500 - (Date.now() - t)));
}
manifesto.bancada = {
  largura: LARGURA, altura: ALTURA, quadros, estavelEm,
  caixas: { mostrador: caixaMostrador, aviso: await caixa(aviso()) },
};
console.log(`  bancada/ — ${quadros} quadros, estável no ${estavelEm}`);
await p.getByRole('button', { name: /Gravar resultado/ }).click();
await espera(600);
await semAvisos();

/* ---------- Resultados ---------- */
// Os do lote novo, para a revisão ter o que aprovar (não entra no vídeo).
await menu('Resultados');
await p.locator('#f-ini').fill(amostras[0]);
await p.locator('#f-fim').fill(amostras[amostras.length - 1]);
await p.getByRole('button', { name: /Pesquisar/ }).click();
await espera(800);
await p.getByRole('tab', { name: /Lançamento/ }).click();
await espera(800);
{
  const VAL = { 'pH em água': '5,6', 'pH em CaCl': '5,0', 'Índice SMP': '6,2', 'pH em KCl': '4,8', 'Matéria orgânica': '28', 'Fósforo': '14,2' };
  const entradas = p.locator('main table tbody input:not([disabled])');
  const n = await entradas.count();
  for (let i = 0; i < n; i++) {
    const rotulo = (await entradas.nth(i).getAttribute('aria-label')) ?? '';
    const chave = Object.keys(VAL).find((k) => rotulo.startsWith(k));
    await entradas.nth(i).fill(chave ? VAL[chave] : '10');
  }
  await p.getByRole('button', { name: /^Gravar$/ }).click();
  await espera(700);
  await semAvisos();
}

/* Fertilidade completa em grade: SB, CTC e V% saem da fórmula. */
await menu('Resultados');
// A faixa de amostras do lote novo fica guardada no filtro: limpa antes.
await p.getByRole('button', { name: /limpar filtros/i }).click();
await espera(400);
await p.locator('#f-tipo').click();
await p.getByRole('option', { name: /Fertilidade completa/ }).click();
await espera(300);
await p.getByRole('button', { name: /Pesquisar/ }).click();
await espera(900);
await p.getByRole('tab', { name: /Lançamento/ }).click();
await espera(900);
const tabela = p.locator('main table').first();
const linhas = tabela.locator('tbody tr');
const LANCAMENTOS = [
  { 'pH em água': '5,6', 'Índice SMP': '6,3', 'Matéria orgânica': '28', 'Fósforo (Mehlich-1)': '14,2', 'Potássio trocável': '96', 'Cálcio trocável': '2,8', 'Magnésio trocável': '0,9', 'Alumínio trocável': '0,1' },
  { 'pH em água': '5,1', 'Índice SMP': '5,9', 'Matéria orgânica': '22', 'Fósforo (Mehlich-1)': '8,6', 'Potássio trocável': '71', 'Cálcio trocável': '1,7', 'Magnésio trocável': '0,6', 'Alumínio trocável': '0,4' },
  { 'pH em água': '6,0', 'Índice SMP': '6,6', 'Matéria orgânica': '33', 'Fósforo (Mehlich-1)': '21,5', 'Potássio trocável': '128', 'Cálcio trocável': '3,6', 'Magnésio trocável': '1,2', 'Alumínio trocável': '0,0' },
  { 'pH em água': '5,4', 'Índice SMP': '6,1', 'Matéria orgânica': '25', 'Fósforo (Mehlich-1)': '11,8', 'Potássio trocável': '88', 'Cálcio trocável': '2,3', 'Magnésio trocável': '0,8', 'Alumínio trocável': '0,2' },
];
for (const [i, valores] of LANCAMENTOS.entries()) {
  for (const [rotulo, valor] of Object.entries(valores)) {
    await linhas.nth(i).locator(`input[aria-label^="${rotulo}"]`).fill(valor);
  }
}
await p.getByRole('button', { name: /^Gravar$/ }).click();
await espera(800);
// A grade é mais larga que a tela: rola até Ca, Mg e os calculados.
await p.evaluate(() => {
  const t = document.querySelector('main table');
  const rolavel = t?.closest('[class*="overflow-x"]') ?? t?.parentElement;
  const cabecalhos = [...(t?.querySelectorAll('thead th') ?? [])];
  const ca = cabecalhos.find((th) => th.querySelector('span')?.textContent?.trim() === 'CA');
  const fixa = cabecalhos[0];
  if (rolavel && ca && fixa) rolavel.scrollLeft = ca.offsetLeft - fixa.offsetWidth - 8;
});
await tabela.scrollIntoViewIfNeeded();
await p.evaluate(() => {
  const t = document.querySelector('main table');
  const topo = (t?.closest('section') ?? t)?.getBoundingClientRect().top ?? 0;
  window.scrollBy(0, topo - 64);
});
await espera(300);
const cabecalho = async (codigo) =>
  caixa(tabela.locator('thead th').filter({ has: p.locator('span', { hasText: new RegExp(`^${codigo}$`) }) }).first());
const sb = await cabecalho('SB');
const v = await cabecalho('V');
const ultimaLinha = await caixa(linhas.nth(LANCAMENTOS.length - 1));
await fotografar('resultados', {
  calculados: { x: sb.x - 4, y: sb.y - 2, w: v.x + v.w - sb.x + 8, h: ultimaLinha.y + ultimaLinha.h - sb.y + 4 },
  aviso: await caixa(aviso()),
});
await semAvisos();

/* ---------- Revisão: o responsável técnico aprova ---------- */
await operarComo('Helena');
await menu('Revisão');
await p.locator('main input[placeholder*="Buscar"]').first().fill('Santa Clara');
await espera(600);
{
  const caixas = p.locator('main tbody [role="checkbox"]');
  const n = await caixas.count();
  for (let i = 0; i < n; i++) await caixas.nth(i).click();
}
// Marcar rolou a lista até o fim; a barra de aprovação fica no topo dela.
await p.evaluate(() => window.scrollTo(0, 0));
await espera(400);
const aprovar = p.getByRole('button', { name: /Aprovar selecionados/ });
await fotografar('revisao-antes', { botao: await caixa(aprovar) });
await aprovar.click();
await espera(700);
await fotografar('revisao-depois', { aviso: await caixa(aviso()) });
await semAvisos();

/* ---------- Laudo: assinar e emitir ---------- */
await menu('Laudos');
await p.locator('main tbody tr').filter({ hasText: /Santa Clara/ }).first().click();
await espera(1400);
const numeroLaudo = (await p.locator('[role="dialog"]').getByText(/^LA-\d{4}-\d+$/).first().innerText()).trim();
await limpar();
// O fim da gaveta: o pé do laudo e os botões de ação.
await p.evaluate(() => {
  const d = document.querySelector('[role="dialog"]');
  const rolavel = [d, ...(d?.querySelectorAll('*') ?? [])].find((el) => el && el.scrollHeight > el.clientHeight + 40
    && ['auto', 'scroll'].includes(getComputedStyle(el).overflowY));
  if (rolavel) rolavel.scrollTop = rolavel.scrollHeight;
});
await espera(400);
const assinar = p.locator('[role="dialog"]').getByRole('button', { name: /Assinar e emitir/ });
await fotografar('laudo-antes', { botao: await caixa(assinar) }, { numero: numeroLaudo });
await assinar.click();
await espera(800);
await fotografar('laudo-depois', { aviso: await caixa(aviso()) }, { numero: numeroLaudo });

/* O PDF: a folha como o cliente recebe. */
await p.emulateMedia({ media: 'print' });
await espera(500);
// O foliar tem uma folha por amostra; o de solo é uma folha só, contínua.
const paginas = p.locator('.folha-laudo .pagina-laudo');
const pagina = (await paginas.count()) ? paginas.last() : p.locator('.folha-laudo').first();
await pagina.screenshot({ path: `${SAIDA}/laudo-pdf.png` });
{
  const cp = await caixa(pagina);
  const assinatura = await caixa(pagina.locator('div.shrink-0.text-center').last());
  manifesto['laudo-pdf'] = {
    largura: cp.w, altura: cp.h, numero: numeroLaudo,
    caixas: {
      assinatura: {
        x: Math.max(0, assinatura.x - cp.x - 14), y: assinatura.y - cp.y - 10,
        w: Math.min(cp.w - (assinatura.x - cp.x - 14), assinatura.w + 28), h: assinatura.h + 18,
      },
    },
  };
}
console.log('  laudo-pdf.png');
await p.emulateMedia({ media: 'screen' });
await p.keyboard.press('Escape');
await espera(500);
await semAvisos();

/* ---------- E mais: o que a rotina do laboratório pede ---------- */
await menu('Qualidade');
await fotografar('qualidade');
await menu('Equipamentos');
await fotografar('equipamentos');
await menu('Estoque');
await fotografar('estoque');
await menu('Auditoria');
await fotografar('auditoria');

/* Anexo de recomendação de calagem e adubação de um laudo de solo. */
await menu('Laudos');
{
  const filas = p.locator('main tbody tr');
  const total = await filas.count();
  let achou = false;
  for (let i = 0; i < Math.min(total, 80) && !achou; i++) {
    const texto = await filas.nth(i).innerText();
    if (!/\bSolo\b/.test(texto) || !/Emitido/.test(texto)) continue;
    await filas.nth(i).click();
    await espera(1200);
    if (await p.locator('.folha-anexo').count()) { achou = true; break; }
    await p.keyboard.press('Escape');
    await espera(300);
  }
  if (!achou) throw new Error('nenhum laudo de solo com recomendação');
  await p.emulateMedia({ media: 'print' });
  await espera(500);
  const anexo = p.locator('.folha-anexo').first();
  await anexo.screenshot({ path: `${SAIDA}/recomendacao.png` });
  const ca = await caixa(anexo);
  manifesto.recomendacao = { largura: ca.w, altura: ca.h, caixas: {} };
  console.log('  recomendacao.png');
  await p.emulateMedia({ media: 'screen' });
  await p.keyboard.press('Escape');
  await espera(400);
}

/* "Ver como": cada papel vê o que precisa. */
await menu('Painel');
await p.locator('header').getByRole('combobox').first().click().catch(async () => {
  await p.locator('header').getByText(/Ver como/).first().click();
});
await espera(500);
await fotografar('ver-como');
await p.keyboard.press('Escape');

writeFileSync(`${SAIDA}/manifesto.js`, `window.MANIFESTO = ${JSON.stringify(manifesto, null, 2)};\n`);
console.log('  manifesto.js');
await navegador.close();
