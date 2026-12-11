/* ============================================================
   SAFRA LIMS — conferência dos dados brutos de solo

   A rotina que o laboratório roda antes de lançar a fertilidade
   (PLANILHA DE CONFERÊNCIA DE DADOS BRUTOS PARA ANÁLISE DE SOLOS,
   formulário FOR-SOL-001, revisão 00). São seis regras: duas mandam
   repetir a leitura e quatro pedem para conferir o conjunto, porque
   os números da mesma amostra precisam conversar entre si — o pH em
   água anda junto com o pH em CaCl₂, a CTC com a matéria orgânica, a
   saturação por bases com o pH.

   A conferência não muda resultado nenhum: aponta. Quem decide se
   repete, corrige ou libera é o analista, e depois o revisor.
   ============================================================ */

import { numero } from './format';

export type GravidadeConferencia = 'repetir' | 'conferir';

export type RegraConferencia = 'ca' | 'mg' | 'ph' | 'ctc-mo' | 'v-ph' | 'al-ph';

export interface AlertaConferencia {
  regra: RegraConferencia;
  gravidade: GravidadeConferencia;
  /** os elementos que a regra envolve: é neles que o alerta aparece */
  codigos: string[];
  mensagem: string;
}

/** Valores da amostra pelo código do elemento (CA, MG, PH-H2O…). */
export type ValoresAmostra = Partial<Record<string, number | undefined>>;

/** De onde as regras vêm, para citar na tela. */
export const FONTE_CONFERENCIA = 'FOR-SOL-001';

/** Ca e Mg (cmolc/dm³) a partir dos quais a rotina manda repetir. */
export const LIMITE_REPETIR = { CA: 5, MG: 2.5 } as const;

/** pH em água menos pH em CaCl₂: fora deste intervalo, conferir os dois. */
export const DIFERENCA_PH = { minima: 0.5, maxima: 1.1 } as const;

/** CTC menos 2,5 × MO (em %): fora deste intervalo, conferir. */
export const DIFERENCA_CTC_MO = { minima: -0.5, maxima: 5 } as const;

/** Acima deste pH em água, a rotina lança alumínio zero. */
export const PH_SEM_ALUMINIO = 5.6;

/**
 * V% mínimo esperado para cada pH em água — a tabela da própria
 * conferência (aba Planilha1), de 0,01 em 0,01, resumida em faixas.
 * `ate` é o maior pH da faixa, com duas casas, como o pH vai ao laudo.
 *
 * A fórmula de comparação da planilha pula duas faixas da tabela: de
 * 5,11 a 5,20 ela usa 15 (a tabela diz 10) e de 6,76 a 6,80 usa 75 (a
 * tabela diz 70). Aqui vale a tabela.
 */
export const V_MINIMO_POR_PH: ReadonlyArray<{ ate: number; minimo: number }> = [
  { ate: 5.1, minimo: 5 },
  { ate: 5.2, minimo: 10 },
  { ate: 5.3, minimo: 15 },
  { ate: 5.59, minimo: 20 },
  { ate: 5.6, minimo: 25 },
  { ate: 5.69, minimo: 30 },
  { ate: 5.84, minimo: 35 },
  { ate: 5.99, minimo: 40 },
  { ate: 6, minimo: 45 },
  { ate: 6.14, minimo: 50 },
  { ate: 6.19, minimo: 55 },
  { ate: 6.3, minimo: 60 },
  { ate: 6.39, minimo: 62 },
  { ate: 6.49, minimo: 63 },
  { ate: 6.6, minimo: 64 },
  { ate: 6.7, minimo: 65 },
  { ate: 6.75, minimo: 67 },
  { ate: 6.8, minimo: 70 },
  { ate: 6.89, minimo: 75 },
  { ate: 6.99, minimo: 80 },
  { ate: 7, minimo: 90 },
  { ate: Infinity, minimo: 100 },
];

/** Duas casas, como o pH e as diferenças são lidos — 6,1 − 5,0 dá 1,10, e não 1,0999… */
const duasCasas = (v: number) => Math.round(v * 100) / 100;

export function vMinimoPorPh(phH2O: number): number | undefined {
  if (!Number.isFinite(phH2O)) return undefined;
  const ph = duasCasas(phH2O);
  return V_MINIMO_POR_PH.find((f) => ph <= f.ate)?.minimo;
}

const valido = (v: number | undefined): v is number => v !== undefined && Number.isFinite(v);

/**
 * As regras da FOR-SOL-001 sobre os valores de uma amostra de solo.
 * Regra sem os valores de que precisa fica de fora, sem alarme.
 *
 * A CTC e o V% são refeitos aqui a partir de Ca, Mg, K e H+Al, como na
 * planilha, para a conferência valer antes de o sistema gravar os
 * calculados. O K entra em cmolc pela massa equivalente 391, a mesma
 * do restante do sistema (a planilha divide por 390: diferença de
 * 0,3 % no K).
 */
export function conferirSolo(valores: ValoresAmostra): AlertaConferencia[] {
  const alertas: AlertaConferencia[] = [];
  const v = (codigo: string) => valores[codigo];
  const ca = v('CA');
  const mg = v('MG');
  const k = v('K');
  const hal = v('H+AL');
  const mo = v('MO');
  const phH2O = v('PH-H2O');
  const phCaCl2 = v('PH-CACL2');
  const al = v('AL');

  if (valido(ca) && ca >= LIMITE_REPETIR.CA) {
    alertas.push({
      regra: 'ca', gravidade: 'repetir', codigos: ['CA'],
      mensagem: `Ca ${numero(ca, 2)} cmolc/dm³: a partir de ${numero(LIMITE_REPETIR.CA, 0)}, a conferência manda repetir.`,
    });
  }

  if (valido(mg) && mg >= LIMITE_REPETIR.MG) {
    alertas.push({
      regra: 'mg', gravidade: 'repetir', codigos: ['MG'],
      mensagem: `Mg ${numero(mg, 2)} cmolc/dm³: a partir de ${numero(LIMITE_REPETIR.MG, 1)}, a conferência manda repetir.`,
    });
  }

  if (valido(phH2O) && valido(phCaCl2)) {
    const diferenca = duasCasas(phH2O - phCaCl2);
    if (!(diferenca > DIFERENCA_PH.minima && diferenca < DIFERENCA_PH.maxima)) {
      alertas.push({
        regra: 'ph', gravidade: 'conferir', codigos: ['PH-H2O', 'PH-CACL2'],
        mensagem: `pH em água menos pH em CaCl₂ = ${numero(diferenca, 2)}; o esperado fica entre ${numero(DIFERENCA_PH.minima, 1)} e ${numero(DIFERENCA_PH.maxima, 1)}.`,
      });
    }
  }

  const temBases = valido(ca) && valido(mg) && valido(k);
  const sb = temBases ? ca + mg + k / 391 : undefined;
  const ctc = sb !== undefined && valido(hal) ? sb + hal : undefined;

  if (ctc !== undefined && valido(mo)) {
    // MO em g/dm³ no sistema; a regra usa % (dag/kg): 2,5 × MO% = 0,25 × MO.
    const pelaMo = 2.5 * (mo / 10);
    const diferenca = duasCasas(ctc - pelaMo);
    if (!(diferenca > DIFERENCA_CTC_MO.minima && diferenca < DIFERENCA_CTC_MO.maxima)) {
      alertas.push({
        regra: 'ctc-mo', gravidade: 'conferir', codigos: ['MO', 'CTC', 'H+AL'],
        mensagem: `CTC ${numero(ctc, 2)} contra 2,5 × MO = ${numero(pelaMo, 2)}: diferença de ${numero(diferenca, 2)}; o esperado fica entre ${numero(DIFERENCA_CTC_MO.minima, 1)} e ${numero(DIFERENCA_CTC_MO.maxima, 0)}.`,
      });
    }
  }

  if (sb !== undefined && ctc !== undefined && ctc > 0 && valido(phH2O)) {
    // Com uma casa, como o V% vai ao laudo: 44,999… é 45,0 e não fica abaixo de 45.
    const saturacao = Math.round((sb / ctc) * 1000) / 10;
    const minimo = vMinimoPorPh(phH2O);
    if (minimo !== undefined && saturacao < minimo) {
      alertas.push({
        regra: 'v-ph', gravidade: 'conferir', codigos: ['V', 'PH-H2O'],
        mensagem: `V% ${numero(saturacao, 1)} abaixo do mínimo de ${numero(minimo, 0)} esperado para pH em água ${numero(phH2O, 2)}.`,
      });
    }
  }

  if (valido(phH2O) && valido(al) && duasCasas(phH2O) > PH_SEM_ALUMINIO && al > 0) {
    alertas.push({
      regra: 'al-ph', gravidade: 'conferir', codigos: ['AL'],
      mensagem: `Al ${numero(al, 2)} com pH em água ${numero(phH2O, 2)}: acima de pH ${numero(PH_SEM_ALUMINIO, 1)}, a conferência lança Al = 0.`,
    });
  }

  return alertas;
}

/** A gravidade que pesa mais numa lista de alertas. */
export function gravidadeMaior(alertas: AlertaConferencia[]): GravidadeConferencia | undefined {
  if (alertas.some((a) => a.gravidade === 'repetir')) return 'repetir';
  return alertas.length > 0 ? 'conferir' : undefined;
}

/** Os alertas que tocam um elemento. */
export const alertasDo = (alertas: AlertaConferencia[], codigo: string) =>
  alertas.filter((a) => a.codigos.includes(codigo));

/** O texto completo, uma regra por linha: vai no title e no leitor de tela. */
export function textoDosAlertas(alertas: AlertaConferencia[]): string {
  return [`Conferência dos dados brutos (${FONTE_CONFERENCIA}):`, ...alertas.map((a) => `• ${a.mensagem}`)].join('\n');
}

/** Os códigos como a bancada fala: CA → Ca, PH-H2O → pH H₂O. */
const CURTO: Record<string, string> = {
  CA: 'Ca', MG: 'Mg', AL: 'Al', K: 'K', MO: 'MO', V: 'V%', CTC: 'CTC',
  'H+AL': 'H+Al', 'PH-H2O': 'pH H₂O', 'PH-CACL2': 'pH CaCl₂',
};
export const nomeCurto = (codigo: string) => CURTO[codigo] ?? codigo;
