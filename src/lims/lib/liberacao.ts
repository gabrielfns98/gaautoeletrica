/* ============================================================
   BANCADA — liberação da amostra e laudo automático

   Aprovar o último ensaio de uma amostra é o momento em que ela está
   pronta para sair. Até aqui nada acontecia nesse momento: a amostra
   seguia "em análise" e nenhum laudo era criado, de modo que um
   cliente novo chegava à revisão e parava ali — o sistema só tinha os
   laudos que vieram prontos na massa de demonstração.

   Agora a amostra é liberada e entra no laudo do seu lote: o rascunho
   que já existe para o lote e o grupo de análise, ou um novo. Assinar
   continua sendo ato do responsável técnico, na tela de laudos.
   ============================================================ */

import type { Amostra, Ensaio, Laudo, UUID } from '../types';

interface Base {
  amostras: Amostra[];
  ensaios: Ensaio[];
  laudos: Laudo[];
}

/** A amostra pode sair quando tem ensaio e todos estão aprovados. */
export function amostraPronta(amostraId: UUID, ensaios: Ensaio[]): boolean {
  const dela = ensaios.filter((e) => e.amostraId === amostraId);
  return dela.length > 0 && dela.every((e) => e.status === 'aprovado');
}

/** O próximo número de laudo do ano: LA-2026-03301 depois de LA-2026-03300. */
export function proximoNumeroLaudo(laudos: Laudo[], ano: number): string {
  const prefixo = `LA-${ano}-`;
  let maior = 0;
  for (const l of laudos) {
    if (!l.numero.startsWith(prefixo)) continue;
    const n = Number(l.numero.slice(prefixo.length));
    if (Number.isFinite(n) && n > maior) maior = n;
  }
  return `${prefixo}${String(maior + 1).padStart(5, '0')}`;
}

/**
 * Libera as amostras prontas entre as candidatas e as põe num laudo.
 * Devolve as coleções novas, ou as mesmas se nada mudou.
 */
export function liberarAmostras(candidatas: UUID[], base: Base, agora: Date): Base {
  const porId = new Map(base.amostras.map((a) => [a.id, a]));
  const prontas = [...new Set(candidatas)]
    .map((id) => porId.get(id))
    .filter((a): a is Amostra => Boolean(a)
      && a.status !== 'liberada' && a.status !== 'cancelada'
      && amostraPronta(a.id, base.ensaios));
  if (prontas.length === 0) return base;

  const liberadas = new Set(prontas.map((a) => a.id));
  // Liberada é analisada: a amostra segue para o arquivo com a etiqueta,
  // e a data de entrada é a que conta o prazo de guarda.
  const quando = agora.toISOString();
  const amostras = base.amostras.map((a) => (liberadas.has(a.id)
    ? { ...a, status: 'liberada' as const, arquivadaEm: a.arquivadaEm ?? quando }
    : a));

  let laudos = base.laudos;
  const jaEmLaudo = new Set(
    laudos.filter((l) => l.status !== 'cancelado').flatMap((l) => l.amostraIds),
  );
  for (const a of prontas) {
    if (jaEmLaudo.has(a.id)) continue;
    // O rascunho do mesmo lote e do mesmo grupo de análise recebe a amostra.
    const rascunho = laudos.find((l) => l.status === 'rascunho'
      && l.grupoId === a.grupoId
      && l.clienteId === a.clienteId
      && l.amostraIds.some((id) => porId.get(id)?.loteRecepcaoId === a.loteRecepcaoId));
    if (rascunho) {
      laudos = laudos.map((l) => (l.id === rascunho.id ? { ...l, amostraIds: [...l.amostraIds, a.id] } : l));
    } else {
      const numero = proximoNumeroLaudo(laudos, agora.getFullYear());
      laudos = [{
        id: `lau-${numero}`,
        numero,
        clienteId: a.clienteId,
        amostraIds: [a.id],
        grupoId: a.grupoId,
        status: 'rascunho',
        versao: 1,
        enviadoEmail: false,
      }, ...laudos];
    }
    jaEmLaudo.add(a.id);
  }
  return { ...base, amostras, laudos };
}
