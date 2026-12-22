import { describe, expect, it } from 'vitest';

import {
  compararNumero, montarNumeroPedido, montarProtocolo, prefixoProtocolo, proximaSequencia,
  proximaSequenciaProtocolo, proximoNumeroPedido,
} from './numeracao';

describe('proximaSequencia', () => {
  it('segue o maior número com o prefixo, em qualquer ordem da lista', () => {
    expect(proximaSequencia(['26.016174', '26.016310', '26.016139'], '26.')).toBe(16311);
  });
  it('ignora outro ano e o que não é número', () => {
    expect(proximaSequencia(['25.099999', '26.000010', '26.A-17', 'LOTE 3'], '26.')).toBe(11);
  });
  it('começa do 1 quando não há nenhum', () => {
    expect(proximaSequencia([], '27.')).toBe(1);
  });
});

describe('proximoNumeroPedido', () => {
  it('continua a sequência do ano, sem pular', () => {
    expect(proximoNumeroPedido(['REC-2026-0820', 'REC-2026-1029', 'REC-2025-1500'], 2026)).toBe('REC-2026-1030');
  });
  it('começa do 1 num ano sem pedido', () => {
    expect(proximoNumeroPedido(['REC-2026-1029'], 2027)).toBe('REC-2027-0001');
  });
});

describe('montarNumeroPedido', () => {
  it('completa a sequência com zeros', () => {
    expect(montarNumeroPedido(2026, 820)).toBe('REC-2026-0820');
  });
});

describe('protocolo da amostra', () => {
  it('usa os dois últimos dígitos do ano', () => {
    expect(prefixoProtocolo(2026)).toBe('26.');
    expect(montarProtocolo(2026, 14_201)).toBe('26.014201');
  });
  it('a amostra nova vem logo depois da maior do ano', () => {
    expect(proximaSequenciaProtocolo(['26.016191', '26.014201', '25.099999'], 2026)).toBe(16_192);
    expect(montarProtocolo(2026, proximaSequenciaProtocolo(['26.016191'], 2026))).toBe('26.016192');
  });
});

describe('compararNumero', () => {
  it('põe os protocolos na sequência do número', () => {
    const lista = ['26.016174', '26.016139', '25.099999', '26.016140'];
    expect([...lista].sort(compararNumero)).toEqual(['25.099999', '26.016139', '26.016140', '26.016174']);
  });
  it('põe os pedidos na sequência, mesmo quando o número cresce de dígito', () => {
    const lista = ['REC-2026-1000', 'REC-2026-0999', 'REC-2025-1500'];
    expect([...lista].sort(compararNumero)).toEqual(['REC-2025-1500', 'REC-2026-0999', 'REC-2026-1000']);
  });
});
