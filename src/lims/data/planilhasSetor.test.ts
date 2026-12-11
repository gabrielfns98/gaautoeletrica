import { describe, expect, it } from 'vitest';

import {
  AREA_UTIL, PLANILHAS_SETOR, alturaDaLinha, alturaOcupada, colunasDoFormulario, planilhasDoGrupo, textoDaFaixa,
} from './planilhasSetor';
import { PADROES_REFERENCIA, faixaDoPadrao, grupos, padraoDoGrupo, parametros } from './catalogo';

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

  it('a linha tem entre 5 e 8 mm (ou o mínimo da folha) e o formulário cabe na folha', () => {
    for (const p of PLANILHAS_SETOR) {
      const h = alturaDaLinha(p);
      expect(h, p.id).toBeGreaterThanOrEqual(p.linhaMinima ?? 5);
      expect(h, p.id).toBeLessThanOrEqual(8);
      // Com a linha calculada, cabeçalho, títulos, faixa, linhas e rodapé cabem na área útil.
      expect(alturaOcupada(p), p.id).toBeLessThanOrEqual(AREA_UTIL[p.orientacao].altura + 1e-9);
      for (const f of p.formularios) {
        expect(f.linhas, `${p.id} ${f.titulo}`).toBeGreaterThanOrEqual(20);
        expect(colunasDoFormulario(f), `${p.id} ${f.titulo}`).toBeLessThanOrEqual(40);
      }
    }
  });

  /* A folha do laboratório se chama "PANILHA RESULTADOS FOLIAR": o título
     sai corrigido, com as mesmas colunas e as mesmas 39 linhas. */
  it('o foliar tem a folha da matéria seca, em pé, e depois a de macro e micro', () => {
    const [p, macro, ...outras] = planilhasDoGrupo('foliar');
    expect(outras).toEqual([]);
    expect(macro.id).toBe('fol-macro-micro');
    expect(p.orientacao).toBe('retrato');
    expect(p.complementar).toBe(true);
    const [f] = p.formularios;
    expect(f.titulo).toBe('PLANILHA RESULTADOS FOLIAR');
    expect(f.identificacao).toEqual(['AMOSTRA Nº']);
    expect(f.grupos.flatMap((g) => g.colunas)).toEqual(['PESO INICIAL', 'PESO FINAL', 'UMIDADE', 'MATÉRIA SECA']);
    expect(f.linhas).toBe(39);
    expect(PLANILHAS_SETOR.filter((x) => x.grupoId === 'fertilizantes').every((x) => !x.complementar)).toBe(true);
  });

  /* A folha de macro e micro do laboratório ("PANILHA RESULTADOS MACRO E
     MICRO FOLIAR"): deitada, 45 linhas, o N pelo V.G., o 1 sob os macros
     e o 50 sob os micros, e no alto a faixa do PIATV 4. */
  it('a folha de macro e micro do foliar é a das análises, com o padrão no alto', () => {
    const p = PLANILHAS_SETOR.find((x) => x.id === 'fol-macro-micro')!;
    expect(p.orientacao).toBe('paisagem');
    expect(p.complementar).toBeFalsy();
    const [f, ...outros] = p.formularios;
    expect(outros).toEqual([]);
    expect(f.titulo).toBe('PLANILHA RESULTADOS MACRO E MICRO FOLIAR');
    expect(f.identificacao).toEqual(['AMOSTRA Nº', 'ANÁLISE']);
    expect(f.linhas).toBe(45);
    expect(f.grupos.map((g) => g.rotulo ?? '')).toEqual([
      'N', 'P', 'K', 'Ca', 'Mg', 'Zn', 'B', 'Cu', 'Fe', 'Mn', 'Se', 'Al', 'S', 'Co', 'Mo', 'Na', '',
    ]);
    expect(f.grupos[0].colunas).toEqual(['V.G.', 'N g/kg']);
    expect(f.grupos.slice(1, 5).map((g) => [g.unidade, ...g.colunas])).toEqual(Array(4).fill(['g/kg', '1']));
    expect(f.grupos.slice(5, 11).map((g) => [g.unidade, ...g.colunas])).toEqual(Array(6).fill(['mg/kg', '50']));
    expect(f.padrao?.nome).toBe('PIATV 4');
    // A faixa sai sob os onze elementos que o padrão traz, e o S está entre eles.
    const comFaixa = f.grupos.filter((g) => f.padrao && faixaDoPadrao(f.padrao, g.codigo)).map((g) => g.rotulo);
    expect(comFaixa).toEqual(['N', 'P', 'K', 'Ca', 'Mg', 'Zn', 'B', 'Cu', 'Fe', 'Mn', 'S']);
    // 45 linhas + a do padrão, mais apertadas que o piso de 5 mm, como a folha do laboratório.
    expect(alturaDaLinha(p)).toBeGreaterThan(3.3);
    expect(alturaDaLinha(p)).toBeLessThan(3.5);
  });

  it('o padrão de referência só traz elemento cadastrado, com a faixa do menor para o maior', () => {
    expect(padraoDoGrupo('foliar')?.nome).toBe('PIATV 4');
    expect(padraoDoGrupo('solo')).toBeUndefined();
    for (const padrao of PADROES_REFERENCIA) {
      const doGrupo = parametros.filter((x) => x.grupoId === padrao.grupoId);
      for (const [codigo, [minimo, maximo]] of Object.entries(padrao.faixas)) {
        expect(doGrupo.some((x) => x.codigo === codigo), `${padrao.nome} ${codigo}`).toBe(true);
        expect(minimo, `${padrao.nome} ${codigo}`).toBeLessThan(maximo);
      }
    }
    // Na folha o zinco vem "83,3-48,2": aqui sai do menor para o maior.
    expect(padraoDoGrupo('foliar')?.faixas['ZN-FOL']).toEqual([48.2, 83.3]);
    expect(textoDaFaixa([41, 55.47])).toBe('41–\u200b55,47');
    // O código do cadastro é texto livre: nome herdado do objeto não vira faixa.
    const piatv = padraoDoGrupo('foliar')!;
    expect(faixaDoPadrao(piatv, 'N-FOL')).toEqual([41, 55.47]);
    for (const codigo of ['constructor', 'toString', '__proto__', 'SE-FOL', undefined]) {
      expect(faixaDoPadrao(piatv, codigo), String(codigo)).toBeUndefined();
    }
  });

  it('o de enxofre e umidade vai em pé, com os dois formulários lado a lado', () => {
    const p = PLANILHAS_SETOR.find((x) => x.id === 'fert-s-umidade')!;
    expect(p.orientacao).toBe('retrato');
    expect(p.formularios.map((f) => f.titulo)).toEqual(['ENXOFRE (S)', 'UMIDADE']);
  });
});
