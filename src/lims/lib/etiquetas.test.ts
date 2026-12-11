import { describe, expect, it } from 'vitest';

import type { Amostra, LoteRecepcao } from '../types';
import { completarEtiquetasDemonstracao, etiquetasDaDemonstracao } from './etiquetas';

const AGORA = new Date('2026-12-11T12:00:00Z');
const HORA = 3_600_000;
const horasAtras = (n: number) => new Date(AGORA.getTime() - n * HORA).toISOString();

const lote = (id: string, horas: number) => ({ id, dataRecepcao: horasAtras(horas) }) as LoteRecepcao;
const amostra = (id: string, loteId: string, horas: number, extra: Partial<Amostra> = {}) =>
  ({ id, loteRecepcaoId: loteId, dataRecepcao: horasAtras(horas), ...extra }) as Amostra;

const lotes = [lote('antigo', 72), lote('ontem', 20), lote('cedo', 4), lote('agora', 1)];
const amostras = [
  amostra('a1', 'antigo', 72), amostra('a2', 'antigo', 72),
  amostra('b1', 'ontem', 20),
  amostra('c1', 'cedo', 4), amostra('c2', 'cedo', 4),
  amostra('d1', 'agora', 1),
];

describe('etiquetas da demonstração', () => {
  it('os dois pedidos mais recentes esperam a impressão, inteiros', () => {
    const m = etiquetasDaDemonstracao(amostras, lotes);
    expect([...m.keys()].sort()).toEqual(['a1', 'a2', 'b1']);
  });

  it('a etiqueta sai vinte minutos depois da entrada', () => {
    const m = etiquetasDaDemonstracao(amostras, lotes);
    expect(m.get('b1')).toBe(new Date(Date.parse(horasAtras(20)) + 20 * 60_000).toISOString());
  });

  it('a ordem dos lotes na lista não importa', () => {
    const m = etiquetasDaDemonstracao(amostras, [...lotes].reverse());
    expect([...m.keys()].sort()).toEqual(['a1', 'a2', 'b1']);
  });
});

describe('demonstração guardada antes da marcação', () => {
  it('completa as etiquetas dos pedidos antigos', () => {
    const r = completarEtiquetasDemonstracao({ amostras, lotesRecepcao: lotes });
    expect(r.amostras.filter((a) => a.etiquetaImpressaEm).map((a) => a.id).sort()).toEqual(['a1', 'a2', 'b1']);
  });

  it('quem já marcou alguma etiqueta não tem nada mexido', () => {
    const usado = amostras.map((a) => (a.id === 'd1' ? { ...a, etiquetaImpressaEm: horasAtras(0.5) } : a));
    const estado = { amostras: usado, lotesRecepcao: lotes };
    expect(completarEtiquetasDemonstracao(estado)).toBe(estado);
  });

  it('sistema sem amostras fica como está', () => {
    const vazio = { amostras: [] as Amostra[], lotesRecepcao: [] as LoteRecepcao[] };
    expect(completarEtiquetasDemonstracao(vazio)).toBe(vazio);
  });
});
