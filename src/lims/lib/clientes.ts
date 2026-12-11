/* ============================================================
   BANCADA — regras do cadastro de clientes
   ------------------------------------------------------------
   Usadas pela carteira (Clientes) e pelo cadastro rápido do
   balcão (Recepção): as duas portas precisam dar o mesmo código
   e recusar o mesmo documento repetido.
   ============================================================ */

import type { Cliente } from '../types';
import type { OpcaoBusca } from '../components/SelecaoBusca';
import { mascaraDocumento } from './format';

export const soDigitos = (s: string) => s.replace(/\D/g, '');

/**
 * Próximo código da carteira, na série que ela já usa (C1040, C1047…):
 * o maior número com prefixo C, mais um. Carteira vazia começa em C1001.
 */
export function proximoCodigoCliente(clientes: Pick<Cliente, 'codigo'>[]): string {
  const numeros = clientes
    .map((c) => /^C(\d+)$/i.exec(c.codigo.trim())?.[1])
    .filter((n): n is string => Boolean(n))
    .map(Number);
  return `C${numeros.length === 0 ? 1001 : Math.max(...numeros) + 1}`;
}

/** Quem já tem este CNPJ/CPF na carteira (fora o próprio, ao editar). */
export function documentoRepetido<T extends Pick<Cliente, 'id' | 'documento'>>(
  clientes: T[],
  documento: string,
  idProprio?: string,
): T | undefined {
  const alvo = soDigitos(documento);
  if (!alvo) return undefined;
  return clientes.find((c) => c.id !== idProprio && soDigitos(c.documento) === alvo);
}

/** Um cliente como opção da lista com busca: acha por nome, fantasia,
 *  código, CNPJ/CPF (com ou sem pontuação), cidade e segmento. */
export function opcaoDeCliente(c: Cliente): OpcaoBusca {
  return {
    valor: c.id,
    rotulo: c.nome,
    codigo: c.codigo,
    detalhe: [mascaraDocumento(c.documento), c.municipio && `${c.municipio}/${c.uf}`].filter(Boolean).join(' · '),
    palavras: [c.nomeFantasia, c.documento, soDigitos(c.documento), c.municipio, c.segmento],
  };
}

/** Clientes ativos em ordem alfabética, prontos para a lista com busca. */
export function opcoesClientesAtivos(clientes: Cliente[]): OpcaoBusca[] {
  return clientes
    .filter((c) => c.ativo)
    .sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR'))
    .map(opcaoDeCliente);
}
