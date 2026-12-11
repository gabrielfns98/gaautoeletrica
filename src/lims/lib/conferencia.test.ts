import { describe, expect, it } from 'vitest';

import { alertasDo, conferirSolo, gravidadeMaior, vMinimoPorPh } from './conferencia';

/** Uma amostra que passa em todas as regras: a base dos casos abaixo. */
const BOA = {
  CA: 2, MG: 0.5, K: 78.2, 'H+AL': 2.3, // CTC = 2 + 0,5 + 0,2 + 2,3 = 5,0
  MO: 12,                              // 2,5 × 1,2 % = 3,0 → diferença 2,0
  'PH-H2O': 5.4, 'PH-CACL2': 4.7,      // diferença 0,7; V% 54 ≥ 20
  AL: 0.3,
};

const regras = (valores: Record<string, number | undefined>) => conferirSolo(valores).map((a) => a.regra);

describe('conferência dos dados brutos de solo (FOR-SOL-001)', () => {
  it('amostra coerente passa sem alerta', () => {
    expect(conferirSolo(BOA)).toEqual([]);
  });

  it('Ca a partir de 5 e Mg a partir de 2,5 mandam repetir', () => {
    expect(regras({ ...BOA, CA: 4.99 })).not.toContain('ca');
    const comCa = conferirSolo({ ...BOA, CA: 5 });
    expect(comCa.find((a) => a.regra === 'ca')).toMatchObject({ gravidade: 'repetir', codigos: ['CA'] });
    expect(regras({ ...BOA, MG: 2.49 })).not.toContain('mg');
    expect(regras({ ...BOA, MG: 2.5 })).toContain('mg');
    expect(gravidadeMaior(conferirSolo({ ...BOA, MG: 3 }))).toBe('repetir');
  });

  it('pH em água menos pH em CaCl₂ precisa ficar entre 0,5 e 1,1, sem os extremos', () => {
    expect(regras({ ...BOA, 'PH-H2O': 5.2, 'PH-CACL2': 4.7 })).toContain('ph');   // 0,50
    expect(regras({ ...BOA, 'PH-H2O': 5.21, 'PH-CACL2': 4.7 })).not.toContain('ph'); // 0,51
    // 6,1 − 5,0 dá 1,0999… em ponto flutuante: lido com duas casas, é 1,10 e acende.
    expect(regras({ ...BOA, 'PH-H2O': 6.1, 'PH-CACL2': 5.0 })).toContain('ph');
    expect(regras({ ...BOA, 'PH-H2O': 6.09, 'PH-CACL2': 5.0 })).not.toContain('ph');
  });

  it('CTC menos 2,5 × MO (%) precisa ficar entre −0,5 e 5', () => {
    // CTC 5,0; MO 20 g/dm³ = 2 % → 5,0 − 5,0 = 0
    expect(regras({ ...BOA, MO: 20 })).not.toContain('ctc-mo');
    // MO 0 → diferença 5,0: no limite, acende
    expect(regras({ ...BOA, MO: 0 })).toContain('ctc-mo');
    // MO 22 g/dm³ → 5,0 − 5,5 = −0,5: no limite, acende
    expect(regras({ ...BOA, MO: 22 })).toContain('ctc-mo');
    expect(regras({ ...BOA, MO: 21.9 })).not.toContain('ctc-mo');
    const alerta = conferirSolo({ ...BOA, MO: 60 }).find((a) => a.regra === 'ctc-mo');
    expect(alerta?.codigos).toEqual(['MO', 'CTC', 'H+AL']);
    expect(alerta?.mensagem).toContain('2,5 × MO = 15,00');
  });

  it('V% mínimo por pH em água segue a tabela da conferência', () => {
    expect(vMinimoPorPh(4.2)).toBe(5);
    expect(vMinimoPorPh(5.1)).toBe(5);
    expect(vMinimoPorPh(5.11)).toBe(10);   // a fórmula da planilha dá 15 aqui
    expect(vMinimoPorPh(5.2)).toBe(10);
    expect(vMinimoPorPh(5.21)).toBe(15);
    expect(vMinimoPorPh(5.6)).toBe(25);
    expect(vMinimoPorPh(5.61)).toBe(30);
    expect(vMinimoPorPh(6)).toBe(45);
    expect(vMinimoPorPh(6.78)).toBe(70);   // a fórmula da planilha dá 75 aqui
    expect(vMinimoPorPh(7)).toBe(90);
    expect(vMinimoPorPh(7.01)).toBe(100);  // a fórmula da planilha dá 0 em 7,01 exato
    expect(vMinimoPorPh(Number.NaN)).toBeUndefined();
  });

  it('V% abaixo do mínimo para o pH acende em V e no pH em água', () => {
    // V% = 2,7 / 5,0 = 54 %; com pH 6,2 o mínimo é 60
    const alerta = conferirSolo({ ...BOA, 'PH-H2O': 6.2, 'PH-CACL2': 5.5, AL: 0 }).find((a) => a.regra === 'v-ph');
    expect(alerta).toMatchObject({ gravidade: 'conferir', codigos: ['V', 'PH-H2O'] });
    expect(alerta?.mensagem).toContain('mínimo de 60');
    expect(regras({ ...BOA, 'PH-H2O': 6.14, 'PH-CACL2': 5.5, AL: 0 })).not.toContain('v-ph'); // mínimo 50
  });

  it('alumínio acima de zero com pH em água acima de 5,6: a conferência lança zero', () => {
    expect(regras({ ...BOA, 'PH-H2O': 5.6, 'PH-CACL2': 4.9 })).not.toContain('al-ph');
    expect(regras({ ...BOA, 'PH-H2O': 5.61, 'PH-CACL2': 4.9 })).toContain('al-ph');
    expect(regras({ ...BOA, 'PH-H2O': 5.61, 'PH-CACL2': 4.9, AL: 0 })).not.toContain('al-ph');
  });

  it('regra sem os valores de que precisa fica de fora', () => {
    expect(conferirSolo({})).toEqual([]);
    expect(conferirSolo({ CA: 2, MO: 80 })).toEqual([]);            // sem Mg, K e H+Al não há CTC
    expect(regras({ ...BOA, 'PH-CACL2': undefined })).not.toContain('ph');
    expect(regras({ CA: Number.NaN, MG: Number.NaN })).toEqual([]);
  });

  it('alertasDo filtra pelo elemento', () => {
    const alertas = conferirSolo({ ...BOA, CA: 6, 'PH-H2O': 5.2, 'PH-CACL2': 4.7 });
    expect(alertasDo(alertas, 'CA').map((a) => a.regra)).toEqual(['ca']);
    expect(alertasDo(alertas, 'PH-CACL2').map((a) => a.regra)).toEqual(['ph']);
    expect(alertasDo(alertas, 'K')).toEqual([]);
  });
});
