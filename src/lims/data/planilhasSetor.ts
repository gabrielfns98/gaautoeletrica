/* ============================================================
   SAFRA LIMS — planilhas do setor

   O laboratório não imprime uma planilha por amostra: cada amostra
   ganha um número, e o setor imprime a SUA planilha em branco. O
   responsável escreve à mão o número da amostra e marca na linha as
   análises que ela vai fazer. Estes são os formulários de controle
   do setor de fertilizantes, como o laboratório os usa (PLANILHA
   CONTROLE FERTILIZANTES): as mesmas análises, as mesmas colunas e
   o mesmo número de linhas por folha.

   No foliar, o formulário é o da matéria seca (PLANILHA RESULTADOS
   FOLIAR): pesos antes e depois da estufa, umidade e matéria seca.
   Ele cobre só a secagem; os nutrientes continuam na folha por pacote.

   O rodapé de rastreabilidade (balança, MP-AES, padrões, soluções)
   sai com as casas para preencher. TAG, lote e validade não moram
   aqui: mudam a cada calibração e a cada frasco aberto, e escritos
   no código ficariam velhos — e errados — no papel.
   ============================================================ */

import type { GrupoAnaliseId } from '../types';

/** Uma análise do formulário e as casas que a bancada preenche para ela. */
export interface GrupoColunas {
  /** "N", "P₂O₅ TOTAL"; sem rótulo, as colunas sobem para o cabeçalho */
  rotulo?: string;
  colunas: string[];
}

/**
 * Uma tabela do rodapé. Com `itens`, a primeira coluna já sai
 * escrita (o elemento do padrão, o nome da solução); sem, saem
 * `linhas` em branco.
 */
export interface TabelaRodape {
  titulo: string;
  colunas: string[];
  itens?: string[];
  linhas?: number;
}

export interface FormularioSetor {
  titulo: string;
  /** as colunas que identificam a amostra, escritas à mão */
  identificacao: string[];
  grupos: GrupoColunas[];
  /** linhas por folha, como no formulário do laboratório */
  linhas: number;
  /** o que vai escrito na primeira casa de cada linha, quando a folha traz */
  rotulosLinha?: string[];
  rodape: TabelaRodape[];
}

export interface PlanilhaSetor {
  id: string;
  grupoId: GrupoAnaliseId;
  /** como aparece na lista de escolha */
  nome: string;
  orientacao: 'paisagem' | 'retrato';
  /** um formulário, ou dois lado a lado na mesma folha */
  formularios: FormularioSetor[];
  /**
   * O formulário cobre uma etapa, não as análises do setor: sai junto
   * com a folha em branco de cada pacote, em vez de substituí-las.
   */
  complementar?: boolean;
}

/* ---------------- Rodapés que se repetem ---------------- */

const balanca = (colunas = ['TAG', 'CALIB.', 'VAL.'], linhas = 2): TabelaRodape =>
  ({ titulo: 'BALANÇA', colunas, linhas });
const mpAes: TabelaRodape = { titulo: 'MP-AES 4210', colunas: ['TAG', 'VAL. CALIB.', 'VAL. VERIF.'], linhas: 2 };
const padroes = (itens: string[], titulo = 'PADRÃO 1000 PPM'): TabelaRodape =>
  ({ titulo, colunas: ['ELEMENTO', 'LOTE', 'VALIDADE'], itens });
const solucaoCurva = (itens: string[]): TabelaRodape =>
  ({ titulo: 'SOLUÇÃO PADRÃO CURVA', colunas: ['ELEMENTO', 'DATA', 'VALIDADE'], itens });
const solucaoPreparada = (titulo: string): TabelaRodape =>
  ({ titulo, colunas: ['DATA', 'VALIDADE'], linhas: 1 });

/** Massa, alíquota, fator e resultado: o miolo dos formulários de MP-AES. */
const porAliquota = (rotulo: string, resultado = '%', massa = 'm(a)/250'): GrupoColunas =>
  ({ rotulo, colunas: [massa, 'Aliq.', 'Fc', resultado] });
/** O mesmo, com a leitura (L) do espectrofotômetro antes do resultado. */
const porLeitura = (rotulo: string, massa = 'm(a)/250'): GrupoColunas =>
  ({ rotulo, colunas: [massa, 'Aliq.', 'Fc', 'L', '%'] });

const PRODUTO = ['Nº', 'PRODUTO'];
const AMOSTRA = ['Nº', 'AMOSTRA'];

/* ---------------- Fertilizantes ---------------- */

export const PLANILHAS_SETOR: PlanilhaSetor[] = [
  {
    id: 'fert-npk', grupoId: 'fertilizantes', nome: 'NPK', orientacao: 'paisagem',
    formularios: [{
      titulo: 'PLANILHA DE RESULTADOS NPK',
      identificacao: PRODUTO,
      grupos: [
        { rotulo: 'N', colunas: ['m(a)', 'Vg', '%'] },
        porLeitura('P₂O₅ TOTAL'),
        porLeitura('P₂O₅ CNA'),
        porLeitura('P₂O₅ H₂O'),
        porAliquota('K₂O H₂O'),
      ],
      linhas: 21,
      rodape: [
        balanca(),
        { titulo: 'BURETA', colunas: ['TAG', 'CALIB.', 'VAL.'], linhas: 1 },
        { titulo: 'ESPECTROFOTÔMETRO', colunas: ['TAG', 'CALIB.', 'VAL.'], linhas: 1 },
        padroes(['K', 'P'], 'PADRÃO'),
        solucaoCurva(['K', 'P']),
        mpAes,
        { titulo: 'SOLUÇÃO FATORADA', colunas: ['SOLUÇÃO', 'FATOR', 'DATA', 'VALIDADE'], itens: ['HCl 0,1N'] },
      ],
    }],
  },
  {
    id: 'fert-macro', grupoId: 'fertilizantes', nome: 'Macro', orientacao: 'paisagem',
    formularios: [{
      titulo: 'PLANILHA CONTROLE MACRO',
      identificacao: PRODUTO,
      grupos: [
        porAliquota('Ca'),
        porAliquota('Mg'),
        porLeitura('P₂O₅ Ác. Cítrico'),
        { rotulo: 'Si / SiO₂', colunas: ['m(a)/50', 'Aliq.', 'L', '% Si', '% SiO₂'] },
        porLeitura('P₂O₅ Ác. Fórmico'),
      ],
      linhas: 22,
      rodape: [
        balanca(['TAG', 'CAL.', 'VALIDADE']),
        mpAes,
        padroes(['Ca', 'Mg']),
        solucaoCurva(['Ca', 'Mg']),
      ],
    }],
  },
  {
    id: 'fert-micros', grupoId: 'fertilizantes', nome: 'Micros', orientacao: 'paisagem',
    formularios: [{
      titulo: 'PLANILHA CONTROLE MICROS',
      identificacao: PRODUTO,
      grupos: [porAliquota('Zn'), porAliquota('B'), porAliquota('Cu'), porAliquota('Mn')],
      linhas: 22,
      rodape: [
        balanca(['TAG', 'CAL.', 'VALIDADE']),
        mpAes,
        padroes(['Zn', 'B', 'Cu', 'Mn'], 'PADRÕES 1000 PPM'),
        solucaoCurva(['Zn', 'B', 'Cu', 'Mn']),
      ],
    }],
  },
  {
    id: 'fert-metais', grupoId: 'fertilizantes', nome: 'Metais', orientacao: 'paisagem',
    formularios: [{
      titulo: 'PLANILHA METAIS',
      identificacao: PRODUTO,
      grupos: [
        porAliquota('Co'),
        porAliquota('Mo'),
        porAliquota('Ni', 'PPM'),
        porAliquota('Se', 'PPM'),
        porAliquota('Cr VI', '%', 'm(a)'),
      ],
      linhas: 22,
      rodape: [
        balanca(['TAG', 'CAL.', 'VALIDADE']),
        mpAes,
        padroes(['Al', 'Co', 'Mo', 'Ni', 'Se', 'Na', 'Fe', 'Cr VI']),
        solucaoCurva(['Al', 'Co', 'Mo', 'Ni', 'Se', 'Na', 'Fe']),
      ],
    }],
  },
  {
    id: 'fert-metais-pesados', grupoId: 'fertilizantes', nome: 'Metais pesados', orientacao: 'paisagem',
    formularios: [{
      titulo: 'PLANILHA METAIS PESADOS',
      identificacao: PRODUTO,
      grupos: ['As', 'Hg', 'Cd', 'Cr', 'Pb'].map((e) => porAliquota(e, 'PPM')),
      linhas: 22,
      rodape: [
        balanca(['TAG', 'CAL.', 'VAL.']),
        mpAes,
        padroes(['Cd', 'Cr', 'Pb', 'As', 'Hg']),
        solucaoCurva(['Cd', 'Cr', 'Pb', 'As', 'Hg']),
      ],
    }],
  },
  {
    /* Dois formulários na mesma folha, em pé: o enxofre e a umidade
       saem da mesma pesagem em estufa e vão juntos para a bancada. */
    id: 'fert-s-umidade', grupoId: 'fertilizantes', nome: 'S e umidade', orientacao: 'retrato',
    formularios: [
      {
        titulo: 'ENXOFRE (S)',
        identificacao: AMOSTRA,
        grupos: [{ colunas: ['P.A.', 'P1', 'P2', '%'] }],
        linhas: 34,
        rodape: [balanca(['TAG', 'CAL.', 'VALIDADE'])],
      },
      {
        titulo: 'UMIDADE',
        identificacao: AMOSTRA,
        grupos: [{ colunas: ['P.A.', 'P1', 'P2', '%'] }],
        linhas: 34,
        rodape: [balanca(['TAG', 'CAL.', 'VALIDADE'])],
      },
    ],
  },
  {
    id: 'fert-fq-01', grupoId: 'fertilizantes', nome: 'Físico-química 01', orientacao: 'paisagem',
    formularios: [{
      titulo: 'PLANILHA CONTROLE FÍSICO-QUÍMICA',
      identificacao: AMOSTRA,
      grupos: [
        { rotulo: 'pH', colunas: ['P.A.', 'RESULT.'] },
        { rotulo: 'Dens.', colunas: ['g/cm³'] },
        { rotulo: 'I.S.', colunas: ['P.A.', 'LEITURA', '%'] },
        { rotulo: 'C.E.', colunas: ['P.A.', 'LEITURA', 'CE₂₅ mS/cm'] },
        { rotulo: 'C.O.', colunas: ['P.R.', 'P.A.', 'L.A.', '%'] },
        { rotulo: 'M.O.', colunas: ['%'] },
        { rotulo: 'SOLUBILIDADE', colunas: ['P.A.', 'g/L'] },
        { rotulo: 'CRA', colunas: ['P.A.', 'P1', 'P2', '%'] },
      ],
      linhas: 24,
      // A primeira linha da folha do laboratório já vem marcada "R".
      rotulosLinha: ['R'],
      rodape: [
        balanca(),
        { titulo: 'pHMETRO', colunas: ['TAG', 'CALIB.', 'VAL.'], linhas: 1 },
        { titulo: 'CONDUTIVÍMETRO', colunas: ['TAG', 'CALIB.', 'VAL.'], linhas: 1 },
      ],
    }],
  },
  {
    id: 'fert-fq-02', grupoId: 'fertilizantes', nome: 'Físico-química 02', orientacao: 'paisagem',
    formularios: [{
      titulo: 'FÍSICO-QUÍMICA',
      identificacao: AMOSTRA,
      grupos: [
        { rotulo: 'P.N.', colunas: ['P.A.', 'V.G.', '%'] },
        { rotulo: 'CTC', colunas: ['P.A.', 'V.a.', 'V.b.', 'mmolc'] },
        { rotulo: 'ÁCIDOS HÚMICOS', colunas: ['P.A.', 'V.A.', 'V.B.', '%'] },
        { rotulo: 'ÁCIDOS FÚLVICOS', colunas: ['V.A.', 'V.B.', '%'] },
        { rotulo: 'EHT', colunas: ['%'] },
        { rotulo: 'FLÚOR', colunas: ['mV'] },
        { rotulo: 'RI', colunas: ['P.A.', 'P1', 'P2', 'g/kg'] },
      ],
      linhas: 22,
      rodape: [
        balanca(['TAG', 'CAL.', 'VAL.']),
        { titulo: 'SOLUÇÃO FATORADA', colunas: ['SOLUÇÃO', 'FATOR', 'DATA', 'VAL.'], itens: ['HCl 0,5M', 'NaOH 0,2M'] },
        solucaoPreparada('SOLUÇÃO NaOH 0,1M'),
        solucaoPreparada('SOLUÇÃO Na₄P₂O₇ 0,1M + NaOH 0,1M'),
        solucaoPreparada('SOLUÇÃO H₂SO₄ 20%'),
        solucaoPreparada('SOLUÇÃO FeSO₄ 0,1M'),
      ],
    }],
  },
  {
    /* Dez grânulos por amostra; a média vai para o laudo. */
    id: 'fert-dureza', grupoId: 'fertilizantes', nome: 'Dureza', orientacao: 'paisagem',
    formularios: [{
      titulo: 'DUREZA',
      identificacao: AMOSTRA,
      grupos: [
        { rotulo: 'LEITURAS', colunas: ['1', '2', '3', '4', '5', '6', '7', '8', '9', '10'] },
        { rotulo: 'MÉDIA', colunas: ['Kgf/cm²'] },
      ],
      linhas: 20,
      rodape: [],
    }],
  },
  {
    id: 'fert-material-inerte', grupoId: 'fertilizantes', nome: 'Material inerte', orientacao: 'paisagem',
    formularios: [{
      titulo: 'MATERIAL INERTE',
      identificacao: AMOSTRA,
      grupos: [
        { colunas: ['G2', 'M1', 'M2', '%IP'] },
        { colunas: ['G2', 'M1', 'M2', '%IVPM'] },
      ],
      linhas: 20,
      rodape: [balanca(['TAG', 'CAL.', 'VALIDADE'], 1)],
    }],
  },
  {
    /* A folha do laboratório, em pé e sem rodapé: só o número da amostra
       e as quatro casas da secagem, 39 linhas por folha. */
    id: 'fol-materia-seca', grupoId: 'foliar', nome: 'Matéria seca', orientacao: 'retrato', complementar: true,
    formularios: [{
      titulo: 'PLANILHA RESULTADOS FOLIAR',
      identificacao: ['AMOSTRA Nº'],
      grupos: [{ colunas: ['PESO INICIAL', 'PESO FINAL', 'UMIDADE', 'MATÉRIA SECA'] }],
      linhas: 39,
      rodape: [],
    }],
  },
];

/** As planilhas que o setor (a análise) imprime, na ordem do laboratório. */
export const planilhasDoGrupo = (grupoId: string): PlanilhaSetor[] =>
  PLANILHAS_SETOR.filter((p) => p.grupoId === grupoId);

/** Quantas casas cada formulário tem por linha, contando a identificação. */
export const colunasDoFormulario = (f: FormularioSetor): number =>
  f.identificacao.length + f.grupos.reduce((s, g) => s + g.colunas.length, 0);

/* ---------------- Medidas da folha (mm) ---------------- */

/** Área útil da A4 com 8 mm de margem, em mm. */
export const AREA_UTIL = { paisagem: { largura: 281, altura: 194 }, retrato: { largura: 194, altura: 281 } } as const;
export const ALTURA_CABECALHO = 11;
export const ALTURA_TITULO_COLUNA = 5.5;
export const ALTURA_LINHA_RODAPE = 4.2;
/**
 * O que a conta das linhas não mede: o respiro sobre a tabela (1,5),
 * a linha de emissão com o seu respiro (6) e folga para a impressora.
 */
const RESERVA = 10.5;

/**
 * A altura de cada linha sai da folha: o que sobra depois do cabeçalho
 * e do rodapé é dividido entre as linhas, com teto de 8 mm — mais que
 * isso a folha fica com cara de vazia — e piso de 5 mm, o mínimo para
 * caber um número escrito à mão.
 */
export function alturaDaLinha(planilha: PlanilhaSetor): number {
  const { altura } = AREA_UTIL[planilha.orientacao];
  const maiores = planilha.formularios.map((f) => {
    const agrupado = f.grupos.some((g) => g.rotulo);
    const titulos = (agrupado ? 2 : 1) * ALTURA_TITULO_COLUNA;
    const linhasRodape = Math.max(0, ...f.rodape.map((t) => t.itens?.length ?? t.linhas ?? 1));
    const rodape = f.rodape.length > 0 ? (2 + linhasRodape) * ALTURA_LINHA_RODAPE + 3 : 0;
    const cabecalho = planilha.formularios.length > 1 ? ALTURA_CABECALHO + 6 : ALTURA_CABECALHO;
    return (altura - cabecalho - titulos - rodape - RESERVA) / f.linhas;
  });
  return Math.max(5, Math.min(8, Math.min(...maiores)));
}
