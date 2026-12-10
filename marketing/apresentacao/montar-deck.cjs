/* ============================================================
   Apresentação comercial do Safra LIMS — o PowerPoint

   Monta o deck da reunião com o cliente: o que é o sistema, o
   fluxograma da amostra, uma página por etapa (do balcão ao
   arquivo), qualidade, gestão, segurança, a demonstração ao vivo
   e os próximos passos. O roteiro de fala vai nas anotações de
   cada slide (Modo de Exibição do Apresentador).

   Precisa das telas capturadas por capturar-telas.mjs e das
   logos e contatos da DSM, que ficam fora do repositório
   (marketing/motion/assets/marca/).

   Uso:
     NODE_PATH=<pasta com pptxgenjs e sharp>/node_modules \
       node marketing/apresentacao/montar-deck.cjs

   Saída em marketing/apresentacao/saida/ (fora do repositório).
   ============================================================ */

'use strict';

const fs = require('fs');
const path = require('path');
const vm = require('vm');

const pptxgen = require('pptxgenjs');
const sharp = require('sharp');
const React = require('react');
const { renderToStaticMarkup } = require('react-dom/server');
const ICONES = require('lucide-react');

const AQUI = __dirname;
const RAIZ = path.resolve(AQUI, '..', '..');
const TELAS = path.join(AQUI, 'telas');
const SAIDA = path.join(AQUI, 'saida');
const IMAGENS = path.join(SAIDA, 'imagens');
const MARCA = path.join(RAIZ, 'marketing', 'motion', 'assets', 'marca');
const ARQUIVO = path.join(SAIDA, 'Safra-LIMS-apresentacao.pptx');

const LINK_DEMO = 'safra-lims.vercel.app';
const DATA_REUNIAO = '11 de dezembro de 2026';

/* ---------------- Tema ---------------- */

const TEMA = {
  name: 'Safra LIMS',
  headFontFace: 'Cambria',
  bodyFontFace: 'Calibri',
  colors: {
    dk1: '10293A', // azul-marinho da marca: texto e fundos escuros
    lt1: 'FFFFFF',
    dk2: '5B6F7C', // texto secundário
    lt2: 'F3F7F8', // fundo claro, o mesmo do sistema
    accent1: '107F74', // verde-água principal (botões do sistema)
    accent2: '16B3A3',
    accent3: '0F5566',
    accent4: 'D8E4E7', // linhas e bordas
    accent5: '2FD1BF', // destaque sobre fundo escuro
    accent6: 'C2410C', // exceção: não conformidade, repetir
    hlink: '107F74',
    folHlink: '0F5566',
  },
};
const COR = TEMA.colors;

/* ---------------- Contatos e logo (fora do repositório) ---------------- */

function lerContatos() {
  const arquivo = path.join(MARCA, 'contatos.js');
  const caixa = { window: {} };
  vm.runInNewContext(fs.readFileSync(arquivo, 'utf8'), caixa);
  return caixa.window.CONTATOS;
}

/* ---------------- Imagens ---------------- */

const svgPng = (svg, largura) => sharp(Buffer.from(svg), { density: 300 }).resize({ width: largura }).png().toBuffer();

const iconesProntos = new Map();
/** Ícone do Lucide como PNG, na cor pedida. */
async function icone(nome, cor, traco = 2) {
  const chave = `${nome}|${cor}|${traco}`;
  if (!iconesProntos.has(chave)) {
    const Icone = ICONES[nome];
    if (!Icone) throw new Error(`Ícone ${nome} não existe no lucide-react`);
    const svg = renderToStaticMarkup(React.createElement(Icone, { size: 24, color: `#${cor}`, strokeWidth: traco }));
    const png = await svgPng(svg, 256);
    iconesProntos.set(chave, `image/png;base64,${png.toString('base64')}`);
  }
  return iconesProntos.get(chave);
}

/**
 * Prepara uma tela ou folha para o slide: recorte, cantos
 * arredondados, borda fina e sombra suave, tudo no próprio PNG.
 * Devolve o caminho, a proporção da imagem útil e a folga da sombra
 * (em fração da largura útil), para o slide posicionar a parte
 * visível exatamente onde quer.
 */
async function moldura(nome, origem, { largura, recorte, raio = 22, borda = 2, desbotar = 0, saida = nome } = {}) {
  let img = sharp(path.join(TELAS, origem));
  if (recorte) img = img.extract(recorte);
  const base = await img.resize({ width: largura }).png().toBuffer();
  const { height: altura } = await sharp(base).metadata();
  const W = largura;
  const H = altura;

  const camadas = [];
  if (desbotar > 0) {
    // A folha continua: a parte de baixo se apaga no fundo branco.
    camadas.push({
      input: Buffer.from(`<svg width="${W}" height="${H}"><defs><linearGradient id="g" x1="0" y1="0" x2="0" y2="1">
        <stop offset="${1 - desbotar / H}" stop-color="#fff" stop-opacity="0"/><stop offset="1" stop-color="#fff" stop-opacity="1"/>
        </linearGradient></defs><rect width="${W}" height="${H}" fill="url(#g)"/></svg>`),
    });
  }
  camadas.push({
    input: Buffer.from(`<svg width="${W}" height="${H}"><rect x="0" y="0" width="${W}" height="${H}" rx="${raio}" ry="${raio}"/></svg>`),
    blend: 'dest-in',
  });
  camadas.push({
    input: Buffer.from(`<svg width="${W}" height="${H}"><rect x="${borda / 2}" y="${borda / 2}" width="${W - borda}" height="${H - borda}"
      rx="${Math.max(raio - borda / 2, 0)}" ry="${Math.max(raio - borda / 2, 0)}" fill="none" stroke="#${COR.accent4}" stroke-width="${borda}"/></svg>`),
  });
  const recortada = await sharp(base).ensureAlpha().composite(camadas).png().toBuffer();

  const P = Math.round(W * 0.035); // folga para a sombra
  const sombra = await sharp(Buffer.from(`<svg width="${W + 2 * P}" height="${H + 2 * P}">
      <rect x="${P}" y="${P + P * 0.22}" width="${W}" height="${H}" rx="${raio}" ry="${raio}" fill="#${COR.dk1}" fill-opacity="0.16"/></svg>`))
    .blur(P * 0.3)
    .png()
    .toBuffer();
  const final = await sharp(sombra).composite([{ input: recortada, left: P, top: P }]).png({ compressionLevel: 9 }).toBuffer();
  const arquivo = path.join(IMAGENS, `${saida}.png`);
  fs.writeFileSync(arquivo, final);
  return { arquivo, proporcao: W / H, folga: P / W };
}

/* ---------------- Montagem ---------------- */

async function montar() {
  fs.mkdirSync(IMAGENS, { recursive: true });
  const contatos = lerContatos();

  const pres = new pptxgen();
  pres.layout = 'LAYOUT_WIDE'; // 13,33 × 7,5 pol.
  pres.theme = { headFontFace: TEMA.headFontFace, bodyFontFace: TEMA.bodyFontFace };
  pres.title = 'Safra LIMS — apresentação';
  pres.subject = 'Gestão laboratorial do balcão ao laudo';
  pres.author = 'DSM Tecnologia Científica';
  pres.company = 'DSM Tecnologia Científica';

  const C = pres.SchemeColor;
  const F = pres.ShapeType;
  const LARGURA = 13.333;
  const MX = 0.6;
  const DIREITA = LARGURA - MX;

  /* ---- Peças da marca ---- */
  const logoDsm = await svgPng(fs.readFileSync(path.join(MARCA, 'logo-dsm-branco-recorte.svg')), 1200);
  const logoDsmData = `image/png;base64,${logoDsm.toString('base64')}`;
  const { width: lw, height: lh } = await sharp(logoDsm).metadata();
  const proporcaoLogo = lw / lh;

  // O selo do sistema: o trigo branco sobre o quadrado verde-água, como no menu.
  const trigo = Buffer.from((await icone('Wheat', COR.lt1, 2)).split(',')[1], 'base64');
  const selo = await sharp(Buffer.from(`<svg width="256" height="256"><rect width="256" height="256" rx="58" ry="58" fill="#${COR.accent1}"/></svg>`))
    .composite([{ input: await sharp(trigo).resize(150).png().toBuffer(), left: 53, top: 53 }])
    .png()
    .toBuffer();
  const seloData = `image/png;base64,${selo.toString('base64')}`;

  /* ---- Layouts ---- */
  const rodape = (cor) => [
    {
      text: {
        text: 'Safra LIMS · DSM Tecnologia Científica',
        options: { x: MX, y: 7.0, w: 6, h: 0.26, fontSize: 10, color: cor, margin: 0, valign: 'middle' },
      },
    },
  ];
  const sobretitulo = (cor) => ({
    placeholder: {
      options: { name: 'sobretitulo', type: 'body', x: MX, y: 0.42, w: 9.0, h: 0.3, fontSize: 12, bold: true, color: cor, charSpacing: 1.5, margin: 0, valign: 'middle' },
      text: '',
    },
  });
  const titulo = (cor) => ({
    placeholder: {
      options: { name: 'title', type: 'title', x: MX, y: 0.74, w: 9.1, h: 0.72, fontSize: 36, bold: true, color: cor, margin: 0, valign: 'middle', align: 'left' },
      text: '',
    },
  });
  const chamada = (cor) => ({
    placeholder: {
      options: { name: 'chamada', type: 'body', x: MX, y: 1.48, w: 12.13, h: 0.5, fontSize: 16, color: cor, margin: 0, valign: 'top' },
      text: '',
    },
  });
  const numero = (cor) => ({ x: 12.23, y: 7.0, w: 0.5, h: 0.26, fontSize: 10, color: cor, align: 'right', margin: 0 });

  pres.defineSlideMaster({
    title: 'CAPA',
    background: { color: C.text1 },
    objects: [
      { image: { x: MX, y: 0.62, w: 0.6, h: 0.6, data: seloData } },
      // "Safra" e "LIMS" em caixas separadas, com a base das letras alinhada:
      // o layout não aceita trechos de estilos diferentes numa caixa só.
      { text: { text: 'Safra', options: { x: 1.36, y: 0.55, w: 1.3, h: 0.7, fontFace: TEMA.headFontFace, fontSize: 32, color: C.background1, valign: 'bottom', margin: 0 } } },
      { text: { text: 'LIMS', options: { x: 2.36, y: 0.95, w: 1.0, h: 0.26, fontSize: 13, bold: true, color: C.accent5, charSpacing: 3, valign: 'bottom', margin: 0 } } },
      { text: { text: 'Um software', options: { x: MX, y: 6.08, w: 3, h: 0.28, fontSize: 12, color: C.accent4, margin: 0 } } },
      { image: { x: MX, y: 6.4, w: 0.62 * proporcaoLogo, h: 0.62, data: logoDsmData } },
      {
        placeholder: {
          options: { name: 'title', type: 'title', x: MX, y: 1.9, w: 5.75, h: 2.3, fontSize: 40, bold: true, color: C.background1, valign: 'bottom', align: 'left', margin: 0 },
          text: '',
        },
      },
      {
        placeholder: {
          options: { name: 'body', type: 'body', x: MX, y: 4.42, w: 5.6, h: 1.1, fontSize: 18, color: C.accent4, valign: 'top', margin: 0 },
          text: '',
        },
      },
    ],
  });
  pres.defineSlideMaster({
    title: 'CONTEUDO',
    background: { color: C.background2 },
    objects: [sobretitulo(C.accent1), titulo(C.text1), chamada(C.text2), ...rodape(C.text2)],
    slideNumber: numero(C.text2),
  });
  pres.defineSlideMaster({
    title: 'CONTEUDO_SEM_CHAMADA',
    background: { color: C.background2 },
    objects: [sobretitulo(C.accent1), titulo(C.text1), ...rodape(C.text2)],
    slideNumber: numero(C.text2),
  });
  pres.defineSlideMaster({
    title: 'ESCURO',
    background: { color: C.text1 },
    objects: [sobretitulo(C.accent5), titulo(C.background1), chamada(C.accent4), ...rodape(C.accent4)],
    slideNumber: numero(C.accent4),
  });

  /* ---- Peças de composição ---- */
  const sombra = () => ({ type: 'outer', color: COR.dk1, opacity: 0.1, blur: 8, offset: 2, angle: 90 });

  function cartao(s, x, y, w, h, nome, { cor = C.background1, borda = C.accent4, comSombra = true, raio = 0.12, transparencia } = {}) {
    s.addShape(F.roundRect, {
      x, y, w, h,
      rectRadius: raio,
      fill: transparencia === undefined ? { color: cor } : { color: cor, transparency: transparencia },
      line: borda ? { color: borda, width: 0.75 } : { type: 'none' },
      shadow: comSombra ? sombra() : undefined,
      objectName: nome,
    });
  }

  async function iconeEmCirculo(s, nome, x, y, d, { fundo = C.accent1, transparencia = 86, cor = COR.accent1, escala = 0.52 } = {}) {
    s.addShape(F.ellipse, {
      x, y, w: d, h: d,
      fill: transparencia === undefined ? { color: fundo } : { color: fundo, transparency: transparencia },
      line: { type: 'none' },
      objectName: `Ícone ${nome}`,
    });
    const t = d * escala;
    s.addImage({ data: await icone(nome, cor), x: x + (d - t) / 2, y: y + (d - t) / 2, w: t, h: t, altText: '' });
  }

  const texto = (s, conteudo, opcoes) => s.addText(conteudo, { margin: 0, isTextBox: true, ...opcoes });

  /** Coloca uma imagem preparada por moldura() com a parte útil em (x, y, w). */
  function imagem(s, img, x, y, w, alt) {
    const h = w / img.proporcao;
    const f = img.folga * w;
    s.addImage({ path: img.arquivo, x: x - f, y: y - f, w: w + 2 * f, h: h + 2 * f, altText: alt, objectName: alt });
    return { x, y, w, h };
  }
  /** Idem, pela altura. */
  const imagemPorAltura = (s, img, x, y, h, alt) => imagem(s, img, x, y, h * img.proporcao, alt);

  /**
   * Lista de pontos com ícone, título em negrito e uma frase.
   * Estima a altura de cada ponto pelo tamanho do texto e centraliza
   * o bloco na altura disponível.
   */
  async function pontos(s, lista, x, y, w, alturaDisponivel, { escuro = false } = {}) {
    const d = 0.46;
    const recuo = d + 0.18;
    const larguraTexto = w - recuo;
    // Passo igual entre os pontos: o ritmo não depende do tamanho de cada frase.
    const passo = Math.min(1.25, alturaDisponivel / lista.length);
    let yi = y + (alturaDisponivel - passo * lista.length) / 2;
    for (const p of lista) {
      await iconeEmCirculo(s, p.icone, x, yi - 0.04, d, escuro ? { fundo: C.background1, transparencia: 88, cor: COR.accent5 } : {});
      texto(s, p.titulo, { x: x + recuo, y: yi, w: larguraTexto, h: 0.3, fontSize: 16, bold: true, color: escuro ? C.background1 : C.text1, valign: 'top' });
      texto(s, p.texto, { x: x + recuo, y: yi + 0.31, w: larguraTexto, h: passo - 0.4, fontSize: 14, color: escuro ? C.accent4 : C.text2, valign: 'top' });
      yi += passo;
    }
  }

  /** As oito etapas no alto do slide, com a atual em destaque. */
  function trilha(s, atual) {
    const d = 0.3;
    const g = 0.08;
    const n = 8;
    const total = n * d + (n - 1) * g;
    const x0 = DIREITA - total;
    const y0 = 0.42;
    s.addShape(F.line, { x: x0 + d / 2, y: y0 + d / 2, w: total - d, h: 0, line: { color: C.accent4, width: 1.5 }, objectName: 'Trilha das etapas' });
    for (let i = 1; i <= n; i++) {
      const x = x0 + (i - 1) * (d + g);
      const agora = i === atual;
      const feita = i < atual;
      s.addShape(F.ellipse, {
        x, y: y0, w: d, h: d,
        fill: { color: agora ? C.accent1 : C.background1 },
        line: { color: agora || feita ? C.accent1 : C.accent4, width: 1 },
        objectName: `Etapa ${i}`,
      });
      texto(s, String(i), { x, y: y0, w: d, h: d, align: 'center', valign: 'middle', fontSize: 11, bold: true, color: agora ? C.background1 : feita ? C.accent1 : C.text2 });
    }
  }

  const secoes = new Set();
  const novo = (layout, secao) => {
    if (!secoes.has(secao)) {
      pres.addSection({ title: secao });
      secoes.add(secao);
    }
    return pres.addSlide({ masterName: layout, sectionTitle: secao });
  };
  const cabecalho = (s, sobre, tit, cham) => {
    s.addText(sobre, { placeholder: 'sobretitulo' });
    s.addText(tit, { placeholder: 'title' });
    if (cham) s.addText(cham, { placeholder: 'chamada' });
  };

  /* ---- Imagens dos slides ---- */
  const TELA = { largura: 1800 };
  const MINI = { largura: 1000, raio: 16 };
  const RECORTE_CONTEUDO = { left: 560, top: 170, width: 1980, height: 1320 };
  const img = {
    painel: await moldura('painel', 'painel.png', TELA),
    recepcao: await moldura('recepcao', 'recepcao.png', TELA),
    protocolo: await moldura('protocolo', 'protocolo.png', { largura: 1200, raio: 8 }),
    etiquetas: await moldura('etiquetas', 'etiquetas.png', TELA),
    planilha: await moldura('planilha', 'planilha.png', { largura: 2104, raio: 8 }),
    bancada: await moldura('bancada', 'bancada.png', TELA),
    resultados: await moldura('resultados', 'resultados.png', TELA),
    revisao: await moldura('revisao', 'revisao.png', TELA),
    laudo: await moldura('laudo', 'laudo.png', { largura: 1400, raio: 8, recorte: { left: 0, top: 0, width: 1588, height: 1700 }, desbotar: 260 }),
    arquivo: await moldura('arquivo', 'arquivo.png', TELA),
    qualidade: await moldura('qualidade', 'qualidade.png', TELA),
    miniPainel: await moldura('mini-painel', 'painel.png', { ...MINI, recorte: RECORTE_CONTEUDO }),
    miniClientes: await moldura('mini-clientes', 'clientes.png', { ...MINI, recorte: RECORTE_CONTEUDO }),
    miniEquipamentos: await moldura('mini-equipamentos', 'equipamentos.png', { ...MINI, recorte: RECORTE_CONTEUDO }),
    miniEstoque: await moldura('mini-estoque', 'estoque.png', { ...MINI, recorte: RECORTE_CONTEUDO }),
    miniPapeis: await moldura('mini-papeis', 'papeis.png', { largura: 1600, raio: 16, recorte: { left: 560, top: 930, width: 1980, height: 600 } }),
    miniAuditoria: await moldura('mini-auditoria', 'auditoria.png', { largura: 1600, raio: 16, recorte: { left: 560, top: 880, width: 1980, height: 600 } }),
  };

  /* Área útil dos slides de conteúdo, abaixo da chamada. */
  const TOPO = 2.2;
  const BASE = 6.78;
  const ALTURA = BASE - TOPO;
  const LARGURA_TELA = ALTURA * (16 / 10); // 7,33 pol.

  /* Uma etapa: tela de um lado, pontos do outro. */
  async function etapa({ n, sobre, tit, cham, tela, alt, lado = 'direita', lista, notas, extra }) {
    const s = novo('CONTEUDO', 'O fluxo da amostra');
    cabecalho(s, sobre, tit, cham);
    trilha(s, n);
    const larguraTexto = 12.133 - LARGURA_TELA - 0.45;
    if (lado === 'direita') {
      imagem(s, tela, DIREITA - LARGURA_TELA, TOPO, LARGURA_TELA, alt);
      await pontos(s, lista, MX, TOPO, larguraTexto, ALTURA);
    } else {
      imagem(s, tela, MX, TOPO, LARGURA_TELA, alt);
      await pontos(s, lista, DIREITA - larguraTexto, TOPO, larguraTexto, ALTURA);
    }
    if (extra) await extra(s);
    s.addNotes(notas);
    return s;
  }

  /* =========================================================
     ABERTURA
     ========================================================= */

  {
    const s = novo('CAPA', 'Abertura');
    s.addText('Gestão do laboratório, do balcão ao laudo', { placeholder: 'title' });
    s.addText([
      { text: 'Apresentação do Safra LIMS', options: { breakLine: true } },
      { text: DATA_REUNIAO },
    ], { placeholder: 'body' });
    imagem(s, img.painel, DIREITA - 6.15, 1.72, 6.15, 'Painel do Safra LIMS');
    s.addNotes([
      'Bom dia a todos e obrigado pelo tempo de vocês. [Apresente-se e apresente a DSM em uma frase.]',
      '',
      'Hoje vou mostrar o Safra LIMS, o sistema de gestão de laboratório que a DSM Tecnologia Científica desenvolveu para laboratórios de análises agrícolas.',
      '',
      'O roteiro é simples: primeiro uma visão geral; depois o caminho que a amostra faz dentro do laboratório, do balcão até o arquivo; e no final eu abro o sistema e mostro tudo funcionando ao vivo.',
      '',
      'Tempo: uns 20 minutos de slides, 10 de demonstração e o resto para perguntas.',
    ].join('\n'));
  }

  {
    const s = novo('CONTEUDO', 'Abertura');
    cabecalho(s, 'VISÃO GERAL', 'O que é o Safra LIMS',
      'Um sistema para o laboratório inteiro: recepção, bancada, responsável técnico e gestão no mesmo lugar.');
    const cartoes = [
      { icone: 'ScanBarcode', titulo: 'Rastreabilidade de ponta a ponta', texto: 'Cada amostra tem número, etiqueta com código de barras e o histórico de tudo o que aconteceu com ela.' },
      { icone: 'ShieldCheck', titulo: 'Pronto para a ISO/IEC 17025', texto: 'Segregação de funções, controle de qualidade, equipamentos calibrados e auditoria de cada alteração.' },
      { icone: 'Globe', titulo: 'Na nuvem, pelo navegador', texto: 'Nada para instalar: cada pessoa entra com o seu usuário e vê só o que o papel dela permite.' },
      { icone: 'Sprout', titulo: 'Feito para o agro', texto: 'Faixas de interpretação por cultura e recomendação de calagem e adubação no laudo de solo.' },
    ];
    const w = 2.8;
    const g = (12.133 - 4 * w) / 3;
    const y = TOPO;
    const h = 2.85;
    for (const [i, c] of cartoes.entries()) {
      const x = MX + i * (w + g);
      cartao(s, x, y, w, h, `Cartão ${c.titulo}`);
      await iconeEmCirculo(s, c.icone, x + 0.28, y + 0.28, 0.66);
      texto(s, c.titulo, { x: x + 0.28, y: y + 1.12, w: w - 0.56, h: 0.6, fontSize: 17, bold: true, color: C.text1, valign: 'top' });
      texto(s, c.texto, { x: x + 0.28, y: y + 1.74, w: w - 0.56, h: 0.98, fontSize: 14, color: C.text2, valign: 'top' });
    }
    // Grupos de análise do catálogo de fábrica.
    const grupos = ['Solo', 'Foliar', 'Fertilizantes', 'Corretivos', 'Gesso', 'Água e efluentes', 'Bromatologia', 'Sementes',
      'Seiva', 'Nematoides', 'Patologia', 'Produtos biológicos', 'Compostos orgânicos', 'Derivados de cana', 'Cromatografia', 'Terceirizadas'];
    const yRotulo = y + h + 0.32;
    texto(s, [
      { text: '16 grupos de análise ', options: { bold: true, color: C.text1 } },
      { text: 'já vêm no catálogo — e o laboratório acrescenta os seus.', options: { color: C.text2 } },
    ], { x: MX, y: yRotulo, w: 12.13, h: 0.3, fontSize: 14, valign: 'middle' });
    let xc = MX;
    let yc = yRotulo + 0.42;
    for (const nome of grupos) {
      const wc = 0.3 + nome.length * 0.083;
      if (xc + wc > DIREITA + 0.01) { xc = MX; yc += 0.44; }
      s.addShape(F.roundRect, { x: xc, y: yc, w: wc, h: 0.34, rectRadius: 0.17, fill: { color: C.background1 }, line: { color: C.accent4, width: 0.75 }, objectName: `Grupo ${nome}` });
      texto(s, nome, { x: xc, y: yc, w: wc, h: 0.34, fontSize: 12, color: C.accent3, align: 'center', valign: 'middle' });
      xc += wc + 0.12;
    }
    s.addNotes([
      'O Safra LIMS é um sistema para o laboratório inteiro: recepção, bancada, responsável técnico e gestão trabalham no mesmo lugar.',
      '',
      'Quatro ideias resumem o sistema:',
      '• Rastreabilidade: cada amostra tem um número, uma etiqueta com código de barras e o histórico de tudo o que aconteceu com ela.',
      '• Ele já nasce dentro das regras da ISO/IEC 17025: separação de funções, controle de qualidade, equipamentos calibrados e auditoria.',
      '• Roda na nuvem, pelo navegador. Não precisa instalar nada; cada pessoa entra com o seu usuário e vê só o que o papel dela permite.',
      '• É feito para o agro: interpretação por cultura e recomendação de calagem e adubação.',
      '',
      'O catálogo já vem com 16 grupos de análise — solo, foliar, fertilizantes, corretivos, água e outros — e o laboratório acrescenta ou ajusta o que precisar.',
    ].join('\n'));
  }

  /* =========================================================
     O FLUXO DA AMOSTRA
     ========================================================= */

  {
    const s = novo('CONTEUDO_SEM_CHAMADA', 'O fluxo da amostra');
    cabecalho(s, 'FLUXOGRAMA', 'O caminho da amostra');
    // Legenda das linhas, à direita do título.
    {
      const xl = 9.55;
      s.addShape(F.line, { x: xl, y: 0.62, w: 0.5, h: 0, line: { color: C.text2, width: 1.25, endArrowType: 'triangle' }, objectName: 'Legenda fluxo' });
      texto(s, 'fluxo normal', { x: xl + 0.6, y: 0.5, w: 1.3, h: 0.24, fontSize: 11, color: C.text2, valign: 'middle' });
      s.addShape(F.line, { x: xl, y: 0.98, w: 0.5, h: 0, line: { color: C.accent6, width: 1.25, dashType: 'dash', endArrowType: 'triangle' }, objectName: 'Legenda exceção' });
      texto(s, 'exceção', { x: xl + 0.6, y: 0.86, w: 1.3, h: 0.24, fontSize: 11, color: C.accent6, valign: 'middle' });
    }

    const NW = 2.066;
    const G = (12.133 - 5 * NW) / 4;
    const NH = 1.0;
    const sx = (i) => MX + i * (NW + G);
    const cx = (i) => sx(i) + NW / 2;
    const LINHA = [1.8, 3.85, 5.55];
    const cy = (l) => LINHA[l] + NH / 2;
    const DH = 1.2; // altura do losango

    const seta = (x, y, w, h, { excecao = false, inverter = false, ponta = true, nome = 'Seta' } = {}) => s.addShape(F.line, {
      x, y, w, h,
      flipH: inverter,
      line: { color: excecao ? C.accent6 : C.text2, width: 1.25, dashType: excecao ? 'dash' : 'solid', endArrowType: ponta ? 'triangle' : undefined },
      objectName: nome,
    });
    const rotuloSeta = (t, x, y, w, { excecao = false, fundo = false } = {}) => {
      if (fundo) s.addShape(F.rect, { x, y, w, h: 0.24, fill: { color: C.background2 }, line: { type: 'none' }, objectName: `Fundo ${t}` });
      texto(s, t, { x, y, w, h: 0.24, fontSize: 10.5, bold: true, color: excecao ? C.accent6 : C.accent1, align: 'center', valign: 'middle' });
    };

    async function no(i, l, { n, iconeBadge, papel, tit, sub }) {
      const x = sx(i);
      const y = LINHA[l];
      cartao(s, x, y, NW, NH, `Etapa ${n ?? tit}`, { raio: 0.1 });
      const d = 0.34;
      if (n) {
        s.addShape(F.ellipse, { x: x + 0.12, y: y + 0.12, w: d, h: d, fill: { color: C.accent1 }, line: { type: 'none' }, objectName: `Número ${n}` });
        texto(s, String(n), { x: x + 0.12, y: y + 0.12, w: d, h: d, fontSize: 12, bold: true, color: C.background1, align: 'center', valign: 'middle' });
      } else {
        await iconeEmCirculo(s, iconeBadge, x + 0.12, y + 0.12, d, { fundo: C.accent1, transparencia: 0, cor: COR.lt1, escala: 0.56 });
      }
      texto(s, papel, { x: x + 0.54, y: y + 0.12, w: NW - 0.64, h: d, fontSize: 9, bold: true, color: C.accent1, charSpacing: 1, valign: 'middle' });
      texto(s, tit, { x: x + 0.12, y: y + 0.5, w: NW - 0.22, h: 0.26, fontSize: 14, bold: true, color: C.text1, valign: 'middle' });
      texto(s, sub, { x: x + 0.12, y: y + 0.74, w: NW - 0.22, h: 0.22, fontSize: 11, color: C.text2, valign: 'middle' });
    }
    function terminal(i, l, t) {
      s.addShape(F.roundRect, { x: sx(i), y: LINHA[l], w: NW, h: NH, rectRadius: NH / 2, fill: { color: C.text1 }, line: { type: 'none' }, objectName: t });
      texto(s, t, { x: sx(i) + 0.2, y: LINHA[l], w: NW - 0.4, h: NH, fontSize: 14, bold: true, color: C.background1, align: 'center', valign: 'middle' });
    }
    function decisao(i, l, rotulo, linhas) {
      s.addShape(F.diamond, { x: sx(i), y: cy(l) - DH / 2, w: NW, h: DH, fill: { color: C.background1 }, line: { color: C.accent1, width: 1.25 }, shadow: sombra(), objectName: `Decisão ${rotulo}` });
      texto(s, [
        { text: rotulo, options: { fontSize: 9, bold: true, color: C.accent1, charSpacing: 1, breakLine: true } },
        ...linhas.map((t, k) => ({ text: t, options: { fontSize: 12, bold: true, color: C.text1, breakLine: k < linhas.length - 1 } })),
      ], { x: cx(i) - 0.62, y: cy(l) - 0.34, w: 1.24, h: 0.68, align: 'center', valign: 'middle' });
    }

    // Linha 1, da esquerda para a direita: balcão → protocolo → etiquetas → planilha.
    terminal(0, 0, 'Cliente entrega as amostras no balcão');
    decisao(1, 0, 'CONFERÊNCIA', ['Amostra', 'conforme?']);
    await no(2, 0, { n: 1, papel: 'RECEPÇÃO', tit: 'Protocolo do pedido', sub: 'numera pedido e amostras' });
    await no(3, 0, { n: 2, papel: 'RECEPÇÃO', tit: 'Etiquetas', sub: 'código de barras' });
    await no(4, 0, { n: 3, papel: 'ANALISTA', tit: 'Planilha de trabalho', sub: 'uma folha por pacote' });
    seta(sx(0) + NW, cy(0), G, 0, { nome: 'Balcão para conferência' });
    seta(sx(1) + NW, cy(0), G, 0, { nome: 'Conforme para protocolo' });
    rotuloSeta('Sim', sx(1) + NW, cy(0) - 0.3, G);
    seta(sx(2) + NW, cy(0), G, 0, { nome: 'Protocolo para etiquetas' });
    seta(sx(3) + NW, cy(0), G, 0, { nome: 'Etiquetas para planilha' });
    // Não conforme: registra e segue com o protocolo.
    {
      const yb = 3.12;
      const wb = 2.2;
      seta(cx(1), cy(0) + DH / 2, 0, yb - (cy(0) + DH / 2), { excecao: true, nome: 'Não conforme' });
      texto(s, 'Não', { x: cx(1) + 0.1, y: cy(0) + DH / 2 - 0.02, w: 0.5, h: 0.2, fontSize: 10.5, bold: true, color: C.accent6, valign: 'middle' });
      s.addShape(F.roundRect, { x: cx(1) - wb / 2, y: yb, w: wb, h: 0.52, rectRadius: 0.08, fill: { color: C.accent6, transparency: 90 }, line: { color: C.accent6, width: 0.75 }, objectName: 'Não conformidade' });
      texto(s, 'Registra a não conformidade e avisa o cliente', { x: cx(1) - wb / 2 + 0.1, y: yb, w: wb - 0.2, h: 0.52, fontSize: 11, color: C.text1, align: 'center', valign: 'middle' });
      const yr = yb + 0.26;
      seta(cx(1) + wb / 2, yr, cx(2) - (cx(1) + wb / 2), 0, { excecao: true, ponta: false, nome: 'Retorno ao protocolo' });
      seta(cx(2), yr, 0, -(yr - (LINHA[0] + NH)), { excecao: true, nome: 'Retorno ao protocolo, subida' });
    }
    // Virada para a linha 2.
    seta(cx(4), LINHA[0] + NH, 0, LINHA[1] - LINHA[0] - NH, { nome: 'Planilha para bancada' });

    // Linha 2, da direita para a esquerda: bancada → resultados → revisão → laudo → cliente.
    await no(4, 1, { n: 4, papel: 'ANALISTA', tit: 'Análise na bancada', sub: 'leitura do equipamento' });
    await no(3, 1, { n: 5, papel: 'ANALISTA', tit: 'Resultados', sub: 'cálculos automáticos' });
    decisao(2, 1, 'REVISÃO (RT)', ['Resultado', 'aprovado?']);
    s.addShape(F.ellipse, { x: sx(2) + 0.1, y: LINHA[1] - 0.04, w: 0.34, h: 0.34, fill: { color: C.accent1 }, line: { type: 'none' }, objectName: 'Número 6' });
    texto(s, '6', { x: sx(2) + 0.1, y: LINHA[1] - 0.04, w: 0.34, h: 0.34, fontSize: 12, bold: true, color: C.background1, align: 'center', valign: 'middle' });
    await no(1, 1, { n: 7, papel: 'RESP. TÉCNICO', tit: 'Laudo', sub: 'assinado e verificável' });
    await no(0, 1, { iconeBadge: 'Mail', papel: 'ENTREGA', tit: 'Laudo ao cliente', sub: 'PDF por e-mail' });
    seta(sx(3) + NW, cy(1), G, 0, { inverter: true, nome: 'Bancada para resultados' });
    seta(sx(2) + NW, cy(1), G, 0, { inverter: true, nome: 'Resultados para revisão' });
    seta(sx(1) + NW, cy(1), G, 0, { inverter: true, nome: 'Aprovado para laudo' });
    rotuloSeta('Sim', sx(1) + NW, cy(1) - 0.3, G);
    seta(sx(0) + NW, cy(1), G, 0, { inverter: true, nome: 'Laudo para o cliente' });
    // Reprovado: volta para a bancada.
    {
      const yl = 5.2;
      seta(cx(2), cy(1) + DH / 2, 0, yl - (cy(1) + DH / 2), { excecao: true, ponta: false, nome: 'Reprovado' });
      seta(cx(2), yl, cx(4) - cx(2), 0, { excecao: true, ponta: false, nome: 'Reprovado, retorno' });
      seta(cx(4), yl, 0, -(yl - (LINHA[1] + NH)), { excecao: true, nome: 'Reprovado, volta à bancada' });
      rotuloSeta('Não: repetir o ensaio', cx(3) - 0.85, yl - 0.12, 1.7, { excecao: true, fundo: true });
    }
    // Virada para a linha 3.
    seta(cx(0), LINHA[1] + NH, 0, LINHA[2] - LINHA[1] - NH, { nome: 'Cliente para arquivo' });

    // Linha 3: arquivo → guarda → descarte.
    await no(0, 2, { n: 8, papel: 'LABORATÓRIO', tit: 'Arquivo', sub: 'em ordem cronológica' });
    decisao(1, 2, 'GUARDA', ['Prazo', 'vencido?']);
    terminal(2, 2, 'Descarte registrado');
    seta(sx(0) + NW, cy(2), G, 0, { nome: 'Arquivo para guarda' });
    seta(sx(1) + NW, cy(2), G, 0, { nome: 'Vencido para descarte' });
    rotuloSeta('Sim', sx(1) + NW, cy(2) - 0.3, G);
    {
      const yl = 5.22;
      const xv = sx(0) + NW - 0.35;
      seta(cx(1), cy(2) - DH / 2, 0, -(cy(2) - DH / 2 - yl), { excecao: true, ponta: false, nome: 'Guarda em dia' });
      seta(xv, yl, cx(1) - xv, 0, { excecao: true, ponta: false, inverter: true, nome: 'Guarda em dia, retorno' });
      seta(xv, yl, 0, LINHA[2] - yl, { excecao: true, nome: 'Segue guardada' });
      rotuloSeta('Não: segue guardada', xv + 0.12, yl - 0.12, cx(1) - xv - 0.24, { excecao: true, fundo: true });
    }
    // Recado final no canto.
    {
      const x = sx(3);
      const y = LINHA[2];
      const w = DIREITA - x;
      cartao(s, x, y, w, NH, 'Rastreabilidade', { cor: C.accent1, transparencia: 88, borda: null, comSombra: false });
      await iconeEmCirculo(s, 'History', x + 0.25, y + 0.22, 0.56, { fundo: C.background1, transparencia: 0 });
      texto(s, [
        { text: 'Cada passo grava quem fez, quando e o que mudou.', options: { fontSize: 14, bold: true, color: C.text1, breakLine: true } },
        { text: 'É a rastreabilidade que a ISO/IEC 17025 pede.', options: { fontSize: 12, color: C.text2 } },
      ], { x: x + 0.98, y: y + 0.1, w: w - 1.15, h: NH - 0.2, valign: 'middle' });
    }
    s.addNotes([
      'Este é o coração do sistema: o caminho que a amostra faz. A primeira linha é o balcão, a segunda a bancada e a terceira a entrega e a guarda.',
      '',
      'O cliente entrega as amostras no balcão. A recepção confere: se alguma amostra chegou fora do padrão — pouca massa, embalagem danificada —, registra a não conformidade e avisa o cliente; a amostra segue com isso anotado no protocolo.',
      '',
      'Em seguida vem o protocolo do pedido: o sistema gera o número sequencial do pedido e o número sequencial de cada amostra. Daí saem as etiquetas com código de barras e, para a bancada, a planilha de trabalho.',
      '',
      'Na segunda linha, o analista faz a análise — a leitura pode vir direto do equipamento —, lança os resultados e o sistema calcula o resto. O responsável técnico revisa: aprovado, segue para o laudo; reprovado, volta para a bancada para repetir.',
      '',
      'O laudo é assinado e vai para o cliente em PDF. A amostra vai para o arquivo, numa caixa por dia, em ordem cronológica; quando o prazo de guarda vence, o descarte é registrado.',
      '',
      'E cada passo fica gravado: quem fez, quando e o que mudou. Agora vou mostrar cada etapa.',
    ].join('\n'));
  }

  /* ---- Etapa 1: recepção ---- */
  await etapa({
    n: 1,
    sobre: 'ETAPA 1 · RECEPÇÃO',
    tit: 'O pedido nasce no balcão',
    cham: 'A recepção confere as amostras, protocola o pedido e entrega o comprovante ao cliente.',
    tela: img.recepcao,
    alt: 'Tela de recepção de amostras',
    lado: 'direita',
    lista: [
      { icone: 'ClipboardList', titulo: 'Protocolo do pedido', texto: 'Cliente, grupo de análise e quantidade: o sistema gera o nº do pedido e o nº de cada amostra.' },
      { icone: 'ClipboardCheck', titulo: 'Conferência na entrada', texto: 'O roteiro de conferência está na tela; o que vier fora do padrão vira não conformidade registrada.' },
      { icone: 'Printer', titulo: 'Comprovante para o cliente', texto: 'Amostras numeradas, análises, prazo e valor do pedido, impressos na hora.' },
      { icone: 'FlaskConical', titulo: 'Direto para a bancada', texto: 'Os ensaios já entram na fila do laboratório, sem redigitar nada.' },
    ],
    extra: async (s) => {
      // O protocolo impresso, por cima da tela.
      const h = 3.5;
      const w = h * img.protocolo.proporcao;
      imagemPorAltura(s, img.protocolo, DIREITA - w - 0.25, BASE - h - 0.12, h, 'Protocolo do pedido impresso');
    },
    notas: [
      'Tudo começa no balcão. A recepção escolhe o cliente, o grupo de análise — solo, foliar, fertilizante — e a quantidade de amostras, e marca as análises pedidas.',
      '',
      'Ao protocolar, o sistema gera o número do pedido e numera cada amostra em sequência. Os ensaios já entram na fila da bancada: ninguém redigita nada.',
      '',
      'A conferência de entrada está na própria tela, com o procedimento. Se a amostra chegou fora do padrão, a não conformidade é registrada ali mesmo.',
      '',
      'E sai na hora o protocolo do pedido para o cliente levar [mostre a folha à direita]: as amostras numeradas, as análises, o prazo de entrega e o valor do pedido, pela tabela de preços do laboratório.',
    ].join('\n'),
  });

  /* ---- Etapa 2: etiquetas ---- */
  await etapa({
    n: 2,
    sobre: 'ETAPA 2 · ETIQUETAS',
    tit: 'O código de barras vai junto',
    cham: 'Cada amostra recebe etiquetas com o próprio número em código de barras.',
    tela: img.etiquetas,
    alt: 'Tela de etiquetas com código de barras',
    lado: 'esquerda',
    lista: [
      { icone: 'Tags', titulo: 'Uma etiqueta por destino', texto: 'De 1 a 4 por amostra: no saco, no copo da bancada e na caixa do arquivo.' },
      { icone: 'ScanBarcode', titulo: 'É só bipar', texto: 'O leitor bipa a etiqueta em Resultados e no Arquivo e acha a amostra na hora.' },
      { icone: 'Printer', titulo: 'A4 ou impressora térmica', texto: 'Folhas A4 de 3×8 e 2×7 ou etiqueta térmica de 50×25 mm.' },
      { icone: 'RotateCcw', titulo: 'Reimpressão', texto: 'Estragou uma etiqueta? Reimprime só aquela, pela ficha da amostra.' },
    ],
    notas: [
      'Cada amostra recebe a sua etiqueta, com o número em código de barras.',
      '',
      'Dá para imprimir de uma a quatro etiquetas por amostra: uma vai no saco, outra no copo da bancada e outra na caixa do arquivo. Funciona em folha A4 ou em impressora térmica.',
      '',
      'A partir daí ninguém precisa digitar número de amostra: o leitor de código de barras bipa a etiqueta em Resultados e no Arquivo e o sistema acha a amostra na hora. Se uma etiqueta estragar, reimprime só aquela, direto da ficha da amostra.',
    ].join('\n'),
  });

  /* ---- Etapa 3: planilha de trabalho ---- */
  {
    const s = novo('CONTEUDO', 'O fluxo da amostra');
    cabecalho(s, 'ETAPA 3 · PLANILHA DE TRABALHO', 'A corrida impressa para a bancada',
      'O analista leva para a bancada uma folha por pacote de análise, com uma casa para cada leitura.');
    trilha(s, 3);
    const larguraTexto = 3.55;
    const wImg = 12.133 - larguraTexto - 0.45;
    const hImg = wImg / img.planilha.proporcao;
    imagem(s, img.planilha, MX, TOPO + (ALTURA - hImg) / 2, wImg, 'Planilha de trabalho impressa');
    await pontos(s, [
      { icone: 'Sheet', titulo: 'Uma folha por pacote', texto: 'Em paisagem, com uma casa em branco para cada leitura.' },
      { icone: 'Calculator', titulo: 'Calculados hachurados', texto: 'SB, CTC e V% o sistema calcula; ninguém preenche à mão.' },
      { icone: 'Ban', titulo: 'Não pedida em cinza', texto: 'A análise que a amostra não pediu já vem marcada.' },
      { icone: 'ListChecks', titulo: 'Para conferir', texto: 'A versão com os resultados lançados confere a digitação.' },
    ], DIREITA - larguraTexto, TOPO, larguraTexto, ALTURA);
    s.addNotes([
      'Para a bancada, o analista imprime a planilha de trabalho da corrida: uma folha por pacote de análise, em paisagem, com uma casa em branco para cada leitura.',
      '',
      'Repare em dois detalhes: as colunas calculadas — H+Al, SB, CTC, saturação por bases — vêm hachuradas, porque quem calcula é o sistema; e a análise que a amostra não pediu vem em cinza. Assim ninguém preenche o que não deve.',
      '',
      'Depois de lançar, dá para imprimir a mesma planilha com os resultados preenchidos, para conferir o que foi digitado.',
      '',
      'No cabeçalho ficam o número da planilha, quem emitiu, a data da análise, o equipamento e o lote do reagente.',
    ].join('\n'));
  }

  /* ---- Etapa 4: bancada ---- */
  await etapa({
    n: 4,
    sobre: 'ETAPA 4 · BANCADA',
    tit: 'A leitura vem direto do equipamento',
    cham: 'No pHmetro, o sistema acompanha a estabilização e grava a leitura sozinho.',
    tela: img.bancada,
    alt: 'Estação de leitura do pHmetro',
    lado: 'direita',
    lista: [
      { icone: 'Activity', titulo: 'Captura automática', texto: 'Grava quando a leitura estabiliza, com potencial, temperatura e deriva.' },
      { icone: 'Gauge', titulo: 'Calibração conferida', texto: 'Calibração multiponto com tampões, com slope e offset avaliados.' },
      { icone: 'Lock', titulo: 'Vencido não lê', texto: 'Calibração ou verificação vencida bloqueia o aparelho até recalibrar.' },
      { icone: 'Laptop', titulo: 'Conexão serial ou USB', texto: 'Leitura direta no Chrome ou no Edge, e bancada virtual para treino.' },
    ],
    notas: [
      'Aqui é a bancada, com o pHmetro como exemplo. O analista escolhe a amostra na fila e inicia a leitura.',
      '',
      'O sistema acompanha a curva de estabilização e grava sozinho quando a leitura estabiliza, junto com o potencial, a temperatura e a deriva. Nada de anotar no papel e digitar depois. E nas réplicas, se a variação passar do limite do método, o sistema pede para repetir a determinação.',
      '',
      'O equipamento precisa estar calibrado: a calibração é multiponto, com os tampões, e o sistema confere slope e offset. Se a calibração ou a verificação vencer, o aparelho fica bloqueado para leitura até ser recalibrado.',
      '',
      'A conexão é pela porta serial ou USB, no Chrome ou no Edge. E existe uma bancada virtual para treinar a equipe sem o aparelho.',
    ].join('\n'),
  });

  /* ---- Etapa 5: resultados ---- */
  await etapa({
    n: 5,
    sobre: 'ETAPA 5 · RESULTADOS',
    tit: 'Resultados lançados em grade',
    cham: 'O analista bipa o copo ou filtra a corrida e digita na grade, na ordem em que a bancada lê.',
    tela: img.resultados,
    alt: 'Grade de lançamento de resultados',
    lado: 'esquerda',
    lista: [
      { icone: 'ScanBarcode', titulo: 'Corrida pelo código de barras', texto: 'Bipa o copo ou filtra por faixa de amostras, análise e data de entrada.' },
      { icone: 'Table', titulo: 'Grade como a bancada lê', texto: 'Enter e setas andam pela coluna, na ordem das leituras.' },
      { icone: 'Calculator', titulo: 'Calculados na hora', texto: 'SB, CTC, V%, m% e H+Al pelo SMP saem das fórmulas cadastradas.' },
      { icone: 'FileSpreadsheet', titulo: 'Importação', texto: 'Resultados do Excel ou do arquivo do equipamento, sem redigitar.' },
    ],
    notas: [
      'Para lançar os resultados, o analista define a corrida: bipa o copo ou filtra pela faixa de amostras, pela análise e pela data de entrada.',
      '',
      'A grade funciona do jeito que a bancada lê: o Enter e as setas andam pela coluna. Os valores calculados — soma de bases, CTC, V%, m% e o H+Al pelo índice SMP — saem sozinhos, pelas fórmulas cadastradas.',
      '',
      'E se o equipamento exporta planilha ou arquivo, a Importação traz os resultados direto, sem redigitar: o sistema entende o relatório do aparelho e converte a leitura bruta pela curva de calibração.',
    ].join('\n'),
  });

  /* ---- Etapa 6: revisão ---- */
  await etapa({
    n: 6,
    sobre: 'ETAPA 6 · REVISÃO TÉCNICA',
    tit: 'Quem lança não aprova',
    cham: 'O responsável técnico revisa os resultados antes de qualquer laudo sair.',
    tela: img.revisao,
    alt: 'Tela de revisão técnica dos ensaios',
    lado: 'direita',
    lista: [
      { icone: 'ShieldCheck', titulo: 'Segregação de funções', texto: 'Ninguém aprova o próprio resultado, e essa regra não se desliga.' },
      { icone: 'CircleCheck', titulo: 'Aprovação em lote', texto: 'O responsável técnico seleciona e aprova vários ensaios de uma vez.' },
      { icone: 'RotateCcw', titulo: 'Repetir quando preciso', texto: 'Resultado duvidoso volta para a bancada, marcado como em repetição.' },
      { icone: 'FileCheck2', titulo: 'Liberação', texto: 'Amostra com todos os ensaios aprovados segue para o laudo.' },
    ],
    notas: [
      'Antes de qualquer laudo sair, o responsável técnico revisa.',
      '',
      'A regra mais importante: ninguém aprova o próprio resultado. É a segregação de funções que a ISO/IEC 17025 exige, e o sistema não deixa desligar — ela é conferida na tela e no banco de dados.',
      '',
      'O RT vê os ensaios por situação, seleciona e aprova vários de uma vez. Se algum resultado parecer estranho, manda repetir: o ensaio volta para a bancada, marcado como em repetição.',
      '',
      'Quando todos os ensaios de uma amostra estão aprovados, ela é liberada para o laudo.',
    ].join('\n'),
  });

  /* ---- Etapa 7: laudo ---- */
  {
    const s = novo('CONTEUDO', 'O fluxo da amostra');
    cabecalho(s, 'ETAPA 7 · LAUDO', 'Laudo assinado e verificável',
      'Só resultado aprovado entra no laudo, e a assinatura do responsável técnico gera um código de verificação.');
    trilha(s, 7);
    const hImg = ALTURA;
    const wImg = hImg * img.laudo.proporcao;
    const larguraTexto = 12.133 - LARGURA_TELA - 0.45;
    imagemPorAltura(s, img.laudo, DIREITA - LARGURA_TELA + (LARGURA_TELA - wImg) / 2, TOPO, hImg, 'Laudo de análise de solo');
    await pontos(s, [
      { icone: 'FileCheck2', titulo: 'Só o que foi aprovado', texto: 'Resultado, unidade, método, incerteza e interpretação por faixa.' },
      { icone: 'PenLine', titulo: 'Assinatura do RT', texto: 'Ao assinar, o laudo ganha um código de verificação pública.' },
      { icone: 'Sprout', titulo: 'Recomendação no solo', texto: 'Calagem e adubação em anexo, com a assinatura do agrônomo.' },
      { icone: 'Send', titulo: 'PDF e e-mail', texto: 'Sai em PDF com o número do laudo e vai por e-mail ao cliente.' },
    ], MX, TOPO, larguraTexto, ALTURA);
    s.addNotes([
      'No laudo só entra resultado aprovado: com unidade, método, incerteza e a interpretação por faixa — baixo, médio, alto —, de acordo com a cultura.',
      '',
      'O responsável técnico assina e emite. Nessa hora o sistema gera um código de verificação: com ele, qualquer pessoa confere a autenticidade do laudo.',
      '',
      'Para solo, dá para anexar a recomendação de calagem e adubação pelas tabelas de referência — CFSEMG, Boletim 100, Cerrado —, com a assinatura do agrônomo separada da do laudo.',
      '',
      'O laudo sai em PDF, já com o número, e vai por e-mail para o cliente. [Na demonstração o envio de e-mail é simulado.] O modelo muda por matriz: analítico para fertilizantes, tecido vegetal para foliar; resultado abaixo do limite de quantificação sai como "< LQ".',
    ].join('\n'));
  }

  /* ---- Etapa 8: arquivo ---- */
  await etapa({
    n: 8,
    sobre: 'ETAPA 8 · ARQUIVO',
    tit: 'A contraprova guardada em ordem',
    cham: 'Depois do laudo, a amostra vai para o arquivo com a etiqueta, em caixas por dia de entrada.',
    tela: img.arquivo,
    alt: 'Arquivo de amostras em ordem cronológica',
    lado: 'esquerda',
    lista: [
      { icone: 'Archive', titulo: 'Caixa do dia', texto: 'Uma caixa por matriz e por dia de entrada, da mais antiga para a mais nova.' },
      { icone: 'CalendarClock', titulo: 'Prazo de guarda', texto: 'Solo 90 dias, foliar 30, fertilizantes 180; aviso na última semana.' },
      { icone: 'Trash2', titulo: 'Descarte registrado', texto: 'Caixa vencida tem o descarte registrado com data; o histórico fica.' },
      { icone: 'Search', titulo: 'Localizar amostra', texto: 'Bipa a etiqueta e o sistema diz em que caixa ela está.' },
    ],
    notas: [
      'Depois do laudo, a amostra não some: ela vai para o arquivo com a etiqueta, como contraprova.',
      '',
      'O arquivo é organizado em caixas por matriz e por dia de entrada — SOL-20261210, por exemplo, é a caixa de solo do dia 10 de dezembro — e o sistema mostra as caixas em ordem cronológica, da mais antiga para a mais nova.',
      '',
      'Cada caixa tem prazo de guarda. O padrão é 90 dias para solo, 30 para foliar e perecíveis e 180 para fertilizantes e corretivos — e a gente ajusta para a rotina de vocês na implantação. Na última semana a caixa avisa que vai vencer; vencida, registra-se o descarte com a data, e o histórico continua.',
      '',
      'E se o cliente pedir a contraprova, é só bipar a etiqueta: o sistema diz em que caixa a amostra está.',
    ].join('\n'),
  });

  /* =========================================================
     GESTÃO E CONTROLE
     ========================================================= */

  {
    const s = novo('CONTEUDO', 'Gestão e controle');
    cabecalho(s, 'QUALIDADE ANALÍTICA', 'A bancada estável e certa',
      'Os dois controles que a acreditação cobra, acompanhados no próprio sistema.');
    imagem(s, img.qualidade, MX, TOPO, LARGURA_TELA, 'Carta de controle de Levey-Jennings');
    const x = MX + LARGURA_TELA + 0.45;
    const w = DIREITA - x;
    const h = (ALTURA - 0.3) / 2;
    const blocos = [
      {
        icone: 'Activity', titulo: 'Controle interno', sub: 'A bancada está estável?',
        texto: [
          { text: 'Carta de Levey-Jennings do material de referência, com as regras de Westgard: 1', options: {} },
          { text: '3s', options: { subscript: true } }, { text: ', 2', options: {} }, { text: '2s', options: { subscript: true } },
          { text: ', R', options: {} }, { text: '4s', options: { subscript: true } }, { text: ', 4', options: {} }, { text: '1s', options: { subscript: true } },
          { text: ' e 10', options: {} }, { text: 'x', options: { subscript: true } }, { text: '.', options: {} },
        ],
      },
      { icone: 'Target', titulo: 'Proficiência', sub: 'A bancada está certa?', texto: "Rodadas interlaboratoriais (PAQLF/Embrapa, IAC) com z, z' e En calculados para cada ensaio." },
    ];
    for (const [i, b] of blocos.entries()) {
      const y = TOPO + i * (h + 0.3);
      cartao(s, x, y, w, h, b.titulo);
      await iconeEmCirculo(s, b.icone, x + 0.28, y + 0.28, 0.56);
      texto(s, b.titulo, { x: x + 1.0, y: y + 0.26, w: w - 1.2, h: 0.32, fontSize: 18, bold: true, color: C.text1, valign: 'middle' });
      texto(s, b.sub, { x: x + 1.0, y: y + 0.58, w: w - 1.2, h: 0.28, fontSize: 14, italic: true, color: C.accent1, valign: 'middle' });
      texto(s, b.texto, { x: x + 0.28, y: y + 1.02, w: w - 0.56, h: h - 1.2, fontSize: 14, color: C.text2, valign: 'top' });
    }
    s.addNotes([
      'Além do fluxo da amostra, o sistema cuida da qualidade analítica, que é o que a acreditação cobra.',
      '',
      'O controle interno usa a carta de Levey-Jennings do material de referência com as regras de Westgard. Ele responde: a bancada está estável?',
      '',
      'A proficiência registra as rodadas interlaboratoriais — PAQLF da Embrapa, IAC — e calcula o z-score de cada ensaio: até 2 é satisfatório, entre 2 e 3 questionável, a partir de 3 insatisfatório. Três rodadas seguidas do mesmo lado do valor designado acusam viés do método. Ele responde: a bancada está certa?',
    ].join('\n'));
  }

  {
    const s = novo('CONTEUDO', 'Gestão e controle');
    cabecalho(s, 'GESTÃO', 'Gestão do dia a dia',
      'Prazos, clientes, equipamentos e reagentes acompanhados junto com as amostras.');
    const colunas = [
      { img: img.miniPainel, titulo: 'Painel', texto: 'Amostras em análise, fila da bancada e alerta de prazo estourado.' },
      { img: img.miniClientes, titulo: 'Clientes', texto: 'Carteira com o histórico de amostras e laudos de cada cliente.' },
      { img: img.miniEquipamentos, titulo: 'Equipamentos', texto: 'Calibração, manutenção preventiva e vida útil do eletrodo.' },
      { img: img.miniEstoque, titulo: 'Estoque', texto: 'Reagentes por lote e validade, nível mínimo e produtos controlados.' },
    ];
    const gx = 0.5;
    const gy = 0.32;
    const wCelula = (12.133 - gx) / 2;
    const hImg = (ALTURA - gy) / 2;
    const wImg = hImg * colunas[0].img.proporcao;
    for (const [i, c] of colunas.entries()) {
      const x = MX + (i % 2) * (wCelula + gx);
      const y = TOPO + Math.floor(i / 2) * (hImg + gy);
      imagem(s, c.img, x, y, wImg, `Tela de ${c.titulo}`);
      const xt = x + wImg + 0.3;
      const wt = wCelula - wImg - 0.3;
      texto(s, c.titulo, { x: xt, y: y + 0.12, w: wt, h: 0.36, fontSize: 18, bold: true, color: C.text1, valign: 'middle' });
      texto(s, c.texto, { x: xt, y: y + 0.56, w: wt, h: hImg - 0.7, fontSize: 14, color: C.text2, valign: 'top' });
    }
    s.addNotes([
      'Para quem gerencia o laboratório: o Painel mostra as amostras em análise, a fila da bancada e avisa quando alguma amostra passou do prazo de entrega combinado.',
      '',
      'Os clientes ficam numa carteira, com o histórico de amostras e laudos de cada um.',
      '',
      'Os equipamentos têm o controle metrológico: calibração, manutenção preventiva e até a vida útil do eletrodo.',
      '',
      'E o estoque controla reagentes e padrões por lote e validade, avisa o que está abaixo do mínimo e separa os produtos controlados pela Polícia Federal e pelo Exército.',
    ].join('\n'));
  }

  {
    const s = novo('CONTEUDO', 'Gestão e controle');
    cabecalho(s, 'DO JEITO DO SEU LABORATÓRIO', 'Configurável, sem programação',
      'O catálogo vem pronto; o que muda de um laboratório para outro o próprio laboratório ajusta.');
    const itens = [
      { icone: 'Package', titulo: 'Pacotes de análise', texto: 'Elementos, prazo e preço' },
      { icone: 'FlaskConical', titulo: 'Métodos e curvas', texto: 'Metodologia e curva analítica' },
      { icone: 'Sprout', titulo: 'Interpretação', texto: 'Faixas por elemento e cultura' },
      { icone: 'Calculator', titulo: 'Fórmulas', texto: 'SB, CTC, V% e outros calculados' },
      { icone: 'FileText', titulo: 'Modelos de laudo', texto: 'Analítico, foliar ou genérico' },
      { icone: 'Wheat', titulo: 'Recomendação', texto: 'Tabelas, alvos por cultura e doses' },
    ];
    const colunas = 3;
    const wq = 2.42;
    const hq = 2.0;
    const gq = 0.3;
    for (const [i, it] of itens.entries()) {
      const x = MX + (i % colunas) * (wq + gq);
      const y = TOPO + Math.floor(i / colunas) * (hq + gq) + 0.07;
      cartao(s, x, y, wq, hq, it.titulo);
      await iconeEmCirculo(s, it.icone, x + 0.26, y + 0.26, 0.56);
      texto(s, it.titulo, { x: x + 0.26, y: y + 0.98, w: wq - 0.4, h: 0.34, fontSize: 16, bold: true, color: C.text1, valign: 'middle' });
      texto(s, it.texto, { x: x + 0.26, y: y + 1.34, w: wq - 0.4, h: 0.5, fontSize: 14, color: C.text2, valign: 'top' });
    }
    const xd = MX + colunas * (wq + gq) + 0.15;
    const wd = DIREITA - xd;
    const lados = [
      { icone: 'FileSpreadsheet', titulo: 'Importação', texto: 'Resultados direto da planilha do Excel ou do arquivo que o equipamento exporta, com um modelo salvo para cada aparelho.' },
      { icone: 'MessageCircleQuestion', titulo: 'Assistente de ajuda', texto: 'A pessoa pergunta em português — “como imprimo as etiquetas?” — e o assistente explica o caminho na tela.' },
    ];
    const hd = (2 * hq + gq - 0.3) / 2;
    for (const [i, l] of lados.entries()) {
      const y = TOPO + 0.07 + i * (hd + 0.3);
      cartao(s, xd, y, wd, hd, l.titulo, { cor: C.accent1, transparencia: 90, borda: null, comSombra: false });
      await iconeEmCirculo(s, l.icone, xd + 0.26, y + 0.24, 0.5, { fundo: C.background1, transparencia: 0 });
      texto(s, l.titulo, { x: xd + 0.9, y: y + 0.24, w: wd - 1.1, h: 0.5, fontSize: 16, bold: true, color: C.text1, valign: 'middle' });
      texto(s, l.texto, { x: xd + 0.26, y: y + 0.88, w: wd - 0.5, h: hd - 1.0, fontSize: 14, color: C.text2, valign: 'top' });
    }
    s.addNotes([
      'Uma pergunta comum é: o sistema se adapta ao nosso laboratório? Sim, e sem programação.',
      '',
      'O catálogo já vem pronto, e tudo o que muda de um laboratório para outro fica em Cadastros: os pacotes de análise com prazo e preço, os métodos e as curvas analíticas, as faixas de interpretação por cultura, as fórmulas dos calculados, os modelos de laudo e as tabelas de recomendação.',
      '',
      'Os resultados podem vir do Excel ou do arquivo que o equipamento exporta, com um modelo de importação salvo para cada aparelho.',
      '',
      'E dentro do sistema tem um assistente de ajuda: a pessoa pergunta em português, por exemplo “como eu imprimo as etiquetas?”, e ele explica o caminho.',
    ].join('\n'));
  }

  {
    const s = novo('CONTEUDO', 'Gestão e controle');
    cabecalho(s, 'SEGURANÇA E RASTREABILIDADE', 'Acesso por papel e auditoria',
      'Cada pessoa enxerga e faz só o que o papel dela permite, e tudo o que muda fica registrado.');
    const larguraTexto = 12.133 - LARGURA_TELA - 0.45;
    await pontos(s, [
      { icone: 'Users', titulo: 'Papéis prontos', texto: 'Administrador, responsável técnico, analista, recepção e comercial.' },
      { icone: 'BadgeCheck', titulo: 'Habilitação por análise', texto: 'A ficha do analista registra as análises habilitadas; o CRQ do RT sai no laudo.' },
      { icone: 'History', titulo: 'Auditoria', texto: 'Quem fez o quê e quando, com exportação em planilha.' },
      { icone: 'Eye', titulo: 'Ver como', texto: 'Mostra a tela de cada papel, para treinar e conferir acessos.' },
    ], MX, TOPO, larguraTexto, ALTURA);
    const hMini = (ALTURA - 0.35) / 2;
    const wMini = Math.min(LARGURA_TELA, hMini * img.miniPapeis.proporcao);
    const xMini = DIREITA - wMini;
    imagem(s, img.miniPapeis, xMini, TOPO, wMini, 'Matriz de papéis e permissões');
    imagem(s, img.miniAuditoria, xMini, BASE - wMini / img.miniAuditoria.proporcao, wMini, 'Registro de auditoria');
    s.addNotes([
      'Cada pessoa enxerga e faz só o que o papel dela permite. O sistema vem com os papéis prontos — administrador, responsável técnico, analista de bancada, recepção e comercial — e a matriz de permissões pode ser ajustada [tela de cima].',
      '',
      'Na ficha de cada pessoa da bancada ficam as análises em que ela está habilitada. E o CRQ do responsável técnico sai impresso no laudo, junto com a assinatura.',
      '',
      'Tudo o que muda fica na auditoria [tela de baixo]: quem fez, o quê e quando, e dá para exportar.',
      '',
      'E o "Ver como" mostra a tela de cada papel — útil para treinar a equipe e conferir os acessos.',
    ].join('\n'));
  }

  /* =========================================================
     ENCERRAMENTO
     ========================================================= */

  {
    const s = novo('ESCURO', 'Encerramento');
    cabecalho(s, 'DEMONSTRAÇÃO', 'Agora, ao vivo no sistema',
      'Um pedido novo, do balcão ao arquivo, em cerca de dez minutos.');
    const paradas = [
      { icone: 'ClipboardList', titulo: 'Recepção', texto: 'Protocolar um pedido com 4 amostras e imprimir o comprovante.' },
      { icone: 'Tags', titulo: 'Etiquetas e planilha', texto: 'Duas etiquetas por amostra e a planilha de trabalho.' },
      { icone: 'Table', titulo: 'Resultados e revisão', texto: 'Lançar como analista e aprovar como responsável técnico.' },
      { icone: 'Archive', titulo: 'Laudo e arquivo', texto: 'Assinar o laudo e achar a amostra na caixa do arquivo.' },
    ];
    const w = 2.8;
    const g = (12.133 - 4 * w) / 3;
    const y = TOPO + 0.1;
    const h = 2.6;
    for (const [i, p] of paradas.entries()) {
      const x = MX + i * (w + g);
      cartao(s, x, y, w, h, p.titulo, { cor: C.background1, transparencia: 92, borda: null, comSombra: false });
      s.addShape(F.ellipse, { x: x + 0.28, y: y + 0.28, w: 0.5, h: 0.5, fill: { color: C.accent5 }, line: { type: 'none' }, objectName: `Parada ${i + 1}` });
      texto(s, String(i + 1), { x: x + 0.28, y: y + 0.28, w: 0.5, h: 0.5, fontSize: 16, bold: true, color: C.text1, align: 'center', valign: 'middle' });
      s.addImage({ data: await icone(p.icone, COR.accent5), x: x + w - 0.7, y: y + 0.33, w: 0.4, h: 0.4, altText: '' });
      texto(s, p.titulo, { x: x + 0.28, y: y + 1.0, w: w - 0.5, h: 0.36, fontSize: 18, bold: true, color: C.background1, valign: 'middle' });
      texto(s, p.texto, { x: x + 0.28, y: y + 1.44, w: w - 0.5, h: 1.0, fontSize: 14, color: C.accent4, valign: 'top' });
    }
    const yl = y + h + 0.45;
    s.addImage({ data: await icone('Globe', COR.accent5), x: MX, y: yl + 0.06, w: 0.46, h: 0.46, altText: '' });
    texto(s, LINK_DEMO, { x: MX + 0.66, y: yl, w: 6, h: 0.58, fontSize: 28, bold: true, color: C.background1, valign: 'middle', hyperlink: { url: `https://${LINK_DEMO}` } });
    texto(s, 'Laboratório de demonstração, com dados fictícios. Fica aberto para vocês testarem depois.', { x: MX + 0.66, y: yl + 0.62, w: 9, h: 0.3, fontSize: 14, color: C.accent4, valign: 'middle' });
    s.addNotes([
      'Agora eu abro o sistema e faço o caminho completo de uma amostra. Os dados são de um laboratório fictício.',
      '',
      'ROTEIRO (cerca de 10 minutos):',
      '1. Recepção → Novo protocolo: cliente, grupo Solo, 4 amostras, marque as análises → Protocolar lote → Imprimir protocolo.',
      '2. Etiquetas → busque o cliente → Por amostra: 2× → Imprimir.',
      '3. Clique no seu nome (canto superior direito) → Operar como → Ricardo (analista de bancada).',
      '4. Resultados → informe a amostra inicial e a final do pedido → Pesquisar → Planilha de trabalho (mostre e feche) → aba Lançamento → digite os valores → Gravar. Mostre os calculados aparecendo.',
      '5. Operar como → Helena (responsável técnica) → Revisão → busque o cliente → selecione → Aprovar selecionados.',
      '6. Laudos → abra o laudo do cliente → Assinar e emitir → Imprimir / salvar PDF.',
      '7. Arquivo → Localizar amostra: digite o número de uma das amostras.',
      '',
      'DICAS:',
      '• Se tentar aprovar com o mesmo usuário que lançou, o sistema bloqueia: é a segregação de funções. Dá para mostrar isso de propósito.',
      '• A leitura no pHmetro (menu Bancada) leva cerca de um minuto para estabilizar; se o tempo estiver curto, mostre só no slide.',
      '• Os dados ficam guardados no navegador. Para começar limpo: Configurações → aba Dados → Recomeçar a demonstração.',
    ].join('\n'));
  }

  {
    const s = novo('CONTEUDO', 'Encerramento');
    cabecalho(s, 'PRÓXIMOS PASSOS', 'Como começamos',
      'Uma implantação em quatro etapas, com os dados e o jeito de trabalhar do laboratório de vocês.');
    const passos = [
      { icone: 'ClipboardList', titulo: 'Levantamento', texto: 'Análises, métodos, modelos de laudo, equipamentos e a rotina de cada setor.' },
      { icone: 'Settings', titulo: 'Configuração', texto: 'Catálogo, preços, faixas de interpretação, usuários e papéis.' },
      { icone: 'GraduationCap', titulo: 'Treinamento', texto: 'Recepção, bancada e responsável técnico, cada um na sua tela.' },
      { icone: 'Rocket', titulo: 'Início da operação', texto: 'O laboratório rodando no Safra LIMS, com a DSM por perto.' },
    ];
    const w = 2.8;
    const g = (12.133 - 4 * w) / 3;
    const yC = TOPO + 0.55;
    const d = 0.9;
    s.addShape(F.line, { x: MX + w / 2, y: yC + d / 2, w: 3 * (w + g), h: 0, line: { color: C.accent4, width: 2 }, objectName: 'Linha do tempo' });
    for (const [i, p] of passos.entries()) {
      const x = MX + i * (w + g);
      s.addShape(F.ellipse, { x: x + w / 2 - d / 2, y: yC, w: d, h: d, fill: { color: C.accent1 }, line: { color: C.background2, width: 4 }, objectName: `Passo ${i + 1}` });
      s.addImage({ data: await icone(p.icone, COR.lt1), x: x + w / 2 - 0.24, y: yC + d / 2 - 0.24, w: 0.48, h: 0.48, altText: '' });
      texto(s, `${i + 1}. ${p.titulo}`, { x, y: yC + d + 0.3, w, h: 0.4, fontSize: 18, bold: true, color: C.text1, align: 'center', valign: 'middle' });
      texto(s, p.texto, { x: x + 0.1, y: yC + d + 0.78, w: w - 0.2, h: 0.85, fontSize: 14, color: C.text2, align: 'center', valign: 'top' });
    }
    {
      const y = 5.72;
      const h = 1.02;
      cartao(s, MX, y, 12.133, h, 'Para o levantamento', { cor: C.accent1, transparencia: 90, borda: null, comSombra: false });
      await iconeEmCirculo(s, 'FolderOpen', MX + 0.28, y + (h - 0.56) / 2, 0.56, { fundo: C.background1, transparencia: 0 });
      texto(s, [
        { text: 'Para o levantamento, ajuda ter em mãos:', options: { bold: true, color: C.text1, breakLine: true } },
        { text: 'a lista de análises e métodos, um laudo atual de cada matriz e a relação de equipamentos da bancada.', options: { color: C.text2 } },
      ], { x: MX + 1.1, y, w: 12.133 - 1.4, h, fontSize: 15, valign: 'middle' });
    }
    s.addNotes([
      'Para começar, a proposta é uma implantação em quatro etapas.',
      '',
      'Primeiro um levantamento: as análises que vocês fazem, os métodos, os modelos de laudo, os equipamentos e a rotina de cada setor.',
      '',
      'Depois a configuração do sistema com os dados de vocês: catálogo, preços, faixas de interpretação, usuários e papéis.',
      '',
      'Em seguida o treinamento da recepção, da bancada e do responsável técnico, cada um na sua tela.',
      '',
      'E aí o laboratório começa a operar no Safra LIMS, com a gente por perto nas primeiras semanas.',
      '',
      'Para o levantamento andar rápido, peça a lista de análises e métodos, um laudo atual de cada matriz e a relação de equipamentos. [Combine aqui a data da próxima conversa.]',
    ].join('\n'));
  }

  {
    const s = novo('ESCURO', 'Encerramento');
    s.addText('OBRIGADO', { placeholder: 'sobretitulo' });
    s.addText('Perguntas?', { placeholder: 'title' });
    s.addText('Fico à disposição. A demonstração continua aberta para vocês testarem com calma.', { placeholder: 'chamada' });
    const linhas = [
      { icone: 'Phone', texto: contatos.telefone },
      { icone: 'Mail', texto: contatos.email, link: `mailto:${contatos.email}` },
      { icone: 'Globe', texto: contatos.site, link: `https://${contatos.site}` },
      { icone: 'MonitorPlay', texto: LINK_DEMO, link: `https://${LINK_DEMO}`, nota: 'demonstração' },
    ];
    for (const [i, l] of linhas.entries()) {
      const y = 2.75 + i * 0.78;
      s.addShape(F.ellipse, { x: MX, y, w: 0.56, h: 0.56, fill: { color: C.background1, transparency: 88 }, line: { type: 'none' }, objectName: `Contato ${i + 1}` });
      s.addImage({ data: await icone(l.icone, COR.accent5), x: MX + 0.14, y: y + 0.14, w: 0.28, h: 0.28, altText: '' });
      texto(s, [
        { text: l.texto, options: { fontSize: 20, bold: true, color: C.background1, hyperlink: l.link ? { url: l.link } : undefined } },
        ...(l.nota ? [{ text: `  ${l.nota}`, options: { fontSize: 14, color: C.accent4 } }] : []),
      ], { x: MX + 0.8, y, w: 6.5, h: 0.56, valign: 'middle' });
    }
    // A marca, à direita.
    const xm = 8.3;
    s.addImage({ data: seloData, x: xm, y: 2.9, w: 0.9, h: 0.9, altText: 'Safra LIMS' });
    texto(s, [
      { text: 'Safra', options: { fontFace: TEMA.headFontFace, fontSize: 48, color: C.background1 } },
      { text: '  LIMS', options: { fontSize: 18, bold: true, color: C.accent5, charSpacing: 3 } },
    ], { x: xm + 1.12, y: 2.82, w: 3.4, h: 1.06, valign: 'middle' });
    texto(s, 'Um software', { x: xm, y: 4.5, w: 3, h: 0.3, fontSize: 13, color: C.accent4 });
    s.addImage({ data: logoDsmData, x: xm, y: 4.86, w: 0.9 * proporcaoLogo, h: 0.9, altText: 'DSM Tecnologia Científica' });
    s.addNotes([
      'Obrigado! Fico à disposição para perguntas.',
      '',
      'O endereço da demonstração continua aberto para vocês testarem com calma, e os nossos contatos estão na tela.',
      '',
      '[Antes de encerrar, combine o próximo passo: data do levantamento ou o envio da proposta.]',
    ].join('\n'));
  }

  await pres.writeFile({ fileName: ARQUIVO });
  await aplicarTema(ARQUIVO, TEMA);
  console.log('Pronto:', ARQUIVO);
}

/**
 * pptxgenjs grava a paleta padrão do Office no tema; aqui ela vira a
 * da marca, para as cores do deck seguirem o tema ao ser editado.
 * Usa o aplicador do pacote de habilidades quando disponível.
 */
async function aplicarTema(arquivo, tema) {
  const habilidade = process.env.PPTX_SKILL && path.join(process.env.PPTX_SKILL, 'scripts', 'apply_theme.js');
  if (habilidade && fs.existsSync(habilidade)) {
    await require(habilidade).applyTheme(arquivo, tema);
    return;
  }
  const JSZip = require(require.resolve('jszip', { paths: [path.dirname(require.resolve('pptxgenjs'))] }));
  const zip = await JSZip.loadAsync(fs.readFileSync(arquivo));
  const parte = 'ppt/theme/theme1.xml';
  const xml = await zip.file(parte).async('string');
  const vagas = ['dk1', 'lt1', 'dk2', 'lt2', 'accent1', 'accent2', 'accent3', 'accent4', 'accent5', 'accent6', 'hlink', 'folHlink'];
  const esquema = `<a:clrScheme name="${tema.name}">${vagas.map((k) => `<a:${k}><a:srgbClr val="${tema.colors[k]}"/></a:${k}>`).join('')}</a:clrScheme>`;
  zip.file(parte, xml.replace(/<a:clrScheme\b[\s\S]*?<\/a:clrScheme>/, esquema));
  fs.writeFileSync(arquivo, await zip.generateAsync({ type: 'nodebuffer', compression: 'DEFLATE' }));
}

montar().catch((erro) => {
  console.error(erro);
  process.exit(1);
});
