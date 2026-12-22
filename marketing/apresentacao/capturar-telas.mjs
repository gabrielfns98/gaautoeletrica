/* ============================================================
   Apresentação comercial — captura das telas

   Percorre o fluxo da amostra com um cliente novo, do balcão ao
   arquivo, e fotografa cada etapa para os slides: o protocolo do
   pedido, as etiquetas, as planilhas do setor, a leitura da bancada
   virando resultado com a conferência, a liberação pelo responsável
   técnico, o laudo e o arquivo. Depois, as telas de gestão (painel,
   clientes, qualidade, estoque, equipamentos, usuários e auditoria).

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
await contexto.addInitScript(() => {
  localStorage.setItem('bancada:tema:v2', 'light');
  // Sem diálogo de impressão: o sistema marca as etiquetas como impressas e segue.
  window.print = () => {};
});
const p = await contexto.newPage();
p.on('pageerror', (e) => console.error('erro na página:', e.message));

const espera = (ms) => p.waitForTimeout(ms);

/* O selo de demonstração e o botão de ajuda só distraem no slide. */
const limpar = () => p.addStyleTag({
  content: `
    header > div:has(svg.lucide-flask-conical) { visibility: hidden !important; }
    button[aria-label="Abrir assistente de ajuda"] { display: none !important; }
    /* A barra do topo é translúcida: na foto, o texto que rolou por baixo aparece borrado. */
    header.sticky { background: hsl(var(--card)) !important; }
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
  await p.mouse.move(5, 5);
  await p.locator('[data-sonner-toast]').first().waitFor({ state: 'detached', timeout: 15_000 }).catch(() => {});
};

const semFoco = () => p.evaluate(() => document.activeElement?.blur());

const foto = async (nome) => {
  await p.screenshot({ path: `${SAIDA}/${nome}.png` });
  console.log(`  ${nome}.png`);
};

const fotoDe = async (nome, locator) => {
  await locator.screenshot({ path: `${SAIDA}/${nome}.png` });
  console.log(`  ${nome}.png (recorte)`);
};

/** Troca de usuário pelo menu do nome, no canto (não pelo "Ver como", que só mostra o papel). */
const operarComo = async (nome) => {
  await p.locator('header').getByRole('button')
    .filter({ hasText: /Responsável|Analista|Técnic|Recep|Admin|Gerente|Coorden/ })
    .filter({ hasNotText: /Ver como/ })
    .last().click();
  await espera(300);
  await p.getByRole('menuitem').filter({ hasText: nome }).first().click();
  await espera(700);
  await limpar();
};

/** Escolhe numa lista com busca (a lupa): abre, digita e clica na opção. */
const escolher = async (gatilho, busca, opcao) => {
  await gatilho.click();
  await espera(250);
  if (busca) {
    await p.locator('[cmdk-input]').last().fill(busca);
    await espera(300);
  }
  await p.getByRole('option', { name: opcao }).first().click();
  await espera(300);
};

/** Fotografa como sai no papel: largura de uma folha A4 e regras de impressão. */
const emPapel = async (fotografar, { largura = 794, altura = 1123 } = {}) => {
  await p.setViewportSize({ width: largura, height: altura });
  await p.emulateMedia({ media: 'print' });
  await espera(600);
  await fotografar();
  await p.emulateMedia({ media: 'screen' });
  await p.setViewportSize({ width: 1280, height: 800 });
  await espera(300);
};

/** Preenche a grade de lançamento linha a linha, pelo nome do elemento. */
const lancar = async (lancamentos) => {
  const linhas = p.locator('main table').first().locator('tbody tr');
  for (const [i, valores] of lancamentos.entries()) {
    for (const [rotulo, valor] of Object.entries(valores)) {
      const campo = linhas.nth(i).locator(`input[aria-label^="${rotulo}"]:not([readonly])`);
      if (await campo.count()) await campo.first().fill(valor);
      else console.warn(`  (sem casa para ${rotulo} na linha ${i + 1})`);
    }
  }
  await espera(400);
};

const gravar = async () => {
  await p.getByRole('button', { name: /^Gravar/ }).click();
  await espera(900);
  await semAvisos();
};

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
{
  // A lista de clientes tem lupa: digita parte do nome e escolhe.
  await p.getByRole('combobox', { name: 'Empresa / cliente' }).click();
  await espera(250);
  await p.locator('[cmdk-input]').last().fill('santa cl');
  await espera(400);
  await foto('recepcao-busca');
  await p.getByRole('option', { name: /Santa Clara/ }).first().click();
  await espera(300);
}
await p.locator('main input[type="number"]').first().fill('4');
await semFoco();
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

/* ---------- 2. Etiquetas: separadas por dia, as impressas em verde ---------- */
await menu('Etiquetas');
await p.locator('main input').first().fill('Santa Clara');
await espera(600);
await p.getByRole('tab', { name: '2×' }).click();
await espera(400);
{
  const etiqueta = (protocolo) => p.locator(`main [role="button"][aria-label^="${protocolo}"]`).first();
  // As duas primeiras já foram para a impressora…
  await etiqueta(amostras[0]).click();
  await etiqueta(amostras[1]).click();
  await p.getByRole('button', { name: /Imprimir selecionadas/ }).click();
  await espera(600);
  await semAvisos();
  // …e as outras duas estão escolhidas para a próxima folha.
  await etiqueta(amostras[2]).click();
  await etiqueta(amostras[3]).click();
  await espera(300);
}
await p.evaluate(() => window.scrollTo(0, 0));
await espera(200);
await foto('etiquetas');
{
  const topo = await p.locator('main').getByText(/^Hoje —/).first()
    .evaluate((el) => el.getBoundingClientRect().top + window.scrollY);
  await p.evaluate((y) => window.scrollTo(0, y - 150), topo);
  await espera(300);
  await foto('etiquetas-dia');
}

/* ---------- 5. Resultados: o analista lança as leituras do pedido ---------- */
await operarComo('Ricardo');
await menu('Resultados');
await p.locator('#f-ini').fill(amostras[0]);
await p.locator('#f-fim').fill(amostras[amostras.length - 1]);
await p.getByRole('button', { name: /Pesquisar/ }).click();
await espera(800);
await p.getByRole('tab', { name: /Lançamento/ }).click();
await espera(800);
await lancar([
  // MO e P são lidos no espectrofotômetro: digita-se a transmitância (T %).
  { 'pH em água': '5,6', 'pH em CaCl': '5,0', 'Índice SMP': '6,2', 'pH em KCl': '4,8', 'Matéria orgânica': '76', 'Fósforo': '80' },
  { 'pH em água': '5,1', 'pH em CaCl': '4,5', 'Índice SMP': '5,9', 'pH em KCl': '4,3', 'Matéria orgânica': '80', 'Fósforo': '86' },
  { 'pH em água': '6,0', 'pH em CaCl': '5,3', 'Índice SMP': '6,6', 'pH em KCl': '5,1', 'Matéria orgânica': '70', 'Fósforo': '70' },
  { 'pH em água': '5,4', 'pH em CaCl': '4,8', 'Índice SMP': '6,1', 'pH em KCl': '4,6', 'Matéria orgânica': '78', 'Fósforo': '83' },
]);
await gravar();

/* ---------- 3. Planilhas: as do setor e a da corrida ---------- */
await menu('Resultados');
await p.getByRole('button', { name: /limpar filtros/i }).click();
await espera(400);
await escolher(p.locator('#f-grupo'), 'solo', /SOLO/);
await escolher(p.locator('#f-tipo'), 'fertilidade', /Fertilidade completa/);
await p.getByRole('button', { name: /Pesquisar/ }).click();
await espera(900);
await p.getByRole('button', { name: /Planilha de trabalho/ }).click();
await espera(900);
await limpar();
{
  const d = p.locator('[role="dialog"]');
  const folhaSo = async (setor, nomeFolha) => {
    await escolher(d.locator('#planilha-setor'), setor, new RegExp(setor, 'i'));
    await espera(500);
    const opcoes = d.locator('[role="group"][aria-label="Folhas para imprimir"] label');
    const n = await opcoes.count();
    for (let i = 0; i < n; i++) {
      const rotulo = (await opcoes.nth(i).innerText()).trim();
      const caixa = opcoes.nth(i).locator('[role="checkbox"]');
      const marcada = (await caixa.getAttribute('data-state')) === 'checked';
      if ((rotulo === nomeFolha) !== marcada) await caixa.click();
    }
    await espera(500);
  };
  // Foliar: a folha de macro e micro, com a faixa do padrão da corrida.
  await folhaSo('foliar', 'Macro e micro');
  await d.evaluate((el) => {
    const rolavel = [el, ...el.querySelectorAll('*')].find((x) => x.scrollHeight > x.clientHeight + 20
      && ['auto', 'scroll'].includes(getComputedStyle(x).overflowY));
    if (rolavel) rolavel.scrollTop = 0;
  });
  await espera(300);
  await foto('planilha-tela');
  await fotoDe('planilha-macro-micro', d.locator('.pagina-setor').first());
  // Fertilizantes: a planilha de NPK.
  await folhaSo('fertilizantes', 'NPK');
  await fotoDe('planilha-npk', d.locator('.pagina-setor').first());
  // Da corrida: as amostras da pesquisa, com a leitura que a bancada anota.
  await d.getByRole('tab', { name: /Da corrida/ }).click();
  await espera(700);
  await emPapel(() => fotoDe('planilha-corrida', d.locator('.pagina-planilha').first()), { largura: 1123, altura: 794 });
}
await p.keyboard.press('Escape');
await espera(500);

/* ---------- 5. A leitura da bancada vira resultado, com a conferência ---------- */
await p.getByRole('tab', { name: /Lançamento/ }).click();
await espera(900);
await lancar([
  // T (%) no espectrofotômetro para MO, P e S; volume gasto na titulação do Al.
  { 'pH em água': '5,8', 'Índice SMP': '6,3', 'Matéria orgânica': '76', 'Fósforo': '80', 'Potássio': '96', 'Cálcio': '2,8', 'Magnésio': '0,9', 'Alumínio': '0,30', 'Enxofre': '88' },
  { 'pH em água': '5,1', 'Índice SMP': '5,9', 'Matéria orgânica': '80', 'Fósforo': '86', 'Potássio': '71', 'Cálcio': '1,7', 'Magnésio': '0,6', 'Alumínio': '0,45', 'Enxofre': '87' },
  { 'pH em água': '6,0', 'Índice SMP': '6,6', 'Matéria orgânica': '70', 'Fósforo': '70', 'Potássio': '128', 'Cálcio': '5,2', 'Magnésio': '1,2', 'Alumínio': '0,05', 'Enxofre': '85' },
  { 'pH em água': '5,4', 'Índice SMP': '6,1', 'Matéria orgânica': '78', 'Fósforo': '83', 'Potássio': '88', 'Cálcio': '2,3', 'Magnésio': '0,8', 'Alumínio': '0,25', 'Enxofre': '89' },
]);
await semFoco();
await p.evaluate(() => {
  const grade = document.querySelector('#grade-lancamento');
  for (const el of grade?.querySelectorAll('.overflow-x-auto') ?? []) el.scrollLeft = 0;
  const topo = grade?.getBoundingClientRect().top ?? 0;
  window.scrollBy(0, topo - 72);
});
await p.mouse.move(5, 5);
await espera(400);
await foto('resultados');
await gravar();

/* ---------- 6. O responsável técnico libera o pedido ---------- */
await operarComo('Helena');
await menu('Resultados');
await p.getByRole('button', { name: /limpar filtros/i }).click();
await espera(400);
await p.locator('#f-ini').fill(amostras[0]);
await p.locator('#f-fim').fill(amostras[amostras.length - 1]);
await p.locator('#f-situacao').click();
await p.getByRole('option', { name: 'Todas' }).click();
await espera(300);
await p.getByRole('button', { name: /Pesquisar/ }).click();
await espera(900);
await p.getByRole('tab', { name: /^Lista/ }).click();
await espera(600);
await p.getByRole('button', { name: /Marcar todas as prontas/ }).click();
await espera(400);
{
  const lista = p.locator('main table').first();
  const topo = await lista.evaluate((t) => t.getBoundingClientRect().top);
  await p.evaluate((y) => window.scrollBy(0, y - 150), topo);
  await espera(400);
}
await foto('liberar');
await p.getByRole('button', { name: /Liberar resultados/ }).click();
await espera(500);
await p.getByRole('alertdialog').getByRole('button', { name: /^Liberar$/ }).click();
await espera(800);
await semAvisos();

/* A revisão por ensaio, com a coluna da conferência. */
await menu('Revisão');
await p.getByRole('tab', { name: /^Lidos/ }).click();
await espera(500);
{
  // Só o que a conferência apontou: o revisor olha estes antes de aprovar.
  const alertas = p.getByRole('button', { name: /Alertas da conferência/ });
  if (await alertas.count()) {
    await alertas.click();
    await espera(500);
  }
}
await p.evaluate(() => window.scrollTo(0, 0));
await espera(400);
await foto('revisao');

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
/* O slide de qualidade mostra a aba de proficiência. A explicação do viés
   cita a carta de Levey-Jennings, que saiu da apresentação a pedido. */
await p.getByRole('button', { name: /^Proficiência$/ })
  .or(p.getByRole('radio', { name: /^Proficiência$/ }))
  .or(p.getByRole('tab', { name: /^Proficiência$/ }))
  .first().click();
await espera(1200);
await p.evaluate(() => window.scrollTo(0, 0));
{
  const citacao = p.getByText(/Levey-Jennings/);
  if (await citacao.count()) await citacao.first().evaluate((el) => { el.style.display = 'none'; });
}
await p.mouse.move(5, 5);
await espera(300);
await foto('proficiencia');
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
