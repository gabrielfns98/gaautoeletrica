/* ============================================================
   SAFRA LIMS — arquivo de amostras

   Depois de analisada, a amostra vai para o arquivo com a etiqueta
   e fica guardada pelo prazo do laboratório: é a contraprova se o
   cliente contestar o laudo. O arquivo é acompanhado em ordem
   cronológica — a caixa que entrou primeiro é a primeira a vencer.

   A caixa é o dia de entrada e a matriz: solo não divide caixa com
   folha, porque o prazo de guarda é outro e o descarte também. O
   código já sai em ordem cronológica: SOL-20261210.
   ============================================================ */

import type { Amostra, GrupoAnaliseId, UUID } from '../types';
import { dataISOLocal } from './format';

const DIA = 86_400_000;

/** Prazo de guarda, em dias depois da entrada no arquivo. */
export const GUARDA_PADRAO_DIAS = 90;

const GUARDA_DIAS: Partial<Record<GrupoAnaliseId, number>> = {
  // Perecíveis: tecido, seiva, forragem e água não se conservam por meses.
  foliar: 30, seiva: 15, bromatologia: 30, 'agua-efluentes': 30,
  'derivados-cana': 30, 'produtos-biologicos': 30,
  // Produto comercial: a contraprova fica mais tempo.
  fertilizantes: 180, 'corretivos-agricolas': 180, gesso: 180,
};

export const prazoGuarda = (grupoId: GrupoAnaliseId): number =>
  GUARDA_DIAS[grupoId] ?? GUARDA_PADRAO_DIAS;

/** Com quantos dias de antecedência a caixa aparece como "vence em breve". */
export const AVISO_DIAS = 7;

export type SituacaoArquivo = 'guardada' | 'vencendo' | 'vencida' | 'descartada';

/**
 * Quando a amostra entrou no arquivo. Só entra amostra analisada.
 *
 * O registro de antes do arquivo existir não tem a data: vale a
 * emissão do laudo e, sem ela, o prazo de entrega — nunca depois de
 * agora, porque arquivo no futuro não existe.
 */
export function entradaNoArquivo(a: Amostra, agora: Date, emissaoLaudo?: string): string | undefined {
  if (a.arquivadaEm) return a.arquivadaEm;
  if (a.status !== 'liberada') return undefined;
  const t = Math.min(Date.parse(emissaoLaudo ?? a.prazoEntrega), agora.getTime());
  return Number.isNaN(t) ? undefined : new Date(t).toISOString();
}

export interface AmostraArquivada {
  amostra: Amostra;
  entrada: string;
}

export interface CaixaArquivo {
  /** matriz e dia de entrada: "SOL-20261210" */
  codigo: string;
  grupoId: GrupoAnaliseId;
  /** dia de entrada, aaaa-mm-dd no fuso do laboratório */
  dia: string;
  amostras: AmostraArquivada[];
  guardaDias: number;
  /** a partir de quando a caixa pode ir para o descarte */
  descarteEm: string;
  /** dias até o descarte; zero ou negativo quando o prazo já passou */
  diasParaDescarte: number;
  situacao: SituacaoArquivo;
  /** quando a caixa inteira foi descartada */
  descartadaEm?: string;
}

/**
 * Monta as caixas do arquivo, da mais antiga para a mais nova.
 * `sigla` dá o prefixo da caixa a partir do grupo de análise.
 */
export function montarArquivo(
  amostras: Amostra[],
  sigla: (grupoId: GrupoAnaliseId) => string,
  agora: Date,
  emissaoPorAmostra: Map<UUID, string> = new Map(),
): CaixaArquivo[] {
  const porCodigo = new Map<string, { grupoId: GrupoAnaliseId; dia: string; amostras: AmostraArquivada[] }>();

  for (const a of amostras) {
    const entrada = entradaNoArquivo(a, agora, emissaoPorAmostra.get(a.id));
    if (!entrada) continue;
    const dia = dataISOLocal(entrada);
    const codigo = `${sigla(a.grupoId)}-${dia.replace(/-/g, '')}`;
    const caixa = porCodigo.get(codigo) ?? { grupoId: a.grupoId, dia, amostras: [] };
    caixa.amostras.push({ amostra: a, entrada });
    porCodigo.set(codigo, caixa);
  }

  const caixas: CaixaArquivo[] = [];
  for (const [codigo, { grupoId, dia, amostras: lista }] of porCodigo) {
    lista.sort((x, y) => x.amostra.protocolo.localeCompare(y.amostra.protocolo));
    const guardaDias = prazoGuarda(grupoId);
    // Conta da última entrada do dia: nenhuma amostra sai antes do prazo inteiro.
    const ultima = Math.max(...lista.map((x) => Date.parse(x.entrada)));
    const descarte = ultima + guardaDias * DIA;
    const diasParaDescarte = Math.ceil((descarte - agora.getTime()) / DIA);

    const descartadas = lista.filter((x) => x.amostra.descartadaEm);
    const todas = descartadas.length === lista.length;
    const situacao: SituacaoArquivo = todas ? 'descartada'
      : diasParaDescarte <= 0 ? 'vencida'
      : diasParaDescarte <= AVISO_DIAS ? 'vencendo'
      : 'guardada';

    caixas.push({
      codigo, grupoId, dia, amostras: lista, guardaDias,
      descarteEm: new Date(descarte).toISOString(),
      diasParaDescarte, situacao,
      descartadaEm: todas
        ? descartadas.map((x) => x.amostra.descartadaEm!).sort().at(-1)
        : undefined,
    });
  }

  return caixas.sort((a, b) => a.dia.localeCompare(b.dia) || a.codigo.localeCompare(b.codigo));
}

/* ---------------- Massa de demonstração ---------------- */

const HORA = 3_600_000;

/**
 * Arquivo de uma amostra da demonstração: entrou um dia depois do
 * prazo de entrega (ou há pouco, se liberou antes dele); o que venceu
 * a guarda há mais de quatro dias já foi descartado, o que venceu há
 * menos espera o descarte — é o que a tela do arquivo tem de mostrar.
 * Sem sorteio, para não mexer no resto da massa.
 */
export function arquivoDaDemonstracao(a: Amostra, agora: Date): Partial<Amostra> | undefined {
  if (a.status !== 'liberada' || a.arquivadaEm) return undefined;
  const entrada = Math.min(Date.parse(a.prazoEntrega) + 24 * HORA, agora.getTime() - 2 * HORA);
  if (Number.isNaN(entrada)) return undefined;
  const vence = entrada + prazoGuarda(a.grupoId) * 24 * HORA;
  const descartada = vence < agora.getTime() - 4 * 24 * HORA;
  return descartada
    ? { arquivadaEm: new Date(entrada).toISOString(), descartadaEm: new Date(vence + 2 * 24 * HORA).toISOString() }
    : { arquivadaEm: new Date(entrada).toISOString() };
}

/**
 * Demonstração guardada no navegador antes de o arquivo existir: as
 * amostras liberadas chegam sem data de arquivo, e todas apareceriam
 * vencidas de uma vez. Completa do mesmo jeito que a massa nova.
 */
export function completarArquivoDemonstracao<T extends { amostras: Amostra[] }>(estado: T, agora: Date): T {
  let mudou = false;
  const amostras = estado.amostras.map((a) => {
    const arquivo = arquivoDaDemonstracao(a, agora);
    if (!arquivo) return a;
    mudou = true;
    return { ...a, ...arquivo };
  });
  return mudou ? { ...estado, amostras } : estado;
}
