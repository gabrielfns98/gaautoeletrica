import { describe, expect, it } from 'vitest';

import type { Amostra } from '../types';
import { completarArquivoDemonstracao, entradaNoArquivo, montarArquivo, prazoGuarda } from './arquivo';

const AGORA = new Date('2026-12-10T15:00:00Z');
const DIA = 86_400_000;
const diasAtras = (n: number) => new Date(AGORA.getTime() - n * DIA).toISOString();

const amostra = (p: Partial<Amostra> & { id: string }): Amostra => ({
  protocolo: `26.0${p.id.replace(/\D/g, '').padStart(5, '0')}`,
  loteRecepcaoId: 'l1', clienteId: 'c1', grupoId: 'solo', unidadeId: 'u1',
  identificacaoCampo: 'T-01', dataColeta: diasAtras(40), dataRecepcao: diasAtras(30),
  prazoEntrega: diasAtras(23), status: 'liberada', prioridade: 'normal',
  conformeNoRecebimento: true,
  ...p,
});

const SIGLA = (g: string) => (g === 'solo' ? 'SOL' : g === 'foliar' ? 'FOL' : 'OUT');

describe('arquivo de amostras', () => {
  it('só entra no arquivo a amostra analisada', () => {
    expect(entradaNoArquivo(amostra({ id: 'a1', status: 'em-analise' }), AGORA)).toBeUndefined();
    expect(entradaNoArquivo(amostra({ id: 'a2', arquivadaEm: diasAtras(3) }), AGORA)).toBe(diasAtras(3));
  });

  it('registro antigo usa a emissão do laudo, depois o prazo, nunca o futuro', () => {
    const a = amostra({ id: 'a1' });
    expect(entradaNoArquivo(a, AGORA, diasAtras(5))).toBe(diasAtras(5));
    expect(entradaNoArquivo(a, AGORA)).toBe(a.prazoEntrega);
    const noPrazo = amostra({ id: 'a2', prazoEntrega: new Date(AGORA.getTime() + 2 * DIA).toISOString() });
    expect(entradaNoArquivo(noPrazo, AGORA)).toBe(AGORA.toISOString());
  });

  it('guarda por matriz: perecível sai antes, contraprova de produto fica mais', () => {
    expect(prazoGuarda('solo')).toBe(90);
    expect(prazoGuarda('foliar')).toBe(30);
    expect(prazoGuarda('fertilizantes')).toBe(180);
  });

  it('separa as caixas por matriz e dia, em ordem cronológica', () => {
    const caixas = montarArquivo([
      amostra({ id: 'a3', arquivadaEm: diasAtras(2) }),
      amostra({ id: 'a1', arquivadaEm: diasAtras(40) }),
      amostra({ id: 'a2', arquivadaEm: diasAtras(40), grupoId: 'foliar' }),
      amostra({ id: 'a4', arquivadaEm: diasAtras(2) }),
      amostra({ id: 'a5', status: 'em-analise' }),
    ], SIGLA, AGORA);

    expect(caixas.map((c) => c.codigo)).toEqual(['FOL-20261031', 'SOL-20261031', 'SOL-20261208']);
    expect(caixas[2].amostras.map((x) => x.amostra.id)).toEqual(['a3', 'a4']);
  });

  it('acompanha o prazo: guardada, vence em breve, vencida, descartada', () => {
    const caixas = montarArquivo([
      amostra({ id: 'a1', arquivadaEm: diasAtras(10) }),                       // solo, faltam 80 dias
      amostra({ id: 'a2', arquivadaEm: diasAtras(25), grupoId: 'foliar' }),    // faltam 5 dias
      amostra({ id: 'a3', arquivadaEm: diasAtras(95) }),                       // passou 5 dias
      amostra({ id: 'a4', arquivadaEm: diasAtras(120), descartadaEm: diasAtras(20) }),
    ], SIGLA, AGORA);

    const por = Object.fromEntries(caixas.map((c) => [c.amostras[0].amostra.id, c]));
    expect(por.a1.situacao).toBe('guardada');
    expect(por.a1.diasParaDescarte).toBe(80);
    expect(por.a2.situacao).toBe('vencendo');
    expect(por.a3.situacao).toBe('vencida');
    expect(por.a3.diasParaDescarte).toBeLessThanOrEqual(0);
    expect(por.a4.situacao).toBe('descartada');
    expect(por.a4.descartadaEm).toBe(diasAtras(20));
  });

  it('caixa com parte descartada continua no arquivo', () => {
    const [caixa] = montarArquivo([
      amostra({ id: 'a1', arquivadaEm: diasAtras(95), descartadaEm: diasAtras(1) }),
      amostra({ id: 'a2', arquivadaEm: diasAtras(95) }),
    ], SIGLA, AGORA);
    expect(caixa.situacao).toBe('vencida');
    expect(caixa.descartadaEm).toBeUndefined();
  });
});

describe('demonstração guardada antes do arquivo', () => {
  it('completa as liberadas e deixa o resto como estava', () => {
    const estado = {
      amostras: [
        amostra({ id: 'a1', prazoEntrega: diasAtras(10) }),                     // solo, entrou há 9 dias
        amostra({ id: 'a2', prazoEntrega: diasAtras(120) }),                    // venceu há muito: descartada
        amostra({ id: 'a3', status: 'em-analise' }),
        amostra({ id: 'a4', arquivadaEm: diasAtras(1) }),
      ],
    };
    const r = completarArquivoDemonstracao(estado, AGORA);
    expect(r.amostras[0].arquivadaEm).toBe(diasAtras(9));
    expect(r.amostras[0].descartadaEm).toBeUndefined();
    expect(r.amostras[1].descartadaEm).toBeDefined();
    expect(r.amostras[2]).toBe(estado.amostras[2]);
    expect(r.amostras[3]).toBe(estado.amostras[3]);
    // Nada a completar: o mesmo objeto volta, sem regravar à toa.
    expect(completarArquivoDemonstracao(r, AGORA)).toBe(r);
  });
});
