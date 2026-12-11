import { describe, expect, it } from 'vitest';

import * as catalogo from './catalogo';
import { completarCatalogo } from './completarCatalogo';

interface Elemento { id: string; codigo: string; grupoId: string }
interface Pacote { id: string; codigo: string; grupoId: string; parametroIds: string[]; preco?: number }
interface Gaveta { parametros: Elemento[]; tiposAnalise: Pacote[]; outro?: number }

const ARG: Elemento = { id: 'par-argila', codigo: 'ARG', grupoId: 'solo' };
const AREIA: Elemento = { id: 'par-areia', codigo: 'AREIA', grupoId: 'solo' };
const SILTE: Elemento = { id: 'par-silte', codigo: 'SILTE', grupoId: 'solo' };
const TEXTURA_VELHA: Pacote = { id: 'tpa-sol-textura', codigo: 'SOL GP TEXTURA', grupoId: 'solo', parametroIds: ['par-argila'] };
const TEXTURA_NOVA: Pacote = { ...TEXTURA_VELHA, parametroIds: ['par-areia', 'par-silte', 'par-argila'], preco: 18 };
const CATALOGO = { parametros: [ARG, AREIA, SILTE], tiposAnalise: [TEXTURA_NOVA] };
const ANTERIORES = { 'tpa-sol-textura': [['par-argila']] };

describe('completarCatalogo', () => {
  it('a gaveta guardada antes da textura ganha areia, silte e o pacote novo', () => {
    const guardado: Gaveta = { parametros: [ARG], tiposAnalise: [TEXTURA_VELHA], outro: 1 };
    const saida = completarCatalogo(guardado, CATALOGO, ANTERIORES);
    expect(saida.parametros.map((p) => p.codigo)).toEqual(['ARG', 'AREIA', 'SILTE']);
    expect(saida.tiposAnalise[0].parametroIds).toEqual(['par-areia', 'par-silte', 'par-argila']);
    expect(saida.tiposAnalise[0].preco).toBe(18);
    expect(saida.outro).toBe(1);
  });

  it('o pacote que o laboratório editou fica como está', () => {
    const editado: Pacote = { ...TEXTURA_VELHA, parametroIds: ['par-argila', 'par-x'] };
    const saida = completarCatalogo({ parametros: [ARG], tiposAnalise: [editado] }, CATALOGO, ANTERIORES);
    expect(saida.tiposAnalise[0].parametroIds).toEqual(['par-argila', 'par-x']);
  });

  it('não duplica o código que o laboratório já cadastrou no grupo', () => {
    const proprio: Elemento = { id: 'meu-areia', codigo: 'areia', grupoId: 'solo' };
    const saida = completarCatalogo({ parametros: [ARG, proprio], tiposAnalise: [TEXTURA_VELHA] }, CATALOGO, ANTERIORES);
    expect(saida.parametros.filter((p) => p.codigo.toUpperCase() === 'AREIA')).toHaveLength(1);
    // sem o par-areia do catálogo, o pacote não aponta para um elemento que não existe
    expect(saida.tiposAnalise[0].parametroIds).toEqual(['par-silte', 'par-argila']);
  });

  it('pacote novo do catálogo entra; o que já está igual devolve o mesmo estado', () => {
    const vazio = completarCatalogo<Elemento, Pacote, Gaveta>({ parametros: [ARG, AREIA, SILTE], tiposAnalise: [] }, CATALOGO, ANTERIORES);
    expect(vazio.tiposAnalise.map((t) => t.id)).toEqual(['tpa-sol-textura']);
    const emDia: Gaveta = { parametros: [ARG, AREIA, SILTE], tiposAnalise: [TEXTURA_NOVA] };
    expect(completarCatalogo(emDia, CATALOGO, ANTERIORES)).toBe(emDia);
  });

  it('com o catálogo de verdade: textura de três elementos, fórmulas apontando para eles', () => {
    const textura = catalogo.tiposAnalise.find((t) => t.id === 'tpa-sol-textura');
    const codigos = textura?.parametroIds.map((id) => catalogo.parametros.find((p) => p.id === id)?.codigo);
    expect(codigos).toEqual(['AREIA', 'SILTE', 'ARG']);
    for (const id of ['frm-areia-leitura', 'frm-arg-leitura', 'frm-silte']) {
      const f = catalogo.formulas.find((x) => x.id === id);
      expect(f?.parametroId, id).toBeTruthy();
    }
    const velho = {
      parametros: catalogo.parametros.filter((p) => p.codigo !== 'AREIA' && p.codigo !== 'SILTE'),
      tiposAnalise: catalogo.tiposAnalise.map((t) => (t.id === 'tpa-sol-textura' ? { ...t, parametroIds: ['par-argila'], preco: undefined } : t)),
    };
    const saida = completarCatalogo(velho, catalogo, catalogo.PACOTES_ANTERIORES);
    expect(saida.tiposAnalise.find((t) => t.id === 'tpa-sol-textura')?.parametroIds).toEqual(textura?.parametroIds);
  });
});
