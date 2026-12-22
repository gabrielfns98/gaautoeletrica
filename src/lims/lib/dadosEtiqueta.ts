/* ============================================================
   BANCADA — o que a etiqueta mostra além da própria amostra
   ------------------------------------------------------------
   A folha de etiquetas e a reimpressão avulsa montam os dados
   por aqui, e por isso as duas saem iguais.
   ============================================================ */

import type { Amostra, GrupoAnalise, LoteRecepcao } from '../types';

export interface DadosEtiqueta {
  cliente: string;
  grupo?: Pick<GrupoAnalise, 'nome'>;
  pedido?: Pick<LoteRecepcao, 'numero' | 'notaFiscalRemessa'>;
}

export function dadosDaEtiqueta(amostra: Amostra, indices: {
  clientePorId: ReadonlyMap<string, { nome: string }>;
  grupoPorId: ReadonlyMap<string, Pick<GrupoAnalise, 'nome'>>;
  loteRecepcaoPorId: ReadonlyMap<string, Pick<LoteRecepcao, 'numero' | 'notaFiscalRemessa'>>;
}): DadosEtiqueta {
  return {
    cliente: indices.clientePorId.get(amostra.clienteId)?.nome ?? '',
    grupo: indices.grupoPorId.get(amostra.grupoId),
    pedido: indices.loteRecepcaoPorId.get(amostra.loteRecepcaoId),
  };
}
