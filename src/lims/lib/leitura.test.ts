/* ============================================================
   Fórmulas de leitura e tabela de consulta — conferidas contra a
   planilha "FÓRMULAS E RESULTADOS SOLOS" do laboratório.
   ============================================================ */

import { describe, expect, it } from 'vitest';

import {
  ErroFormula, calcular, calcularDerivados, calcularPelaLeitura, completarFormulas,
  consultarTabela, formulaDeLeitura, lerTabelaColada, validarFormula,
} from './formula';
import { FORMULAS_ANTERIORES, formulas, parametros } from '../data/catalogo';
import type { Formula } from '../types';

const doCatalogo = (id: string) => formulas.find((f) => f.id === id)!;
const pela = (id: string, leitura: number) => calcularPelaLeitura(doCatalogo(id), leitura).valor;
/** Absorbância a partir da transmitância, como a planilha faz: A = 2 − log T. */
const abs = (t: number) => 2 - Math.log10(t);

describe('consultarTabela', () => {
  const tabela: Array<[number, number]> = [[7.72, 5], [7.21, 6], [6.55, 7], [6.55, 8], [6, 11]];

  it('acha o valor exato', () => {
    expect(consultarTabela(tabela, 7.21)).toBe(6);
    expect(consultarTabela(tabela, 6)).toBe(11);
  });

  it('com o x repetido, vale o primeiro — como o PROCV', () => {
    expect(consultarTabela(tabela, 6.55)).toBe(7);
  });

  it('entre dois pares, interpola em linha reta', () => {
    expect(consultarTabela(tabela, 7.5)).toBeCloseTo(6 + (5 - 6) * (7.5 - 7.21) / (7.72 - 7.21), 12);
    expect(consultarTabela(tabela, 6.275)).toBeCloseTo((7 + 11) / 2, 12);
  });

  it('fora da faixa não inventa número', () => {
    expect(consultarTabela(tabela, 7.8)).toBeNaN();
    expect(consultarTabela(tabela, 5.99)).toBeNaN();
    expect(consultarTabela([], 7)).toBeNaN();
    expect(consultarTabela(tabela, Number.NaN)).toBeNaN();
  });

  it('a função tabela() da equação usa a tabela da fórmula', () => {
    expect(calcular('tabela(PH-SMP) / 10', { 'PH-SMP': 7.21 }, tabela).valor).toBeCloseTo(0.6, 12);
  });

  it('tabela() sem tabela cadastrada é erro, e não zero', () => {
    expect(() => calcular('tabela(PH-SMP) / 10', { 'PH-SMP': 7.21 })).toThrow(ErroFormula);
  });

  it('validarFormula não confunde tabela() com elemento', () => {
    const r = validarFormula('tabela(PH-SMP) / 10', ['PH-SMP'], tabela);
    expect(r.ok).toBe(true);
    expect(r.variaveis).toEqual(['PH-SMP']);
  });
});

describe('fórmulas de leitura da planilha de solos', () => {
  /* Aba P MEH: curva com R² 0,99966, A = 0,1527 · C − 0,0112. */
  it('P Mehlich pela transmitância', () => {
    expect(pela('frm-p-mel-leitura', 72.8)).toBeCloseTo(((abs(72.8) + 0.0112) / 0.1527) * 10, 9);
    expect(pela('frm-p-mel-leitura', 72.8)).toBeCloseTo(9.762, 3);
  });

  /* Aba PRES: a planilha soma o 0,0019 (o sinal está em conferência com o laboratório). */
  it('P resina pela transmitância, igual à planilha', () => {
    expect(pela('frm-p-res-leitura', 61.3)).toBeCloseTo((abs(61.3) + 0.0019) / 0.0067, 9);
  });

  /* Aba S: o branco é T = 90, que dá 2,32. */
  it('enxofre desconta o branco', () => {
    const branco = (abs(90) - 0.0079) / 0.0163;
    expect(branco).toBeCloseTo(2.3225, 3);
    expect(pela('frm-s-leitura', 90)).toBeCloseTo((branco - 2.32) * 2.5, 9);
    expect(pela('frm-s-leitura', 50)).toBeCloseTo(((abs(50) - 0.0079) / 0.0163 - 2.32) * 2.5, 9);
  });

  it('matéria orgânica pela transmitância', () => {
    expect(pela('frm-mo-leitura', 60)).toBeCloseTo(abs(60) / 0.0048, 9);
  });

  /* Aba Al: volume gasto menos o branco (0,05 mL), NaOH 0,025 N. */
  it('alumínio pelo volume gasto na bureta', () => {
    expect(pela('frm-al-leitura', 1.05)).toBeCloseTo(1, 12);
    expect(pela('frm-al-leitura', 0.05)).toBeCloseTo(0, 12);
  });

  it('a leitura que não dá conta volta com erro, e não com número', () => {
    const r = calcularPelaLeitura(doCatalogo('frm-p-mel-leitura'), 0);
    expect(r.valor).toBeNaN();
    expect(r.erro).toBeTruthy();
    expect(calcularPelaLeitura(doCatalogo('frm-sb'), 10).erro).toBeTruthy();
  });

  /* "V" do volume gasto não pode virar o V% da amostra: só a leitura entra. */
  it('só a leitura entra na conta', () => {
    const f = { expressao: 'VG * 2', leitura: { variavel: 'VG', rotulo: 'mL' } };
    expect(calcularPelaLeitura(f, 3).valor).toBe(6);
    expect(calcularPelaLeitura({ ...f, expressao: 'VG * V' }, 3).valor).toBeNaN();
  });

  it('a fórmula de leitura não entra nos derivados', () => {
    const r = calcularDerivados(formulas, parametros, 'solo', { 'PH-SMP': 5.5, CA: 2, MG: 1, K: 100 });
    expect(r.map((d) => d.codigo)).not.toContain('P-MEL');
    expect(r.map((d) => d.codigo)).not.toContain('AL');
  });
});

describe('formulaDeLeitura', () => {
  const base = { expressao: 'T', ativa: true, leitura: { variavel: 'T', rotulo: 'T (%)' } };
  const lista = [
    { ...base, id: 'geral', parametroId: 'p' },
    { ...base, id: 'solo', parametroId: 'p', grupoId: 'solo' },
    { ...base, id: 'desligada', parametroId: 'q', ativa: false },
    { id: 'derivada', parametroId: 'r', expressao: 'A + B', ativa: true },
  ];

  it('a do grupo vence a geral', () => {
    expect(formulaDeLeitura(lista, 'p', 'solo')?.id).toBe('solo');
    expect(formulaDeLeitura(lista, 'p', 'foliar')?.id).toBe('geral');
  });

  it('inativa e derivada não são de leitura', () => {
    expect(formulaDeLeitura(lista, 'q', 'solo')).toBeUndefined();
    expect(formulaDeLeitura(lista, 'r', 'solo')).toBeUndefined();
  });

  it('no catálogo, P, S, M.O. e Al de solo são lidos', () => {
    const lidos = parametros
      .filter((p) => p.grupoId === 'solo' && formulaDeLeitura(formulas, p.id, 'solo'))
      .map((p) => p.codigo)
      .sort();
    expect(lidos).toEqual(['AL', 'AREIA', 'ARG', 'MO', 'P-MEL', 'P-RES', 'S']);
  });
});

describe('lerTabelaColada', () => {
  it('lê duas colunas coladas do Excel e ignora o cabeçalho', () => {
    const r = lerTabelaColada('pH\tH+Al\n7,72\t5\n7.21\t6\n\n7,03;6\n  6,99   7  ');
    expect(r.pares).toEqual([[7.72, 5], [7.21, 6], [7.03, 6], [6.99, 7]]);
    expect(r.ignoradas).toBe(1);
  });
});

describe('completarFormulas', () => {
  const catalogo = formulas as Formula[];

  it('acrescenta a fórmula nova a quem salvou antes dela', () => {
    const antigas = catalogo.filter((f) => !f.leitura && f.id !== 'frm-hal');
    const r = completarFormulas(antigas, catalogo);
    expect(r.map((f) => f.id)).toEqual(expect.arrayContaining(['frm-p-mel-leitura', 'frm-al-leitura', 'frm-hal']));
  });

  it('troca o H+Al de fábrica que ninguém mexeu pela tabela do laboratório', () => {
    const velho: Formula = { ...doCatalogo('frm-hal'), expressao: 'exp(7,76 - 1,053 * PH-SMP)', tabela: undefined };
    const r = completarFormulas([velho], catalogo, FORMULAS_ANTERIORES);
    const hal = r.find((f) => f.id === 'frm-hal')!;
    expect(hal.expressao).toBe('tabela(PH-SMP) / 10');
    expect(hal.tabela?.length).toBe(294);
  });

  it('mantém a fórmula que o laboratório editou ou desligou', () => {
    const editada: Formula = { ...doCatalogo('frm-hal'), expressao: 'exp(7,9 - 1,1 * PH-SMP)', tabela: undefined };
    expect(completarFormulas([editada], catalogo, FORMULAS_ANTERIORES)[0].expressao).toBe('exp(7,9 - 1,1 * PH-SMP)');

    const desligada: Formula = { ...doCatalogo('frm-hal'), expressao: 'exp(7,76 - 1,053 * PH-SMP)', tabela: undefined, ativa: false };
    expect(completarFormulas([desligada], catalogo, FORMULAS_ANTERIORES)[0].expressao).toBe('exp(7,76 - 1,053 * PH-SMP)');
  });

  it('não dá uma segunda conta a resultado que já tem uma', () => {
    const propria: Formula = { ...doCatalogo('frm-p-mel-leitura'), id: 'frm-do-lab', expressao: 'T / 2' };
    const r = completarFormulas([propria], catalogo);
    expect(r.filter((f) => f.parametroId === propria.parametroId && f.grupoId === 'solo')).toHaveLength(1);
    expect(r.find((f) => f.parametroId === propria.parametroId)!.id).toBe('frm-do-lab');
  });

  it('o catálogo não tem duas fórmulas para o mesmo resultado na mesma análise', () => {
    const chaves = catalogo.map((f) => `${f.parametroId}|${f.grupoId ?? ''}`);
    expect(new Set(chaves).size).toBe(chaves.length);
  });
});
