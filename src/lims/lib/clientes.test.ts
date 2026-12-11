import { describe, expect, it } from 'vitest';

import { documentoRepetido, opcaoDeCliente, opcoesClientesAtivos, proximoCodigoCliente } from './clientes';
import { casaBusca } from './format';
import type { Cliente } from '../types';

const base = {
  tipo: 'PJ', email: '', telefone: '', segmento: 'Produtor rural', tabelaPrecoId: 'tp-1',
  limiteCredito: 0, condicaoPagamento: '28 DDL', criadoEm: '2026-12-01T10:00:00.000Z',
} as const;

const cli = (id: string, codigo: string, nome: string, documento: string, ativo = true, extra: Partial<Cliente> = {}): Cliente =>
  ({ ...base, id, codigo, nome, documento, ativo, municipio: 'Uberlândia', uf: 'MG', ...extra }) as unknown as Cliente;

describe('proximoCodigoCliente', () => {
  it('segue a série da carteira, depois do maior código', () => {
    expect(proximoCodigoCliente([{ codigo: 'C1040' }, { codigo: 'C1047' }, { codigo: 'C1002' }])).toBe('C1048');
  });

  it('ignora códigos fora da série', () => {
    expect(proximoCodigoCliente([{ codigo: '0019' }, { codigo: 'C1010' }])).toBe('C1011');
  });

  it('carteira vazia começa em C1001', () => {
    expect(proximoCodigoCliente([])).toBe('C1001');
  });
});

describe('documentoRepetido', () => {
  const carteira = [
    cli('a', 'C1001', 'Fazenda Boa Vista', '11.222.333/0001-81'),
    cli('b', 'C1002', 'Sítio Esperança', '123.456.789-09', false),
  ];

  it('acha o mesmo CNPJ com ou sem pontuação', () => {
    expect(documentoRepetido(carteira, '11222333000181')?.id).toBe('a');
  });

  it('acha também cliente inativo', () => {
    expect(documentoRepetido(carteira, '12345678909')?.id).toBe('b');
  });

  it('não acusa o próprio cliente ao editar', () => {
    expect(documentoRepetido(carteira, '11.222.333/0001-81', 'a')).toBeUndefined();
  });

  it('documento em branco não é repetido', () => {
    expect(documentoRepetido(carteira, '')).toBeUndefined();
  });
});

describe('opções da lista de clientes', () => {
  const dsm = cli('d', 'C1050', 'DSM Tecnologia Científica', '11222333000181', true, { nomeFantasia: 'DSM' });

  it('a busca acha pelo CNPJ sem pontuação, pela fantasia e pela cidade', () => {
    const o = opcaoDeCliente(dsm);
    const textos = [o.rotulo, o.codigo, o.detalhe, ...(o.palavras ?? [])];
    expect(casaBusca(textos, '11222333000181')).toBe(true);
    expect(casaBusca(textos, '11.222.333/0001-81')).toBe(true);
    expect(casaBusca(textos, 'dsm uberlandia')).toBe(true);
  });

  it('só ativos, em ordem alfabética', () => {
    const lista = opcoesClientesAtivos([
      cli('z', 'C1003', 'Zeta Agro', '1'),
      cli('x', 'C1004', 'Inativa Ltda', '2', false),
      dsm,
    ]);
    expect(lista.map((o) => o.rotulo)).toEqual(['DSM Tecnologia Científica', 'Zeta Agro']);
  });
});
