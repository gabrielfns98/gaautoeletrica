/* ============================================================
   Apresentação comercial — captura das telas

   Percorre o fluxo da amostra com um cliente novo, do balcão ao
   arquivo, e fotografa cada etapa para os slides: o protocolo do
   pedido, as etiquetas, a leitura no pHmetro, a planilha de
   trabalho, a grade de resultados, a revisão, o laudo e o arquivo.
   Depois, as telas de gestão (painel, clientes, qualidade, estoque,
   equipamentos, usuários e auditoria).

   O navegador roda no fuso de Tóquio para o painel dizer "Bom dia"
   — a apresentação é de manhã. As datas do sistema seguem no fuso
   do laboratório.

   Uso (com o sistema rodando: npx vite --config vite.bancada.config.ts --port 8090):
     node marketing/apresentacao/capturar-telas.mjs [http://127.0.0.1:8090]

   Saída em marketing/apresentacao/telas/ (fora do repositório).
   ============================================================ */

import { mkdirSync, rmSync } from 'node:fs';
import { dirname, resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const aqui = dirname(fileURLToPath(import.meta.url));
const SAIDA = resolve(aqui, 'telas');
const BASE = (process.argv[2] ?? 'http://127.0.0.1:8090').replace(/\/$/, '');
const PW = process.env.PLAYWRIGHT_PATH ?? '/opt/node-tools/node_modules/playwright/index.js';
const { default: playwright } = await import(PW);

rmSync(SAIDA, { recursive: true, force: true });
mkdirSync(SAIDA, { recursive: true });

const navegador = await playwright.chromium.launch();
const contexto = await navegador.newContext({
  viewport: { width: 1280, height: 800 },
  deviceScaleFactor: 2,
  timezoneId: 'Asia/Tokyo',
  locale: 'pt-BR',
});
await contexto.addInitScript(() => localStorage.setItem('bancada:tema:v2', 'light'));
const p = await contexto.newPage();
p.on('pageerror', (e) => console.error('erro na página:', e.message));

const espera = (ms) => p.waitForTimeout(ms);

/* O selo de demonstração e o botão de ajuda só distraem no slide. */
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

const semAvisos = async () => {
  await p.locator('[data-sonner-toast]').first().waitFor({ state: 'detached', timeout: 12_000 }).catch(() => {});
};

const foto = async (nome) => {
  await p.screenshot({ path: `${SAIDA}/${nome}.png` });
  console.log(`  ${nome}.png`);
};

const fotoDe = async (nome, locator) => {
  await locator.screenshot({ path: `${SAIDA}/${nome}.png` });
  console.log(`  ${nome}.png (recorte)`);
};

const operarComo = async (nome) => {
  await p.locator('header').getByRole('button')
    .filter({ hasText: /Responsável|Analista|Técnic|Recep|Admin|Gerente|Coorden/ }).last().click();
  await espera(300);
  await p.getByRole('menuitem').filter({ hasText: nome }).first().click();
  await espera(700);
  await limpar();
};

/** Fotografa como sai no papel: largura de uma folha A4 e regras de impressão. */
const emPapel = async (fotografar) => {
  await p.setViewportSize({ width: 794, height: 1123 });
  await p.emulateMedia({ media: 'print' });
  await espera(600);
  await fotografar();
  await p.emulateMedia({ media: 'screen' });
  await p.setViewportSize({ width: 1280, height: 800 });
  await espera(300);
};

/** Rola a área rolável de um diálogo até o fim. */
const rolarDialogoAoFim = () => p.evaluate(() => {
  const d = document.querySelector('[role="dialog"]');
  const rolavel = [d, ...(d?.querySelectorAll('*') ?? [])].find((el) => el && el.scrollHeight > el.clientHeight + 20
    && ['auto', 'scroll'].includes(getComputedStyle(el).overflowY));
  if (rolavel) rolavel.scrollTop = rolavel.scrollHeight;
});

console.log('Capturando as telas da apresentação de', BASE);
await p.goto(`${BASE}/?demo=1`, { waitUntil: 'networkidle' });
await p.waitForSelector('aside nav', { timeout: 60_000 });
await espera(2500);
await limpar();
await foto('painel');

/* ---------- Clientes ---------- */
await menu('Clientes');
await foto('clientes');
await p.getByRole('button', { name: /^Novo/ }).first().click();
{
  const d = p.locator('[role="dialog"]');
  await d.getByLabel('Razão social', { exact: true }).fill('Fazenda Santa Clara Ltda.');
  await d.getByLabel('Nome fantasia', { exact: true }).fill('Fazenda Santa Clara');
  await d.getByLabel('CNPJ / CPF', { exact: true }).fill('12.345.678/0001-95');
  await d.getByLabel('E-mail', { exact: true }).fill('agronomia@santaclara.agr.br');
  await d.getByLabel('Município', { exact: true }).fill('Uberlândia');
  await d.getByLabel('UF', { exact: true }).fill('MG');
  await d.getByRole('button', { name: 'Salvar' }).click();
  await espera(600);
  await semAvisos();
}

/* ---------- 1. Recepção e protocolo do pedido ---------- */
await menu('Recepção');
await p.locator('main button[role="combobox"]').nth(1).click();
await p.getByRole('option', { name: /Santa Clara/ }).first().click();
await p.locator('main input[inputmode="numeric"], main input[type="number"]').first().fill('4');
await espera(300);
await foto('recepcao');
await p.getByRole('button', { name: /Protocolar lote/ }).click();
await espera(600);
await p.locator('[data-sonner-toast]').getByRole('button', { name: /Imprimir protocolo/ }).first().click();
await espera(900);
await limpar();
await foto('protocolo-tela');
/* O protocolo é mais alto que a gaveta: no modo de impressão a gaveta
   deixa de cortar a folha, e o recorte sai inteiro, como no papel. */
await emPapel(() => fotoDe('protocolo', p.locator('.folha-protocolo')));
await p.keyboard.press('Escape');
await espera(400);
await semAvisos();

/* As amostras do pedido, para as cenas seguintes. */
await menu('Amostras');
await p.locator('main input').first().fill('Santa Clara');
await espera(600);
const amostras = (await p.locator('main tbody tr').allInnerTexts()).map((t) => t.trim().split(/\s+/)[0]).sort();
console.log('  amostras do pedido:', amostras.join(', '));

/* ---------- 2. Etiquetas ---------- */
await menu('Etiquetas');
await p.locator('main input').first().fill('Santa Clara');
await espera(600);
await p.getByRole('tab', { name: '2×' }).click();
await espera(600);
await foto('etiquetas');
await p.locator('.folha-etiquetas').scrollIntoViewIfNeeded();
await p.evaluate(() => window.scrollBy(0, -120));
await espera(300);
await foto('etiquetas-folha');

/* ---------- 3. Bancada: leitura no pHmetro ---------- */
await operarComo('Ricardo');
await menu('Bancada');
{
  const item = p.locator('main button, main [role="button"], main li').filter({ hasText: amostras[0] }).first();
  await item.scrollIntoViewIfNeeded();
  await item.click();
  await espera(700);
  await p.evaluate(() => window.scrollTo(0, 0));
  await p.getByRole('button', { name: /Iniciar leitura/ }).click();
  await p.locator('[data-sonner-toast]').filter({ hasText: 'Leitura estável capturada' }).first().waitFor({ timeout: 150_000 });
  await espera(600);
  const mostrador = p.locator('.panel-sunken').filter({ hasText: 'Leitura potenciométrica' }).first();
  await mostrador.scrollIntoViewIfNeeded();
  await p.evaluate(() => window.scrollBy(0, -90));
  await espera(300);
  await foto('bancada');
  await p.getByRole('button', { name: /Gravar resultado/ }).click();
  await espera(600);
  await semAvisos();
}

/* ---------- 5. Resultados do pedido novo (para a revisão ter o que aprovar) ---------- */
await menu('Resultados');
await p.locator('#f-ini').fill(amostras[0]);
await p.locator('#f-fim').fill(amostras[amostras.length - 1]);
await p.getByRole('button', { name: /Pesquisar/ }).click();
await espera(800);
await p.getByRole('tab', { name: /Lançamento/ }).click();
await espera(800);
{
  const VAL = { 'pH em água': '5,6', 'pH em CaCl': '5,0', 'Índice SMP': '6,2', 'pH em KCl': '4,8', 'Matéria orgânica': '28', 'Fósforo': '14,2' };
  const entradas = p.locator('main table tbody input:not([readonly])');
  const n = await entradas.count();
  for (let i = 0; i < n; i++) {
    const rotulo = (await entradas.nth(i).getAttribute('aria-label')) ?? '';
    const chave = Object.keys(VAL).find((k) => rotulo.startsWith(k));
    const atual = await entradas.nth(i).inputValue();
    if (!atual) await entradas.nth(i).fill(chave ? VAL[chave] : '10');
  }
  await p.getByRole('button', { name: /^Gravar$/ }).click();
  await espera(800);
  await semAvisos();
}

/* ---------- 4. Planilha de trabalho e 5. grade da fertilidade completa ---------- */
await menu('Resultados');
await p.getByRole('button', { name: /limpar filtros/i }).click();
await espera(400);
await p.locator('#f-tipo').click();
await p.getByRole('option', { name: /Fertilidade completa/ }).click();
await espera(300);
await p.getByRole('button', { name: /Pesquisar/ }).click();
await espera(900);
await p.getByRole('button', { name: /Planilha de trabalho/ }).click();
await espera(900);
await limpar();
await foto('planilha-tela');
await fotoDe('planilha', p.locator('.pagina-planilha').first());
await p.keyboard.press('Escape');
await espera(500);
await p.getByRole('tab', { name: /Lançamento/ }).click();
await espera(900);
{
  const linhas = p.locator('main table').first().locator('tbody tr');
  const LANCAMENTOS = [
    { 'pH em água': '5,6', 'Índice SMP': '6,3', 'Matéria orgânica': '28', 'Fósforo (Mehlich-1)': '14,2', 'Potássio trocável': '96', 'Cálcio trocável': '2,8', 'Magnésio trocável': '0,9', 'Alumínio trocável': '0,1' },
    { 'pH em água': '5,1', 'Índice SMP': '5,9', 'Matéria orgânica': '22', 'Fósforo (Mehlich-1)': '8,6', 'Potássio trocável': '71', 'Cálcio trocável': '1,7', 'Magnésio trocável': '0,6', 'Alumínio trocável': '0,4' },
    { 'pH em água': '6,0', 'Índice SMP': '6,6', 'Matéria orgânica': '33', 'Fósforo (Mehlich-1)': '21,5', 'Potássio trocável': '128', 'Cálcio trocável': '3,6', 'Magnésio trocável': '1,2', 'Alumínio trocável': '0,0' },
    { 'pH em água': '5,4', 'Índice SMP': '6,1', 'Matéria orgânica': '25', 'Fósforo (Mehlich-1)': '11,8', 'Potássio trocável': '88', 'Cálcio trocável': '2,3', 'Magnésio trocável': '0,8', 'Alumínio trocável': '0,2' },
  ];
  for (const [i, valores] of LANCAMENTOS.entries()) {
    for (const [rotulo, valor] of Object.entries(valores)) {
      const campo = linhas.nth(i).locator(`input[aria-label^="${rotulo}"]`);
      if (await campo.count()) await campo.first().fill(valor);
    }
  }
  await p.getByRole('button', { name: /^Gravar$/ }).click();
  await espera(900);
  await semAvisos();
  // A grade é mais larga que a tela: rola até Ca, Mg e os calculados.
  await p.evaluate(() => {
    const t = document.querySelector('main table');
    const rolavel = t?.closest('[class*="overflow-x"]') ?? t?.parentElement;
    const cabecalhos = [...(t?.querySelectorAll('thead th') ?? [])];
    const ca = cabecalhos.find((th) => th.querySelector('span')?.textContent?.trim() === 'CA');
    if (rolavel && ca && cabecalhos[0]) rolavel.scrollLeft = ca.offsetLeft - cabecalhos[0].offsetWidth - 8;
    const topo = (t?.closest('section') ?? t)?.getBoundingClientRect().top ?? 0;
    window.scrollBy(0, topo - 64);
  });
  await espera(300);
  await foto('resultados');
}

/* ---------- 6. Revisão técnica ---------- */
await operarComo('Helena');
await menu('Revisão');
await p.locator('main input[placeholder*="Buscar"]').first().fill('Santa Clara');
await espera(600);
{
  const caixas = p.locator('main tbody [role="checkbox"]');
  const n = await caixas.count();
  for (let i = 0; i < n; i++) await caixas.nth(i).click();
}
await p.evaluate(() => window.scrollTo(0, 0));
await espera(400);
await foto('revisao');
await p.getByRole('button', { name: /Aprovar selecionados/ }).click();
await espera(800);
await semAvisos();

/* ---------- 7. Laudo ---------- */
await menu('Laudos');
await foto('laudos');
await p.locator('main tbody tr').filter({ hasText: /Santa Clara/ }).first().click();
await espera(1400);
await limpar();
await p.locator('[role="dialog"]').getByRole('button', { name: /Assinar e emitir/ }).click();
await espera(900);
await semAvisos();
await p.evaluate(() => {
  const d = document.querySelector('[role="dialog"]');
  const rolavel = [d, ...(d?.querySelectorAll('*') ?? [])].find((el) => el && el.scrollHeight > el.clientHeight + 40
    && ['auto', 'scroll'].includes(getComputedStyle(el).overflowY));
  if (rolavel) rolavel.scrollTop = 0;
});
await espera(300);
await foto('laudo-tela');
await emPapel(async () => {
  const paginas = p.locator('.folha-laudo .pagina-laudo');
  const pagina = (await paginas.count()) ? paginas.first() : p.locator('.folha-laudo').first();
  await fotoDe('laudo', pagina);
});
await p.keyboard.press('Escape');
await espera(500);

/* ---------- 8. Arquivo ---------- */
await menu('Arquivo');
await p.fill('#arq-busca', amostras[0]);
await espera(400);
await p.getByRole('tab', { name: /A descartar/ }).click();
await espera(400);
await p.locator('tbody tr[id^="caixa-"]').first().click();
await espera(400);
await foto('arquivo');

/* ---------- Gestão e controle ---------- */
await menu('Qualidade');
await foto('qualidade');
await menu('Equipamentos');
await foto('equipamentos');
await menu('Estoque');
await foto('estoque');
await menu('Auditoria');
await foto('auditoria');
// Usuários e papéis é tela do administrador. Pelo menu, e não por
// endereço: recarregar a página desfaz o "operar como".
await operarComo('Otávio');
await menu('Usuários');
await p.getByRole('tab', { name: /Papéis e permissões/ }).click();
await espera(700);
await foto('papeis');

await navegador.close();
console.log('Pronto:', SAIDA);
