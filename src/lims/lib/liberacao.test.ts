import { describe, expect, it } from 'vitest';

import type { Amostra, Ensaio, Laudo } from '../types';
import { amostraPronta, liberarAmostras, proximoNumeroLaudo } from './liberacao';

const amostra = (id: string, extra: Partial<Amostra> = {}) => ({
  id, clienteId: 'cli-1', grupoId: 'solo', loteRecepcaoId: 'lote-1', status: 'em-analise', ...extra,
}) as Amostra;
const ensaio = (id: string, amostraId: string, status: Ensaio['status']) =>
  ({ id, amostraId, status }) as Ensaio;
const laudo = (numero: string, extra: Partial<Laudo> = {}) => ({
  id: `l-${numero}`, numero, clienteId: 'cli-1', amostraIds: [], grupoId: 'solo',
  status: 'emitido', versao: 1, enviadoEmail: false, ...extra,
}) as Laudo;

const AGORA = new Date('2026-12-11T09:00:00-03:00');

describe('amostraPronta', () => {
  it('exige ensaio e todos aprovados', () => {
    expect(amostraPronta('a1', [])).toBe(false);
    expect(amostraPronta('a1', [ensaio('e1', 'a1', 'aprovado'), ensaio('e2', 'a1', 'lido')])).toBe(false);
    expect(amostraPronta('a1', [ensaio('e1', 'a1', 'aprovado'), ensaio('e2', 'a1', 'aprovado')])).toBe(true);
  });
});

describe('proximoNumeroLaudo', () => {
  it('segue o maior número do ano', () => {
    expect(proximoNumeroLaudo([laudo('LA-2026-03299'), laudo('LA-2026-03101'), laudo('LA-2025-09000')], 2026))
      .toBe('LA-2026-03300');
  });
  it('começa do 1 num ano sem laudo', () => {
    expect(proximoNumeroLaudo([laudo('LA-2026-03299')], 2027)).toBe('LA-2027-00001');
  });
});

describe('liberarAmostras', () => {
  it('não faz nada enquanto falta ensaio a aprovar', () => {
    const base = {
      amostras: [amostra('a1')],
      ensaios: [ensaio('e1', 'a1', 'aprovado'), ensaio('e2', 'a1', 'lido')],
      laudos: [] as Laudo[],
    };
    expect(liberarAmostras(['a1'], base, AGORA)).toBe(base);
  });

  it('libera a amostra e cria o laudo em rascunho', () => {
    const r = liberarAmostras(['a1'], {
      amostras: [amostra('a1')],
      ensaios: [ensaio('e1', 'a1', 'aprovado')],
      laudos: [laudo('LA-2026-03299')],
    }, AGORA);
    expect(r.amostras[0].status).toBe('liberada');
    // Analisada, ela vai para o arquivo: a data conta o prazo de guarda.
    expect(r.amostras[0].arquivadaEm).toBe(AGORA.toISOString());
    expect(r.laudos[0]).toMatchObject({
      numero: 'LA-2026-03300', status: 'rascunho', amostraIds: ['a1'], clienteId: 'cli-1', grupoId: 'solo',
    });
  });

  it('amostras do mesmo lote vão para o mesmo laudo', () => {
    const ensaios = [ensaio('e1', 'a1', 'aprovado'), ensaio('e2', 'a2', 'aprovado')];
    const primeiro = liberarAmostras(['a1'], {
      amostras: [amostra('a1'), amostra('a2')], ensaios, laudos: [],
    }, AGORA);
    const segundo = liberarAmostras(['a2'], primeiro, AGORA);
    expect(segundo.laudos).toHaveLength(1);
    expect(segundo.laudos[0].amostraIds).toEqual(['a1', 'a2']);
  });

  it('lote diferente ou laudo já emitido abre laudo novo', () => {
    const r = liberarAmostras(['a2'], {
      amostras: [amostra('a1'), amostra('a2', { loteRecepcaoId: 'lote-2' })],
      ensaios: [ensaio('e2', 'a2', 'aprovado')],
      laudos: [laudo('LA-2026-00001', { status: 'rascunho', amostraIds: ['a1'] })],
    }, AGORA);
    expect(r.laudos).toHaveLength(2);
    expect(r.laudos[0]).toMatchObject({ numero: 'LA-2026-00002', amostraIds: ['a2'] });
  });

  it('não mexe em amostra cancelada nem a põe em dois laudos', () => {
    const base = {
      amostras: [amostra('a1', { status: 'cancelada' }), amostra('a2')],
      ensaios: [ensaio('e1', 'a1', 'aprovado'), ensaio('e2', 'a2', 'aprovado')],
      laudos: [laudo('LA-2026-00001', { amostraIds: ['a2'] })],
    };
    const r = liberarAmostras(['a1', 'a2'], base, AGORA);
    expect(r.amostras.map((a) => a.status)).toEqual(['cancelada', 'liberada']);
    expect(r.laudos).toHaveLength(1);
  });
});
