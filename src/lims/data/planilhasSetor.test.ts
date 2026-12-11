import { describe, expect, it } from 'vitest';

import { PLANILHAS_SETOR, alturaDaLinha, colunasDoFormulario, planilhasDoGrupo } from './planilhasSetor';
import { grupos } from './catalogo';

describe('planilhas do setor', () => {
  it('as dez planilhas de controle dos fertilizantes, na ordem do laboratório', () => {
    expect(planilhasDoGrupo('fertilizantes').map((p) => p.id)).toEqual([
      'fert-npk', 'fert-macro', 'fert-micros', 'fert-metais', 'fert-metais-pesados',
      'fert-s-umidade', 'fert-fq-01', 'fert-fq-02', 'fert-dureza', 'fert-material-inerte',
    ]);
    expect(planilhasDoGrupo('solo')).toEqual([]);
  });

  it('cada planilha é de uma análise cadastrada e tem id único', () => {
    const ids = PLANILHAS_SETOR.map((p) => p.id);
    expect(new Set(ids).size).toBe(ids.length);
    for (const p of PLANILHAS_SETOR) expect(grupos.some((g) => g.id === p.grupoId)).toBe(true);
  });

  /* O formulário em branco não leva número de série, TAG, lote nem
     data do laboratório: isso o analista escreve na folha. */
  it('nenhuma casa vem preenchida com dado de equipamento ou de lote', () => {
    const texto = JSON.stringify(PLANILHAS_SETOR);
    expect(texto).not.toMatch(/\b(19|20)\d{2}-\d{2}-\d{2}\b/);
    expect(texto).not.toMatch(/\d{2}\/\d{2}\/\d{4}/);
    expect(texto).not.toMatch(/\bS\/?N\b|N[ºo°]\s*S[ée]rie\s*\d/i);
  });

  it('a linha tem entre 5 e 8 mm e o formulário cabe na folha', () => {
    for (const p of PLANILHAS_SETOR) {
      const h = alturaDaLinha(p);
      expect(h, p.id).toBeGreaterThanOrEqual(5);
      expect(h, p.id).toBeLessThanOrEqual(8);
      for (const f of p.formularios) {
        expect(f.linhas, `${p.id} ${f.titulo}`).toBeGreaterThanOrEqual(20);
        expect(colunasDoFormulario(f), `${p.id} ${f.titulo}`).toBeLessThanOrEqual(40);
      }
    }
  });

  it('o de enxofre e umidade vai em pé, com os dois formulários lado a lado', () => {
    const p = PLANILHAS_SETOR.find((x) => x.id === 'fert-s-umidade')!;
    expect(p.orientacao).toBe('retrato');
    expect(p.formularios.map((f) => f.titulo)).toEqual(['ENXOFRE (S)', 'UMIDADE']);
  });
});
