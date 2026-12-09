import { describe, expect, it } from 'vitest';

import { deslocarDatas } from './persistencia';

const HORA = 3_600_000;
const DIA = 24 * HORA;

describe('deslocarDatas', () => {
  it('anda datas com hora pelo tempo exato', () => {
    const r = deslocarDatas({ validaAte: '2026-12-10T08:00:00.000Z' }, 26 * HORA);
    expect(r.validaAte).toBe('2026-12-11T10:00:00.000Z');
  });

  it('anda datas sem hora por dias inteiros, arredondando', () => {
    expect(deslocarDatas({ prazo: '2026-12-31' }, DIA).prazo).toBe('2027-01-01');
    expect(deslocarDatas({ prazo: '2026-12-31' }, 14 * HORA).prazo).toBe('2027-01-01');
    // Menos de meio dia não muda o dia.
    expect(deslocarDatas({ prazo: '2026-12-31' }, 3 * HORA).prazo).toBe('2026-12-31');
  });

  it('não mexe em texto que só parece ter um ano', () => {
    const r = deslocarDatas({
      metodo: 'Embrapa 2017 — potenciometria',
      protocolo: 'REC-2026-1110',
      laudo: 'LA-2026-03152',
      numero: 2026,
    }, 5 * DIA);
    expect(r).toEqual({
      metodo: 'Embrapa 2017 — potenciometria',
      protocolo: 'REC-2026-1110',
      laudo: 'LA-2026-03152',
      numero: 2026,
    });
  });

  it('percorre listas e objetos aninhados sem alterar o original', () => {
    const original = { amostras: [{ id: 'a1', recebidaEm: '2026-12-09T10:00:00.000Z', tracos: [{ t: 1 }] }] };
    const r = deslocarDatas(original, HORA);
    expect(r.amostras[0].recebidaEm).toBe('2026-12-09T11:00:00.000Z');
    expect(r.amostras[0].tracos).toEqual([{ t: 1 }]);
    expect(original.amostras[0].recebidaEm).toBe('2026-12-09T10:00:00.000Z');
  });

  it('com deslocamento zero devolve o mesmo objeto', () => {
    const estado = { a: '2026-12-09T10:00:00.000Z' };
    expect(deslocarDatas(estado, 0)).toBe(estado);
  });
});
