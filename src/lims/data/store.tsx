/* ============================================================
   BANCADA — estado da aplicação
   Camada única de leitura e escrita. As funções de mutação têm
   a mesma assinatura que terão quando apontarem para o Supabase,
   então trocar a fonte não altera as telas.

   A massa de demonstração vive em memória: os traces de
   estabilização somam alguns megabytes e não cabem com folga no
   localStorage. Só preferências leves são persistidas.
   ============================================================ */

import {
  createContext, useCallback, useContext, useEffect, useMemo, useReducer, useRef, useState,
} from 'react';
import type { ReactNode } from 'react';
import { toast } from 'sonner';

import * as catalogo from './catalogo';
import { completarCatalogo } from './completarCatalogo';
import { COM_BANCO, supabase } from './supabase';
import { apagarEstado, deslocarDatas, gravarEstado, lerEstado, type Gaveta } from './persistencia';
import { completarArquivoDemonstracao } from '../lib/arquivo';
import { completarEtiquetasDemonstracao } from '../lib/etiquetas';
import { liberarAmostras } from '../lib/liberacao';
import {
  apagarEnsaio,
  carregarBancada, gravarAmostra, gravarCadastro, gravarCalibracao, gravarCliente, gravarCurva,
  gravarEnsaio, gravarEnsaios, gravarImportacao,
  gravarEstagio, gravarLaudo, gravarLegenda, gravarLeitura, gravarMovimento,
  gravarNota, gravarPapel, gravarRecepcao, gravarRegistroCQ, gravarResultados,
  gravarStatusAmostra, gravarTitulo, gravarUsuario,
} from './repositorio';
import type { CargaBancada } from './repositorio';
import { Carregando, Entrar, FalhaCarga } from '../components/acesso';
import { PAPEIS_PADRAO } from '../lib/rbac';
import { adiado } from '../escopo';
import { CRITERIOS, avaliarCQ, calcularCalibracao } from '../lib/ph';
import { completarFormulas, entradasDerivadas } from '../lib/formula';
import { apurarNotaServico } from '../lib/fiscal';
import type {
  Amostra, AmostraControle, Calibracao, Cliente, Contato, EntradaResultado, Ensaio, Equipamento,
  GrupoAnalise, Interacao, ItemEstoque, Laudo, LeituraPh, LoteReagente,
  LoteRecepcao, Modulo, MovimentoEstoque, NotaFiscal, Oportunidade, Orcamento,
  Papel, Parametro, Permissao, PontoCalibracao, RegistroAuditoria, RegistroCQ,
  StatusAmostra, StatusEnsaio, TabelaPreco, TipoAnalise, Titulo, Unidade, Usuario, UUID,
  Bandeja, ColecaoCadastro, Convenio, CriterioAceitacao, Curva, Importacao,
  Legenda, Metodologia, RegraDesconto, ItemSimples,
  Formula, ModeloImportacao, ModeloLaudo, TipoEquipamento, VerificacaoEquipamento,
  TabelaRecomendacao, RecomendacaoCultura,
  ProgramaProficiencia, RodadaProficiencia, ResultadoProficiencia,
} from '../types';

/* ---------------- Formato do estado ---------------- */

export interface EstadoBancada {
  unidades: Unidade[];
  unidadeAtivaId: UUID;
  usuarios: Usuario[];
  usuarioAtualId: UUID;
  papeis: Papel[];
  grupos: GrupoAnalise[];
  tiposAnalise: TipoAnalise[];
  curvas: Curva[];
  legendas: Legenda[];
  metodologias: Metodologia[];
  bandejas: Bandeja[];
  profundidades: ItemSimples[];
  culturas: ItemSimples[];
  tiposCliente: ItemSimples[];
  convenios: Convenio[];
  regrasDesconto: RegraDesconto[];
  observacoesFixas: ItemSimples[];
  parametros: Parametro[];
  clientes: Cliente[];
  contatos: Contato[];
  oportunidades: Oportunidade[];
  interacoes: Interacao[];
  tabelasPreco: TabelaPreco[];
  lotesRecepcao: LoteRecepcao[];
  amostras: Amostra[];
  ensaios: Ensaio[];
  leiturasPh: LeituraPh[];
  equipamentos: Equipamento[];
  tiposEquipamento: TipoEquipamento[];
  verificacoesEquipamento: VerificacaoEquipamento[];
  modelosImportacao: ModeloImportacao[];
  formulas: Formula[];
  modelosLaudo: ModeloLaudo[];
  tabelasRecomendacao: TabelaRecomendacao[];
  recomendacoesCultura: RecomendacaoCultura[];
  programasProficiencia: ProgramaProficiencia[];
  rodadasProficiencia: RodadaProficiencia[];
  resultadosProficiencia: ResultadoProficiencia[];
  calibracoes: Calibracao[];
  amostrasControle: AmostraControle[];
  registrosCQ: RegistroCQ[];
  laudos: Laudo[];
  orcamentos: Orcamento[];
  titulos: Titulo[];
  notasFiscais: NotaFiscal[];
  itensEstoque: ItemEstoque[];
  lotesReagente: LoteReagente[];
  movimentosEstoque: MovimentoEstoque[];
  auditoria: RegistroAuditoria[];
  importacoes: Importacao[];
  criterios: CriterioAceitacao[];
}

/**
 * O sistema como um laboratório o recebe: o catálogo de referência
 * pronto e nada mais.
 *
 * Nenhum cliente, nenhuma amostra, nenhum laudo. Uma instalação que
 * já nasce com movimento inventado convida alguém a emitir um
 * documento a partir de um dado que ninguém mediu, e esconde do
 * laboratório o trabalho real de configurar a própria operação.
 */
function estadoVazio(): EstadoBancada {
  return {
    /* --- Identidade e acesso: o mínimo para abrir o sistema --- */
    unidades: catalogo.unidades,
    unidadeAtivaId: catalogo.unidades[0].id,
    usuarios: catalogo.usuarios,
    usuarioAtualId: catalogo.usuarioAtual.id,
    papeis: PAPEIS_PADRAO,

    /* --- Catálogo de referência: acompanha o sistema --- */
    grupos: catalogo.grupos,
    parametros: catalogo.parametros,
    tiposAnalise: catalogo.tiposAnalise,
    legendas: catalogo.legendas,
    formulas: catalogo.formulas,
    metodologias: catalogo.metodologias,
    criterios: catalogo.criterios,
    bandejas: catalogo.bandejas,
    profundidades: catalogo.profundidades,
    culturas: catalogo.culturas,
    tiposCliente: catalogo.tiposCliente,
    observacoesFixas: catalogo.observacoesFixas,
    tiposEquipamento: catalogo.tiposEquipamento,
    modelosImportacao: catalogo.modelosImportacao,
    modelosLaudo: catalogo.modelosLaudo,
    tabelasRecomendacao: catalogo.tabelasRecomendacao,
    recomendacoesCultura: catalogo.recomendacoesCultura,
    programasProficiencia: catalogo.programasProficiencia,

    /* --- Operação: tudo que pertence a um laboratório específico --- */
    clientes: [],
    contatos: [],
    tabelasPreco: [],
    convenios: [],
    regrasDesconto: [],
    oportunidades: [],
    interacoes: [],
    orcamentos: [],
    lotesRecepcao: [],
    amostras: [],
    ensaios: [],
    leiturasPh: [],
    laudos: [],
    equipamentos: [],
    verificacoesEquipamento: [],
    calibracoes: [],
    curvas: [],
    amostrasControle: [],
    registrosCQ: [],
    rodadasProficiencia: [],
    resultadosProficiencia: [],
    titulos: [],
    notasFiscais: [],
    itensEstoque: [],
    lotesReagente: [],
    movimentosEstoque: [],
    auditoria: [],
    importacoes: [],
  };
}

/** As coleções que a demonstração preenche; o catálogo não se toca. */
export type Demonstracao = Partial<EstadoBancada>;

const CHAVE_DEMO = 'bancada:demonstracao';

function lembrarDemonstracao(ligada: boolean): void {
  try {
    localStorage.setItem(CHAVE_DEMO, ligada ? '1' : '0');
  } catch {
    // Sem persistir, a escolha vale só nesta aba. Melhor que falhar.
  }
}

/**
 * Se a massa de demonstração deve entrar nesta sessão.
 *
 * Três portas, em ordem de precedência, porque servem a gente
 * diferente:
 *
 * 1. `?demo=0` ou `?demo=1` no endereço — para mandar a alguém o
 *    link do sistema já no estado que se quer mostrar, sem pedir
 *    que procure um botão em Configurações.
 * 2. A escolha guardada no navegador, de quem apertou o botão.
 * 3. A variável de ambiente, de quem publicou.
 *
 * O endereço também grava a escolha: sem isso ela se perderia no
 * primeiro clique do menu, que troca de rota e descarta a busca.
 */
export function demonstracaoPedida(): boolean {
  try {
    const pedido = new URLSearchParams(window.location.search).get('demo');
    if (pedido === '0' || pedido === '1') {
      lembrarDemonstracao(pedido === '1');
      return pedido === '1';
    }
  } catch {
    // Sem window (teste, renderização fora do navegador): segue adiante.
  }
  try {
    const guardado = localStorage.getItem(CHAVE_DEMO);
    if (guardado !== null) return guardado === '1';
  } catch {
    // Navegação privada ou site data bloqueado: vale o ambiente.
  }
  return import.meta.env.VITE_BANCADA_DEMO === '1';
}

/**
 * Carrega a massa sob demanda.
 *
 * `import()` e não `import` de topo: assim o gerador — que é o
 * maior arquivo do sistema e constrói mil amostras com traços de
 * estabilização — fica num pedaço separado do pacote, e uma
 * instalação que nunca pede demonstração nem chega a baixá-lo.
 */
async function carregarMassa(): Promise<Demonstracao> {
  const d = await import('./demonstracao');
  return {
    unidades: d.unidades,
    usuarios: d.usuarios,
    clientes: d.clientes,
    contatos: d.contatos,
    tabelasPreco: d.tabelasPreco,
    convenios: d.convenios,
    regrasDesconto: d.regrasDesconto,
    oportunidades: d.oportunidades,
    interacoes: d.interacoes,
    orcamentos: d.orcamentos,
    lotesRecepcao: d.lotesRecepcao,
    amostras: d.amostras,
    ensaios: d.ensaios,
    leiturasPh: d.leiturasPh,
    laudos: d.laudos,
    equipamentos: d.equipamentos,
    verificacoesEquipamento: d.verificacoesEquipamento,
    calibracoes: d.calibracoes,
    curvas: d.curvas,
    amostrasControle: d.amostrasControle,
    registrosCQ: d.registrosCQ,
    rodadasProficiencia: d.rodadasProficiencia,
    resultadosProficiencia: d.resultadosProficiencia,
    titulos: d.titulos,
    notasFiscais: d.notasFiscais,
    itensEstoque: d.itensEstoque,
    lotesReagente: d.lotesReagente,
    movimentosEstoque: d.movimentosEstoque,
    auditoria: d.auditoria,
  };
}

/* ---------------- Ações ---------------- */

type Acao =
  | { tipo: 'trocar-usuario'; usuarioId: UUID }
  | { tipo: 'trocar-unidade'; unidadeId: UUID }
  | { tipo: 'registrar-leitura'; leitura: LeituraPh; valor: number }
  | { tipo: 'salvar-calibracao'; calibracao: Calibracao }
  | { tipo: 'atualizar-ensaio'; ensaioId: UUID; dados: Partial<Ensaio> }
  | { tipo: 'lancar-resultados'; entradas: EntradaResultado[]; analistaId: UUID }
  | { tipo: 'atualizar-amostra'; amostraId: UUID; dados: Partial<Amostra> }
  | { tipo: 'descartar-amostras'; amostraIds: UUID[]; quando: string }
  /* valor ausente desfaz a marca (impressão cancelada no diálogo) */
  | { tipo: 'marcar-etiquetas'; marcas: Record<UUID, string | undefined> }
  | { tipo: 'criar-recepcao'; lote: LoteRecepcao; amostras: Amostra[]; ensaios: Ensaio[] }
  | { tipo: 'incluir-ensaios'; ensaios: Ensaio[] }
  | { tipo: 'remover-ensaio'; ensaioId: UUID }
  | { tipo: 'atualizar-laudo'; laudoId: UUID; dados: Partial<Laudo> }
  | { tipo: 'criar-laudo'; laudo: Laudo }
  | { tipo: 'criar-nota'; nota: NotaFiscal; titulo?: Titulo }
  | { tipo: 'atualizar-nota'; notaId: UUID; dados: Partial<NotaFiscal> }
  | { tipo: 'atualizar-titulo'; tituloId: UUID; dados: Partial<Titulo> }
  | { tipo: 'criar-titulo'; titulo: Titulo }
  | { tipo: 'mover-oportunidade'; oportunidadeId: UUID; estagio: Oportunidade['estagio'] }
  | { tipo: 'salvar-cliente'; cliente: Cliente }
  | { tipo: 'registrar-interacao'; interacao: Interacao }
  | { tipo: 'movimentar-estoque'; movimento: MovimentoEstoque }
  | { tipo: 'salvar-usuario'; usuario: Usuario }
  | { tipo: 'salvar-papel'; papel: Papel }
  | { tipo: 'salvar-curva'; curva: Curva }
  | { tipo: 'salvar-legenda'; legenda: Legenda }
  | { tipo: 'registrar-cq'; registro: RegistroCQ }
  | { tipo: 'salvar-cadastro'; colecao: ColecaoCadastro; item: { id: UUID } }
  | { tipo: 'registrar-importacao'; importacao: Importacao }
  | { tipo: 'salvar-modelo-importacao'; modelo: ModeloImportacao }
  | { tipo: 'auditar'; registro: RegistroAuditoria }
  | { tipo: 'carregar'; carga: CargaBancada }
  | { tipo: 'carregar-demonstracao'; dados: Demonstracao }
  | { tipo: 'carregar-salvo'; estado: EstadoBancada }
  | { tipo: 'liberar-amostras'; amostraIds: UUID[]; agora: string }
  | { tipo: 'restaurar' };

const substituir = <T extends { id: UUID }>(lista: T[], item: T): T[] => {
  const i = lista.findIndex((x) => x.id === item.id);
  return i === -1 ? [item, ...lista] : lista.map((x) => (x.id === item.id ? item : x));
};

const mesclar = <T extends { id: UUID }>(lista: T[], id: UUID, dados: Partial<T>): T[] =>
  lista.map((x) => (x.id === id ? { ...x, ...dados } : x));

function redutor(estado: EstadoBancada, acao: Acao): EstadoBancada {
  switch (acao.tipo) {
    /* Carga do banco: substitui o estado inteiro, sem sobra de demonstração. */
    case 'carregar':
      return {
        ...estado,
        ...acao.carga,
        unidadeAtivaId: acao.carga.unidades[0]?.id ?? estado.unidadeAtivaId,
      };

    /* Qualquer cadastro, pela mesma porta: a coleção é o endereço. */
    case 'salvar-cadastro': {
      const lista = estado[acao.colecao] as Array<{ id: UUID }>;
      return { ...estado, [acao.colecao]: substituir(lista, acao.item) };
    }

    case 'registrar-importacao':
      return { ...estado, importacoes: [acao.importacao, ...estado.importacoes] };

    case 'trocar-usuario':
      return { ...estado, usuarioAtualId: acao.usuarioId };
    case 'trocar-unidade':
      return { ...estado, unidadeAtivaId: acao.unidadeId };

    case 'registrar-leitura': {
      const param = estado.parametros.find((p) => p.id === acao.leitura.parametroId);
      const casas = param?.casasDecimais ?? 2;
      return {
        ...estado,
        leiturasPh: [acao.leitura, ...estado.leiturasPh],
        ensaios: mesclar(estado.ensaios, acao.leitura.ensaioId, {
          status: 'lido',
          valor: Number(acao.valor.toFixed(casas)),
          analistaId: acao.leitura.analistaId,
          dataLeitura: acao.leitura.dataHora,
          leituraPhId: acao.leitura.id,
          foraDeFaixa:
            param?.limiteInferior !== undefined &&
            (acao.valor < param.limiteInferior || acao.valor > (param.limiteSuperior ?? Infinity)),
        } as Partial<Ensaio>),
      };
    }

    case 'salvar-calibracao': {
      // a nova calibração vence as anteriores do mesmo equipamento
      const antigas = estado.calibracoes.map((c) =>
        c.equipamentoId === acao.calibracao.equipamentoId && c.status === 'valida'
          ? { ...c, status: 'vencida' as const }
          : c,
      );
      return { ...estado, calibracoes: [acao.calibracao, ...antigas] };
    }

    case 'atualizar-ensaio':
      return { ...estado, ensaios: mesclar(estado.ensaios, acao.ensaioId, acao.dados) };

    case 'lancar-resultados': {
      const agora = new Date().toISOString();
      const porEnsaio = new Map(acao.entradas.map((e) => [e.ensaioId, e]));
      const tocadas = new Set<UUID>();

      const ensaios = estado.ensaios.map((e) => {
        const entrada = porEnsaio.get(e.id);
        if (!entrada) return e;
        const { valor } = entrada;
        const param = estado.parametros.find((p) => p.id === e.parametroId);
        tocadas.add(e.amostraId);
        return {
          ...e,
          status: 'lido' as const,
          valor: Number(valor.toFixed(param?.casasDecimais ?? 2)),
          // Sem leitura, o valor foi digitado direto: a leitura antiga não vale mais.
          leitura: entrada.leitura,
          analistaId: acao.analistaId,
          dataLeitura: agora,
          foraDeFaixa:
            param?.limiteInferior !== undefined &&
            (valor < param.limiteInferior || valor > (param.limiteSuperior ?? Infinity)),
        };
      });

      // a amostra que recebeu resultado sai da recepção e entra em análise
      const amostras = estado.amostras.map((a) =>
        tocadas.has(a.id) && (a.status === 'recebida' || a.status === 'preparo')
          ? { ...a, status: 'em-analise' as const }
          : a);

      return { ...estado, ensaios, amostras };
    }

    case 'atualizar-amostra':
      return { ...estado, amostras: mesclar(estado.amostras, acao.amostraId, acao.dados) };

    case 'descartar-amostras': {
      const ids = new Set(acao.amostraIds);
      return {
        ...estado,
        amostras: estado.amostras.map((a) => (ids.has(a.id) && !a.descartadaEm
          ? { ...a, descartadaEm: acao.quando }
          : a)),
      };
    }

    case 'marcar-etiquetas':
      return {
        ...estado,
        amostras: estado.amostras.map((a) => (a.id in acao.marcas
          ? { ...a, etiquetaImpressaEm: acao.marcas[a.id] }
          : a)),
      };

    case 'salvar-modelo-importacao':
      return {
        ...estado,
        modelosImportacao: estado.modelosImportacao.some((m) => m.id === acao.modelo.id)
          ? estado.modelosImportacao.map((m) => (m.id === acao.modelo.id ? acao.modelo : m))
          : [acao.modelo, ...estado.modelosImportacao],
      };

    case 'incluir-ensaios':
      return { ...estado, ensaios: [...acao.ensaios, ...estado.ensaios] };

    case 'remover-ensaio':
      return { ...estado, ensaios: estado.ensaios.filter((e) => e.id !== acao.ensaioId) };

    case 'criar-recepcao':
      return {
        ...estado,
        lotesRecepcao: [acao.lote, ...estado.lotesRecepcao],
        amostras: [...acao.amostras, ...estado.amostras],
        ensaios: [...acao.ensaios, ...estado.ensaios],
      };

    case 'criar-laudo':
      return { ...estado, laudos: [acao.laudo, ...estado.laudos] };
    case 'atualizar-laudo':
      return { ...estado, laudos: mesclar(estado.laudos, acao.laudoId, acao.dados) };

    case 'criar-nota':
      return {
        ...estado,
        notasFiscais: [acao.nota, ...estado.notasFiscais],
        titulos: acao.titulo ? [acao.titulo, ...estado.titulos] : estado.titulos,
      };
    case 'atualizar-nota':
      return { ...estado, notasFiscais: mesclar(estado.notasFiscais, acao.notaId, acao.dados) };

    case 'criar-titulo':
      return { ...estado, titulos: [acao.titulo, ...estado.titulos] };
    case 'atualizar-titulo':
      return { ...estado, titulos: mesclar(estado.titulos, acao.tituloId, acao.dados) };

    case 'mover-oportunidade':
      return {
        ...estado,
        oportunidades: mesclar(estado.oportunidades, acao.oportunidadeId, {
          estagio: acao.estagio,
          ultimaInteracao: new Date().toISOString(),
          probabilidade: acao.estagio === 'ganho' ? 100 : acao.estagio === 'perdido' ? 0 : undefined,
        } as Partial<Oportunidade>),
      };

    case 'salvar-cliente':
      return { ...estado, clientes: substituir(estado.clientes, acao.cliente) };

    case 'registrar-interacao':
      return { ...estado, interacoes: [acao.interacao, ...estado.interacoes] };

    case 'movimentar-estoque': {
      const sinal = acao.movimento.tipo === 'entrada' ? 1 : -1;
      return {
        ...estado,
        movimentosEstoque: [acao.movimento, ...estado.movimentosEstoque],
        itensEstoque: estado.itensEstoque.map((i) =>
          i.id === acao.movimento.itemId
            ? { ...i, saldo: Math.max(0, Number((i.saldo + sinal * acao.movimento.quantidade).toFixed(3))) }
            : i,
        ),
      };
    }

    case 'salvar-usuario':
      return { ...estado, usuarios: substituir(estado.usuarios, acao.usuario) };
    case 'salvar-papel':
      return { ...estado, papeis: substituir(estado.papeis, acao.papel) };

    case 'salvar-curva':
      return { ...estado, curvas: substituir(estado.curvas, acao.curva) };
    case 'salvar-legenda':
      return { ...estado, legendas: substituir(estado.legendas, acao.legenda) };

    case 'registrar-cq':
      return { ...estado, registrosCQ: [acao.registro, ...estado.registrosCQ] };

    case 'auditar':
      return { ...estado, auditoria: [acao.registro, ...estado.auditoria].slice(0, 400) };

    /* A massa entra por cima do estado vazio e só nas coleções de
       operação: o catálogo que o laboratório já ajustou continua
       como estava. */
    case 'carregar-demonstracao':
      return { ...estado, ...acao.dados, unidadeAtivaId: acao.dados.unidades?.[0]?.id ?? estado.unidadeAtivaId };

    /* O que estava guardado neste navegador. Por baixo vai o estado
       vazio: uma coleção que surgiu depois de guardado chega vazia em
       vez de indefinida. */
    case 'carregar-salvo':
      return { ...estadoVazio(), ...acao.estado };

    /* Vem logo depois de uma aprovação, e por isso enxerga o estado já
       com ela: aprovar em lote despacha uma de cada vez, e só a última
       do lote encontra a amostra inteira aprovada. */
    case 'liberar-amostras': {
      const r = liberarAmostras(acao.amostraIds, estado, new Date(acao.agora));
      return r.amostras === estado.amostras && r.laudos === estado.laudos
        ? estado
        : { ...estado, amostras: r.amostras, laudos: r.laudos };
    }

    case 'restaurar':
      return estadoVazio();

    default:
      return estado;
  }
}

/* ---------------- Contexto ---------------- */

export type Tema = 'dark' | 'light';

export type ModoBancada = 'demonstracao' | 'banco';

interface ContextoBancada {
  estado: EstadoBancada;
  despachar: React.Dispatch<Acao>;
  /** 'banco' lê e grava no Supabase; 'demonstracao' roda só em memória. */
  modo: ModoBancada;
  sair: () => Promise<void>;
  recarregar: () => Promise<void>;
  usuario: Usuario;
  papel: Papel | undefined;
  unidade: Unidade;
  tema: Tema;
  alternarTema: () => void;
  /** Verifica permissão do usuário ativo. */
  pode: (permissao: Permissao) => boolean;
  podeVerModulo: (modulo: Modulo) => boolean;
  /** Registra na trilha de auditoria. */
  auditar: (acao: string, entidade: string, entidadeId: string, detalhe: string) => void;
  /** Se a massa de demonstração está carregada nesta sessão. */
  demonstracao: boolean;
  /** O papel do usuário de verdade; `papel` é o que está sendo mostrado. */
  papelReal: Papel | undefined;
  /** Se este usuário pode usar o "ver como". */
  podeVerComo: boolean;
  /** Mostra o sistema como outro papel; `null` volta ao papel real. */
  verComo: (papelId: string | null) => void;
  /** Liga a massa de demonstração, ou devolve o sistema ao estado de recém-instalado. */
  alternarDemonstracao: (ligada: boolean) => void;
  /**
   * Descarta o que foi feito neste navegador e começa de novo: a
   * demonstração recém-gerada, ou o sistema recém-instalado.
   */
  recomecar: () => Promise<void>;
  /** Quando o estado foi guardado pela última vez neste navegador. */
  salvoEm: Date | null;
}

const Contexto = createContext<ContextoBancada | null>(null);

/* v2: o tema claro passou a ser o padrão. A chave antiga guardava
   "dark" para todo mundo que já tinha aberto o sistema — era gravada
   na primeira visita, sem ninguém escolher —, e com ela ninguém veria
   o padrão novo. Só a escolha feita no botão fica guardada agora. */
const CHAVE_TEMA = 'bancada:tema:v2';
const CHAVE_USUARIO = 'bancada:usuario';

function lerPreferencia(chave: string): string | null {
  try { return localStorage.getItem(chave); } catch { return null; }
}
function gravarPreferencia(chave: string, valor: string): void {
  try { localStorage.setItem(chave, valor); } catch { /* modo privativo */ }
}

export function BancadaProvider({ children }: { children: ReactNode }) {
  const [estado, despachar] = useReducer(redutor, undefined, () => {
    const base = estadoVazio();
    const salvo = lerPreferencia(CHAVE_USUARIO);
    if (salvo && base.usuarios.some((u) => u.id === salvo)) {
      return { ...base, usuarioAtualId: salvo };
    }
    return base;
  });

  /* No modo banco nada é desenhado antes de existir sessão e carga: as
     telas de acesso ficam antes do provedor para não dependerem do estado. */
  type Fase = 'verificando' | 'entrar' | 'carregando' | 'pronto' | 'erro';
  const [fase, setFase] = useState<Fase>(COM_BANCO ? 'verificando' : 'pronto');
  const [erroCarga, setErroCarga] = useState('');
  const usuarioDaSessao = useRef<string | null>(null);

  const recarregar = useCallback(async () => {
    setErroCarga('');
    setFase('carregando');
    try {
      despachar({ tipo: 'carregar', carga: await carregarBancada() });
      setFase('pronto');
    } catch (e) {
      setErroCarga(e instanceof Error ? e.message : String(e));
      setFase('erro');
    }
  }, []);

  const sair = useCallback(async () => {
    await supabase?.auth.signOut();
  }, []);

  useEffect(() => {
    if (!COM_BANCO || !supabase) return;
    // O ouvinte já dispara com a sessão existente; o id guardado evita
    // recarregar a bancada inteira a cada renovação de token.
    const { data: ouvinte } = supabase.auth.onAuthStateChange((_evento, sessao) => {
      const id = sessao?.user?.id ?? null;
      if (id === usuarioDaSessao.current) return;
      usuarioDaSessao.current = id;
      clearTimeout(prazo);
      if (id) void recarregar();
      else setFase('entrar');
    });
    // Com o servidor fora do ar o evento inicial nunca chega. Melhor cair na
    // tela de entrada, onde a tentativa mostra o erro real, que girar para sempre.
    const prazo = setTimeout(
      () => setFase((f) => (f === 'verificando' ? 'entrar' : f)),
      8000,
    );
    return () => { clearTimeout(prazo); ouvinte.subscription.unsubscribe(); };
  }, [recarregar]);

  /* A demonstração, quando pedida. O estado começa vazio e a massa
     chega depois, porque `import()` é assíncrono — e é justamente
     isso que mantém o gerador fora do pacote de quem não a pede.
     Uma instalação com banco nunca entra aqui: ali os dados são do
     laboratório. */
  const [demonstracao, setDemonstracao] = useState(() => !COM_BANCO && demonstracaoPedida());
  const gaveta: Gaveta = demonstracao ? 'demonstracao' : 'zerado';

  /* Sem banco, o estado mora no navegador (persistencia.ts): recarregar
     a página não apaga o que foi feito. Cada modo tem a sua gaveta, e
     a gaveta aberta é a única que recebe o que se grava. Enquanto ela
     abre, nada é desenhado — melhor um instante de "abrindo" que o
     sistema vazio piscando antes dos dados. */
  const [aberta, setAberta] = useState<Gaveta | null>(null);
  const [salvoEm, setSalvoEm] = useState<Date | null>(null);
  const primeiraAbertura = useRef(true);
  const pendente = useRef<number | null>(null);
  const aGravar = useRef<{ gaveta: Gaveta; estado: EstadoBancada } | null>(null);

  const gravarAgora = useCallback(() => {
    if (pendente.current !== null) { window.clearTimeout(pendente.current); pendente.current = null; }
    const a = aGravar.current;
    aGravar.current = null;
    if (!a) return;
    void gravarEstado(a.gaveta, a.estado).then((ok) => { if (ok) setSalvoEm(new Date()); });
  }, []);

  const descartarPendente = useCallback(() => {
    if (pendente.current !== null) { window.clearTimeout(pendente.current); pendente.current = null; }
    aGravar.current = null;
  }, []);

  /** Estado de partida da gaveta: a massa recém-gerada ou o vazio. */
  const partir = useCallback(async (g: Gaveta, limpar: boolean) => {
    if (limpar) despachar({ tipo: 'restaurar' });
    if (g === 'demonstracao') despachar({ tipo: 'carregar-demonstracao', dados: await carregarMassa() });
  }, []);

  useEffect(() => {
    if (COM_BANCO) return;
    let cancelado = false;
    setAberta(null);
    void (async () => {
      const guardado = await lerEstado<EstadoBancada>(gaveta);
      if (cancelado) return;
      if (guardado) {
        /* A demonstração anda com o relógio: guardada ontem, abre hoje
           com as mesmas distâncias de tempo. Dado de laboratório de
           verdade nunca tem a data mexida. */
        const passou = Date.now() - guardado.salvoEm.getTime();
        const deslocado = gaveta === 'demonstracao' && passou > 10 * 60_000
          ? deslocarDatas(guardado.estado, passou)
          : guardado.estado;
        // Guardada antes do arquivo de amostras: as liberadas entram nele.
        // Guardada antes da marcação de etiquetas: os pedidos antigos já
        // saem etiquetados, como na massa nova.
        const daGaveta = gaveta === 'demonstracao'
          ? completarEtiquetasDemonstracao(completarArquivoDemonstracao(deslocado, new Date()))
          : deslocado;
        // Guardada antes da textura (areia, silte) e das fórmulas da
        // planilha do laboratório: o que é novo entra, e o que o
        // laboratório cadastrou ou editou fica como está.
        const comCatalogo = completarCatalogo(daGaveta, catalogo, catalogo.PACOTES_ANTERIORES);
        const estadoGuardado = {
          ...comCatalogo,
          formulas: completarFormulas(comCatalogo.formulas ?? [], catalogo.formulas, catalogo.FORMULAS_ANTERIORES),
        };
        despachar({ tipo: 'carregar-salvo', estado: estadoGuardado });
        setSalvoEm(guardado.salvoEm);
      } else {
        // Na primeira abertura o estado já é o vazio de partida, com o
        // usuário que este navegador lembrava; não há o que limpar.
        await partir(gaveta, !primeiraAbertura.current);
        if (cancelado) return;
        setSalvoEm(null);
      }
      primeiraAbertura.current = false;
      setAberta(gaveta);
    })();
    return () => { cancelado = true; };
  }, [gaveta, partir]);

  /* Grava um instante depois da última mudança: digitar numa grade não
     grava a cada tecla. E só com a gaveta aberta — antes disso o estado
     é o de partida, e gravá-lo apagaria o que estava guardado. */
  useEffect(() => {
    if (COM_BANCO || aberta !== gaveta) return;
    aGravar.current = { gaveta, estado };
    if (pendente.current !== null) window.clearTimeout(pendente.current);
    pendente.current = window.setTimeout(gravarAgora, 700);
  }, [estado, aberta, gaveta, gravarAgora]);

  // Fechar a aba ou trocar de janela não perde o último segundo.
  useEffect(() => {
    if (COM_BANCO) return;
    const aoEsconder = () => { if (document.visibilityState === 'hidden') gravarAgora(); };
    document.addEventListener('visibilitychange', aoEsconder);
    window.addEventListener('pagehide', gravarAgora);
    return () => {
      document.removeEventListener('visibilitychange', aoEsconder);
      window.removeEventListener('pagehide', gravarAgora);
    };
  }, [gravarAgora]);

  const alternarDemonstracao = useCallback((ligada: boolean) => {
    // O que foi feito na gaveta atual fica guardado nela antes da troca.
    gravarAgora();
    lembrarDemonstracao(ligada);
    setDemonstracao(ligada);
  }, [gravarAgora]);

  const recomecar = useCallback(async () => {
    if (COM_BANCO) return;
    descartarPendente();
    setAberta(null);
    await apagarEstado(gaveta);
    await partir(gaveta, true);
    setSalvoEm(null);
    setAberta(gaveta);
  }, [gaveta, partir, descartarPendente]);

  const [tema, setTema] = useState<Tema>(() =>
    (lerPreferencia(CHAVE_TEMA) === 'dark' ? 'dark' : 'light'));

  /* O tema vale também no <html>: diálogo, menu, seletor e aviso são
     desenhados fora da casca (portais), e sem as variáveis da Bancada
     herdavam as do site principal. */
  useEffect(() => {
    const raiz = document.documentElement;
    raiz.classList.add('bancada');
    raiz.dataset.theme = tema;
    raiz.classList.toggle('dark', tema === 'dark');
    return () => {
      raiz.classList.remove('bancada', 'dark');
      delete raiz.dataset.theme;
    };
  }, [tema]);
  useEffect(() => {
    if (!COM_BANCO) gravarPreferencia(CHAVE_USUARIO, estado.usuarioAtualId);
  }, [estado.usuarioAtualId]);

  const usuario = useMemo(
    () => estado.usuarios.find((u) => u.id === estado.usuarioAtualId) ?? estado.usuarios[0],
    [estado.usuarios, estado.usuarioAtualId],
  );
  const papelReal = useMemo(
    () => estado.papeis.find((p) => p.id === usuario.papelId),
    [estado.papeis, usuario.papelId],
  );

  /* "Ver como": mostra o sistema pelos olhos de outro papel sem
     cadastrar ninguém — é para apresentar o sistema e explicar quem
     vê o quê. Muda o que aparece (menu, botões, telas bloqueadas),
     não quem é a pessoa: o que for gravado continua no nome do
     usuário real, e a regra de não aprovar o próprio resultado
     segue valendo para ele.
     Com banco ligado, só o administrador pode; ali o servidor
     confere a identidade real de qualquer jeito, então a prévia não
     abre dado nenhum, mas um recepcionista "vendo como admin" seria
     no mínimo confuso. */
  const [papelVistoId, setPapelVistoId] = useState<string | null>(null);
  const podeVerComo = !COM_BANCO || papelReal?.id === 'papel-admin';
  useEffect(() => { setPapelVistoId(null); }, [usuario.id]);

  const papel = useMemo(
    () => (podeVerComo && papelVistoId
      ? estado.papeis.find((p) => p.id === papelVistoId) ?? papelReal
      : papelReal),
    [podeVerComo, papelVistoId, estado.papeis, papelReal],
  );
  const verComo = useCallback((papelId: string | null) => {
    setPapelVistoId(papelId && papelId !== usuario.papelId ? papelId : null);
  }, [usuario.papelId]);
  const unidade = useMemo(
    () => estado.unidades.find((u) => u.id === estado.unidadeAtivaId) ?? estado.unidades[0],
    [estado.unidades, estado.unidadeAtivaId],
  );

  const pode = useCallback(
    (permissao: Permissao) => papel?.permissoes.includes(permissao) ?? false,
    [papel],
  );
  /* Módulo guardado para depois não aparece para ninguém, qualquer
     que seja o papel: nem no menu, nem na lista que o assistente
     recebe das telas que a pessoa enxerga. */
  const podeVerModulo = useCallback(
    (modulo: Modulo) => !adiado(modulo) && pode(`${modulo}:ver`),
    [pode],
  );

  const auditar = useCallback(
    (acao: string, entidade: string, entidadeId: string, detalhe: string) => {
      despachar({
        tipo: 'auditar',
        registro: {
          id: `aud-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
          data: new Date().toISOString(),
          usuarioId: usuario.id,
          acao, entidade, entidadeId, detalhe,
          ip: '10.0.0.1',
        },
      });
    },
    [usuario.id],
  );

  const alternarTema = useCallback(() => {
    setTema((t) => {
      const novo = t === 'dark' ? 'light' : 'dark';
      gravarPreferencia(CHAVE_TEMA, novo);
      return novo;
    });
  }, []);

  const valor = useMemo<ContextoBancada>(
    () => ({
      estado, despachar, usuario, papel, unidade, tema, alternarTema, pode, podeVerModulo,
      auditar, sair, recarregar, modo: COM_BANCO ? 'banco' : 'demonstracao',
      demonstracao, alternarDemonstracao, papelReal, podeVerComo, verComo, recomecar, salvoEm,
    }),
    [estado, usuario, papel, unidade, tema, alternarTema, pode, podeVerModulo, auditar,
      sair, recarregar, demonstracao, alternarDemonstracao, papelReal, podeVerComo, verComo,
      recomecar, salvoEm],
  );

  if (COM_BANCO) {
    if (fase === 'verificando') return <Carregando mensagem="Verificando acesso…" />;
    if (fase === 'entrar') return <Entrar />;
    if (fase === 'carregando') return <Carregando />;
    if (fase === 'erro') {
      return <FalhaCarga erro={erroCarga} aoTentar={() => void recarregar()} aoSair={() => void sair()} />;
    }
  } else if (aberta !== gaveta) {
    return <Carregando mensagem={demonstracao ? 'Abrindo a demonstração…' : 'Abrindo o sistema…'} />;
  }

  return <Contexto.Provider value={valor}>{children}</Contexto.Provider>;
}

export function useBancada(): ContextoBancada {
  const ctx = useContext(Contexto);
  if (!ctx) throw new Error('useBancada precisa estar dentro de <BancadaProvider>.');
  return ctx;
}

/* ---------------- Índices e seletores ---------------- */

export function useIndices() {
  const { estado } = useBancada();
  return useMemo(() => ({
    clientePorId: new Map(estado.clientes.map((c) => [c.id, c])),
    usuarioPorId: new Map(estado.usuarios.map((u) => [u.id, u])),
    parametroPorId: new Map(estado.parametros.map((p) => [p.id, p])),
    grupoPorId: new Map(estado.grupos.map((g) => [g.id, g])),
    tipoAnalisePorId: new Map(estado.tiposAnalise.map((t) => [t.id, t])),
    amostraPorId: new Map(estado.amostras.map((a) => [a.id, a])),
    equipamentoPorId: new Map(estado.equipamentos.map((e) => [e.id, e])),
    loteRecepcaoPorId: new Map(estado.lotesRecepcao.map((l) => [l.id, l])),
    leituraPorId: new Map(estado.leiturasPh.map((l) => [l.id, l])),
    controlePorId: new Map(estado.amostrasControle.map((c) => [c.id, c])),
    ensaiosPorAmostra: estado.ensaios.reduce((mapa, e) => {
      const lista = mapa.get(e.amostraId);
      if (lista) lista.push(e); else mapa.set(e.amostraId, [e]);
      return mapa;
    }, new Map<UUID, Ensaio[]>()),
  }), [estado]);
}

/** Calibração vigente de um pHmetro, ou a mais recente se nenhuma estiver válida. */
export function useCalibracaoVigente(equipamentoId: UUID | undefined): Calibracao | undefined {
  const { estado } = useBancada();
  return useMemo(() => {
    if (!equipamentoId) return undefined;
    const doEquipamento = estado.calibracoes
      .filter((c) => c.equipamentoId === equipamentoId)
      .sort((a, b) => +new Date(b.data) - +new Date(a.data));
    return doEquipamento.find((c) => c.status === 'valida') ?? doEquipamento[0];
  }, [estado.calibracoes, equipamentoId]);
}

/* ---------------- Ações de alto nível ---------------- */

export function useAcoes() {
  const { despachar, usuario, auditar, estado, recarregar } = useBancada();

  /* No modo banco a tela avança na hora e a gravação segue atrás. Se o banco
     recusar — segregação de função, calibração vencida, permissão — o erro
     aparece e o estado volta do banco; divergir em silêncio seria pior. */
  const persistir = useCallback((rotulo: string, tarefa: () => Promise<void>) => {
    if (!COM_BANCO) return;
    void tarefa().catch((e: unknown) => {
      toast.error(`Não gravado: ${rotulo}`, {
        description: e instanceof Error ? e.message : String(e),
      });
      void recarregar();
    });
  }, [recarregar]);

  const registrarLeitura = useCallback((leitura: LeituraPh, valorFinal: number) => {
    despachar({ tipo: 'registrar-leitura', leitura, valor: valorFinal });
    const amostra = estado.amostras.find((a) => a.id === leitura.amostraId);
    auditar(
      'Registrou leitura de pH', 'LeituraPh', leitura.id,
      `${amostra?.protocolo ?? leitura.amostraId} · pH ${valorFinal.toFixed(2)} · origem ${leitura.origem}`,
    );
    const abreAnalise = amostra && (amostra.status === 'recebida' || amostra.status === 'preparo');
    if (abreAnalise) {
      despachar({ tipo: 'atualizar-amostra', amostraId: amostra.id, dados: { status: 'em-analise' } });
    }
    persistir('leitura de pH', async () => {
      await gravarLeitura(leitura, valorFinal);
      if (abreAnalise && amostra) await gravarStatusAmostra(amostra.id, 'em-analise');
    });
  }, [despachar, auditar, estado.amostras, persistir]);

  const salvarCalibracao = useCallback((
    equipamentoId: UUID, pontos: PontoCalibracao[], observacao?: string,
  ): Calibracao => {
    const r = calcularCalibracao(pontos);
    const agora = new Date();
    const validade = new Date(agora);
    validade.setHours(validade.getHours() + 12);

    const calibracao: Calibracao = {
      id: `cal-${Date.now()}`,
      equipamentoId,
      analistaId: usuario.id,
      data: agora.toISOString(),
      pontos,
      slopePercentual: r.slopePercentual,
      offsetMv: r.offsetMv,
      slopeMvPorPh: r.slopeMvPorPh,
      r2: r.r2,
      status: r.aprovada ? 'valida' : 'reprovada',
      validaAte: validade.toISOString(),
      observacao: observacao ?? r.avisos[0],
    };
    despachar({ tipo: 'salvar-calibracao', calibracao });
    persistir('calibração', () => gravarCalibracao(calibracao));
    auditar(
      r.aprovada ? 'Calibrou equipamento' : 'Reprovou calibração', 'Calibracao', calibracao.id,
      `${pontos.length} pontos · slope ${r.slopePercentual.toFixed(1)}% · offset ${r.offsetMv.toFixed(1)} mV`,
    );
    return calibracao;
  }, [despachar, usuario.id, auditar, persistir]);

  /** Lançamento em lote da bancada: várias amostras, vários elementos, uma gravação. */
  /**
   * Lançamento de resultados, por qualquer caminho.
   *
   * Os calculados saem junto aqui, e não em cada tela, porque o
   * laboratório lança por três caminhos — digitando na grade,
   * importando planilha e lendo o potenciômetro. Ligar cada tela por
   * sua conta é a forma mais barata de ter SB numa e não na outra.
   */
  const lancarResultados = useCallback((entradas: EntradaResultado[]) => {
    if (entradas.length === 0) return;

    const derivadas = entradasDerivadas(entradas, {
      ensaios: estado.ensaios,
      amostras: estado.amostras,
      parametros: estado.parametros,
      formulas: estado.formulas,
    });
    const todas = [...entradas, ...derivadas];

    despachar({ tipo: 'lancar-resultados', entradas: todas, analistaId: usuario.id });
    persistir('resultados', () => gravarResultados(todas, usuario.id));
    const pelaLeitura = entradas.filter((e) => e.leitura !== undefined).length;
    auditar(
      'Lançou resultados', 'Ensaio', `${todas.length} ensaios`,
      (derivadas.length > 0
        ? `${entradas.length} lançado(s) e ${derivadas.length} calculado(s) pela fórmula cadastrada`
        : `Lançamento em lote de ${entradas.length} ${entradas.length === 1 ? 'resultado' : 'resultados'}`)
      + (pelaLeitura > 0 ? ` · ${pelaLeitura} a partir da leitura da bancada (fórmula de leitura)` : ''),
    );
    return derivadas.length;
  }, [despachar, usuario.id, auditar, persistir,
    estado.ensaios, estado.amostras, estado.parametros, estado.formulas]);

  const aprovarEnsaio = useCallback((ensaioId: UUID) => {
    const dados = {
      status: 'aprovado' as const, revisorId: usuario.id, dataAprovacao: new Date().toISOString(),
    };
    despachar({ tipo: 'atualizar-ensaio', ensaioId, dados });
    persistir('aprovação', () => gravarEnsaio(ensaioId, dados));
    auditar('Aprovou resultado', 'Ensaio', ensaioId, 'Resultado liberado após revisão técnica');
    /* Último ensaio da amostra aprovado: ela sai, e entra no laudo do
       lote. Só sem banco por enquanto — com banco, criar o laudo é
       trabalho do servidor, que ainda não o faz. */
    const amostraId = estado.ensaios.find((e) => e.id === ensaioId)?.amostraId;
    if (!COM_BANCO && amostraId) {
      despachar({ tipo: 'liberar-amostras', amostraIds: [amostraId], agora: dados.dataAprovacao });
    }
  }, [despachar, usuario.id, auditar, persistir, estado.ensaios]);

  const repetirEnsaio = useCallback((ensaioId: UUID, motivo: string) => {
    const dados = { status: 'repetir' as const, valor: undefined, leitura: undefined, observacao: motivo };
    despachar({ tipo: 'atualizar-ensaio', ensaioId, dados });
    persistir('repetição', () => gravarEnsaio(ensaioId, dados));
    auditar('Solicitou repetição', 'Ensaio', ensaioId, motivo);
  }, [despachar, auditar, persistir]);

  const mudarStatusAmostra = useCallback((amostraId: UUID, status: StatusAmostra) => {
    despachar({ tipo: 'atualizar-amostra', amostraId, dados: { status } });
    persistir('status da amostra', () => gravarStatusAmostra(amostraId, status));
    auditar('Alterou status da amostra', 'Amostra', amostraId, `Novo status: ${status}`);
  }, [despachar, auditar, persistir]);

  const salvarModeloImportacao = useCallback((modelo: ModeloImportacao) => {
    despachar({ tipo: 'salvar-modelo-importacao', modelo });
    persistir('modelo de importação', () => gravarCadastro('modelosImportacao', modelo));
    auditar('Salvou modelo de importação', 'Configuração', modelo.id, modelo.nome);
  }, [despachar, auditar, persistir]);

  /** Edição dos dados de campo da amostra depois do protocolo. */
  const editarAmostra = useCallback((amostraId: UUID, dados: Partial<Amostra>, resumo: string) => {
    despachar({ tipo: 'atualizar-amostra', amostraId, dados });
    persistir('dados da amostra', () => gravarAmostra(amostraId, dados));
    auditar('Editou amostra', 'Amostra', amostraId, resumo);
  }, [despachar, auditar, persistir]);

  /**
   * Descarte de uma caixa do arquivo, ao fim do prazo de guarda. A
   * amostra não some: fica no histórico com a data em que saiu, que é
   * o que o auditor pergunta quando o cliente contesta um laudo velho.
   */
  const descartarAmostras = useCallback((amostraIds: UUID[], caixa: string) => {
    if (amostraIds.length === 0) return;
    const quando = new Date().toISOString();
    despachar({ tipo: 'descartar-amostras', amostraIds, quando });
    persistir('descarte das amostras', async () => {
      await Promise.all(amostraIds.map((id) => gravarAmostra(id, { descartadaEm: quando })));
    });
    auditar('Registrou descarte', 'Arquivo', caixa,
      `${amostraIds.length} ${amostraIds.length === 1 ? 'amostra descartada' : 'amostras descartadas'} da caixa ${caixa}`);
  }, [despachar, auditar, persistir]);

  /**
   * Marca as etiquetas como impressas (ou volta a marca anterior, no
   * desfazer). O navegador não conta se a impressão saiu ou foi
   * cancelada no diálogo, então a tela oferece desfazer logo depois.
   */
  const marcarEtiquetas = useCallback((marcas: Record<UUID, string | undefined>, auditoria?: string) => {
    const ids = Object.keys(marcas);
    if (ids.length === 0) return;
    despachar({ tipo: 'marcar-etiquetas', marcas });
    persistir('etiquetas impressas', async () => {
      await Promise.all(ids.map((id) => gravarAmostra(id, { etiquetaImpressaEm: marcas[id] })));
    });
    if (auditoria) auditar('Imprimiu etiquetas', 'Amostra', ids[0], auditoria);
  }, [despachar, auditar, persistir]);

  /**
   * Cancelamento guarda o motivo no próprio registro: "cancelada" sem
   * justificativa é exatamente o que o auditor pede para explicar.
   */
  const cancelarAmostra = useCallback((amostraId: UUID, motivo: string) => {
    const dados: Partial<Amostra> = {
      status: 'cancelada',
      naoConformidade: motivo,
      conformeNoRecebimento: false,
    };
    despachar({ tipo: 'atualizar-amostra', amostraId, dados });
    persistir('cancelamento da amostra', () => gravarAmostra(amostraId, dados));
    auditar('Cancelou amostra', 'Amostra', amostraId, motivo);
  }, [despachar, auditar, persistir]);

  /** Inclui ensaios numa amostra já protocolada — o escopo cresceu. */
  const incluirEnsaios = useCallback((amostra: Amostra, parametroIds: UUID[]) => {
    const jaTem = new Set(
      estado.ensaios.filter((e) => e.amostraId === amostra.id).map((e) => e.parametroId),
    );
    const novos: Ensaio[] = parametroIds
      .filter((id) => !jaTem.has(id))
      .map((parametroId, i) => ({
        id: `ens-${Date.now()}-${i}`,
        amostraId: amostra.id,
        parametroId,
        status: 'pendente',
        unidade: estado.parametros.find((p) => p.id === parametroId)?.unidade ?? '',
      }));
    if (novos.length === 0) return 0;

    despachar({ tipo: 'incluir-ensaios', ensaios: novos });
    persistir('inclusão de ensaios', () => gravarEnsaios(novos));
    auditar(
      'Incluiu ensaios', 'Amostra', amostra.id,
      `${novos.length} ensaio(s) acrescentado(s) ao escopo de ${amostra.protocolo}`,
    );
    return novos.length;
  }, [despachar, estado.ensaios, estado.parametros, auditar, persistir]);

  /**
   * Retirar ensaio do escopo. Só sai o que nunca foi lido: ensaio com
   * resultado vira repetição ou fica como está, porque apagar trabalho
   * executado quebra a rastreabilidade que o laudo apoia.
   */
  const removerEnsaio = useCallback((ensaioId: UUID): { ok: boolean; motivo?: string } => {
    const ensaio = estado.ensaios.find((e) => e.id === ensaioId);
    if (!ensaio) return { ok: false, motivo: 'Ensaio não encontrado.' };
    if (ensaio.status !== 'pendente') {
      return {
        ok: false,
        motivo: 'Só é possível retirar ensaio que ainda não foi lido. Este já tem trabalho de bancada registrado.',
      };
    }
    despachar({ tipo: 'remover-ensaio', ensaioId });
    persistir('remoção de ensaio', () => apagarEnsaio(ensaioId));
    auditar('Retirou ensaio', 'Amostra', ensaio.amostraId, `Ensaio ${ensaioId} retirado do escopo antes da leitura`);
    return { ok: true };
  }, [despachar, estado.ensaios, auditar, persistir]);

  const registrarCQ = useCallback((
    controleId: UUID, equipamentoId: UUID, valorMedido: number,
  ): RegistroCQ => {
    const controle = estado.amostrasControle.find((c) => c.id === controleId)!;
    const historico = [
      ...estado.registrosCQ
        .filter((r) => r.controleId === controleId)
        .sort((a, b) => +new Date(a.data) - +new Date(b.data))
        .slice(-9)
        .map((r) => r.valorMedido),
      valorMedido,
    ];
    const av = avaliarCQ(historico, controle.valorAlvo, controle.desvioPadrao);
    const registro: RegistroCQ = {
      id: `rcq-${Date.now()}`,
      controleId, equipamentoId,
      analistaId: usuario.id,
      data: new Date().toISOString(),
      valorMedido,
      zScore: av.zScore,
      resultado: av.resultado,
      regraViolada: av.regraViolada,
    };
    despachar({ tipo: 'registrar-cq', registro });
    persistir('registro de CQ', () => gravarRegistroCQ(registro));
    auditar('Registrou controle de qualidade', 'RegistroCQ', registro.id, av.mensagem);
    return registro;
  }, [despachar, estado.amostrasControle, estado.registrosCQ, usuario.id, auditar, persistir]);

  const emitirLaudo = useCallback((laudoId: UUID) => {
    const dados = {
      status: 'emitido' as const,
      emitidoEm: new Date().toISOString(),
      assinadoPorId: usuario.id,
      hashDocumento: Math.random().toString(16).slice(2, 14),
    };
    despachar({ tipo: 'atualizar-laudo', laudoId, dados });
    persistir('laudo', () => gravarLaudo(laudoId, dados));
    auditar('Emitiu laudo', 'Laudo', laudoId, 'Laudo assinado digitalmente pelo responsável técnico');
  }, [despachar, usuario.id, auditar, persistir]);

  /* O envio fica registrado no laudo e na trilha: "mandei para o
     cliente" é a pergunta que o atendimento mais ouve. */
  const enviarLaudo = useCallback((laudoId: UUID, destino: string) => {
    const dados = { enviadoEmail: true };
    despachar({ tipo: 'atualizar-laudo', laudoId, dados });
    persistir('envio do laudo', () => gravarLaudo(laudoId, dados));
    auditar('Enviou laudo', 'Laudo', laudoId, `Encaminhado para ${destino}`);
  }, [despachar, auditar, persistir]);

  const emitirNota = useCallback((
    clienteId: UUID, valorServicos: number, aliquotaIss: number,
    codigoServico: string, discriminacao: string, laudoIds: UUID[] = [],
  ) => {
    const ap = apurarNotaServico({
      valorServicos, aliquotaIss, issRetido: false,
      regime: 'presumido', tomadorPessoaJuridica: true,
    });
    const agora = new Date();
    const nota: NotaFiscal = {
      id: `nf-${Date.now()}`,
      modelo: 'NFS-e',
      numero: String(9000 + Math.floor(Math.random() * 999)),
      serie: 'A1',
      clienteId,
      emissao: agora.toISOString(),
      competencia: agora.toISOString().slice(0, 7),
      status: 'em-processamento',
      codigoServico,
      discriminacao,
      valorServicos,
      deducoes: 0,
      baseCalculo: ap.baseCalculo,
      aliquotaIss,
      valorIss: ap.valorIss,
      issRetido: false,
      valorIr: ap.valorIr,
      valorPis: ap.valorPis,
      valorCofins: ap.valorCofins,
      valorCsll: ap.valorCsll,
      valorInss: ap.valorInss,
      valorLiquido: ap.valorLiquido,
      laudoIds,
    };
    const vencimento = new Date(agora);
    vencimento.setDate(vencimento.getDate() + 28);
    const titulo: Titulo = {
      id: `tit-${Date.now()}`,
      tipo: 'receber',
      numero: `REC${nota.numero}`,
      clienteId,
      descricao: `NFS-e ${nota.numero}`,
      categoria: 'Análises laboratoriais',
      emissao: agora.toISOString(),
      vencimento: vencimento.toISOString(),
      valor: ap.valorLiquido,
      valorPago: 0,
      status: 'aberto',
      notaFiscalId: nota.id,
    };
    despachar({ tipo: 'criar-nota', nota, titulo });
    persistir('nota fiscal', () => gravarNota(nota, estado.unidadeAtivaId, titulo));
    auditar('Emitiu NFS-e', 'NotaFiscal', nota.id, `Nota ${nota.numero} enviada à prefeitura`);
    return nota;
  }, [despachar, auditar, persistir, estado.unidadeAtivaId]);

  const baixarTitulo = useCallback((tituloId: UUID) => {
    const t = estado.titulos.find((x) => x.id === tituloId);
    const dados = {
      status: 'pago' as const, pagamento: new Date().toISOString(), valorPago: t?.valor ?? 0,
    };
    despachar({ tipo: 'atualizar-titulo', tituloId, dados });
    persistir('título', () => gravarTitulo(tituloId, dados));
    auditar('Baixou título', 'Titulo', tituloId, `Título ${t?.numero ?? tituloId} quitado`);
  }, [despachar, estado.titulos, auditar, persistir]);

  const moverOportunidade = useCallback((oportunidadeId: UUID, estagio: Oportunidade['estagio']) => {
    despachar({ tipo: 'mover-oportunidade', oportunidadeId, estagio });
    persistir('oportunidade', () => gravarEstagio(oportunidadeId, estagio));
    auditar('Moveu oportunidade', 'Oportunidade', oportunidadeId, `Novo estágio: ${estagio}`);
  }, [despachar, auditar, persistir]);

  const movimentarEstoque = useCallback((
    itemId: UUID, tipo: MovimentoEstoque['tipo'], quantidade: number, motivo: string,
  ) => {
    const movimento: MovimentoEstoque = {
      id: `mov-${Date.now()}`,
      itemId, tipo, quantidade,
      data: new Date().toISOString(),
      usuarioId: usuario.id,
      motivo,
    };
    despachar({ tipo: 'movimentar-estoque', movimento });
    persistir('movimento de estoque', () => gravarMovimento(movimento));
    auditar('Movimentou estoque', 'ItemEstoque', itemId, `${tipo} de ${quantidade} — ${motivo}`);
  }, [despachar, usuario.id, auditar, persistir]);

  const salvarUsuario = useCallback((u: Usuario) => {
    despachar({ tipo: 'salvar-usuario', usuario: u });
    persistir('membro', () => gravarUsuario(u));
    auditar('Salvou usuário', 'Usuario', u.id, `${u.nome} — papel ${u.papelId}`);
  }, [despachar, auditar, persistir]);

  const salvarPapel = useCallback((p: Papel) => {
    despachar({ tipo: 'salvar-papel', papel: p });
    persistir('papel', () => gravarPapel(p));
    auditar('Alterou permissões', 'Papel', p.id, `${p.nome} — ${p.permissoes.length} permissões`);
  }, [despachar, auditar, persistir]);

  const salvarCurva = useCallback((c: Curva) => {
    despachar({ tipo: 'salvar-curva', curva: c });
    persistir('curva', () => gravarCurva(c));
    auditar('Salvou curva de calibração', 'Curva', c.id,
      `${c.codigo} · R² ${c.r2.toFixed(5)} · ${c.pontos.filter((p) => !p.descartado).length} pontos`);
  }, [despachar, auditar, persistir]);

  const salvarLegenda = useCallback((l: Legenda) => {
    despachar({ tipo: 'salvar-legenda', legenda: l });
    persistir('legenda', () => gravarLegenda(l));
    auditar('Salvou legenda', 'Legenda', l.id, `${l.codigo} · ${l.faixas.length} faixas`);
  }, [despachar, auditar, persistir]);

  const salvarCliente = useCallback((c: Cliente) => {
    despachar({ tipo: 'salvar-cliente', cliente: c });
    persistir('cliente', () => gravarCliente(c));
    auditar('Salvou cliente', 'Cliente', c.id, c.nome);
  }, [despachar, auditar, persistir]);

  /**
   * Registra o arquivo que entrou. Guarda o resumo e, item a item, qual
   * ensaio recebeu qual valor: é o que responde "de onde veio este
   * resultado" numa auditoria, e o que deixa a repetição visível.
   */
  const registrarImportacao = useCallback((
    arquivo: string, hash: string, fluxo: Importacao['fluxo'],
    linhas: number, gravados: number, itens: Importacao['itens'], reimportacao: boolean,
  ) => {
    const importacao: Importacao = {
      id: `imp-${Date.now()}-${Math.random().toString(36).slice(2, 7)}`,
      arquivo: arquivo || 'colado da planilha',
      hash,
      fluxo,
      linhas,
      gravados,
      usuarioId: usuario.id,
      unidadeId: estado.unidadeAtivaId,
      data: new Date().toISOString(),
      reimportacao,
      itens,
    };
    despachar({ tipo: 'registrar-importacao', importacao });
    persistir('registro da importação', () => gravarImportacao(importacao));
    auditar(
      reimportacao ? 'Reimportou planilha' : 'Importou planilha',
      'Importacao', importacao.id,
      `${importacao.arquivo} · ${linhas} ${linhas === 1 ? 'linha' : 'linhas'} · ${gravados} gravados`,
    );
    return importacao;
  }, [despachar, usuario.id, estado.unidadeAtivaId, auditar, persistir]);

  /**
   * Cria ou altera um item de cadastro. Desativar é alterar `ativo`, nunca
   * excluir: amostra antiga referencia o elemento que já não se vende, e
   * laudo emitido não pode perder o método que o gerou.
   */
  const salvarCadastro = useCallback(<T extends { id: UUID }>(
    colecao: ColecaoCadastro, item: T, rotulo?: string,
  ) => {
    despachar({ tipo: 'salvar-cadastro', colecao, item });
    persistir('cadastro', () => gravarCadastro(colecao, item));
    auditar('Salvou cadastro', colecao, item.id, rotulo ?? item.id);
  }, [despachar, auditar, persistir]);

  const criarRecepcao = useCallback((
    lote: LoteRecepcao, novasAmostras: Amostra[], novosEnsaios: Ensaio[],
  ) => {
    despachar({ tipo: 'criar-recepcao', lote, amostras: novasAmostras, ensaios: novosEnsaios });
    persistir('recepção', () => gravarRecepcao(lote, novasAmostras, novosEnsaios, estado.unidadeAtivaId));
    auditar('Protocolou recepção', 'LoteRecepcao', lote.id,
      `${lote.numero} · ${novasAmostras.length} amostras · ${novosEnsaios.length} ensaios`);
  }, [despachar, auditar, persistir, estado.unidadeAtivaId]);

  const trocarUsuario = useCallback((usuarioId: UUID) => {
    despachar({ tipo: 'trocar-usuario', usuarioId });
  }, [despachar]);

  const trocarUnidade = useCallback((unidadeId: UUID) => {
    despachar({ tipo: 'trocar-unidade', unidadeId });
  }, [despachar]);

  return {
    registrarLeitura, salvarCalibracao, lancarResultados, aprovarEnsaio, repetirEnsaio,
    mudarStatusAmostra, editarAmostra, cancelarAmostra, descartarAmostras, marcarEtiquetas, incluirEnsaios, removerEnsaio,
    salvarModeloImportacao,
    registrarCQ, emitirLaudo, enviarLaudo, emitirNota, baixarTitulo,
    moverOportunidade, movimentarEstoque, salvarUsuario, salvarPapel,
    salvarCliente, salvarCurva, salvarLegenda, salvarCadastro, criarRecepcao, registrarImportacao,
    trocarUsuario, trocarUnidade,
  };
}

/**
 * Critério aplicável a um ensaio. Vence o mais específico: elemento,
 * depois grupo, depois o geral. O que o registro não definir cai no
 * padrão do método, que mora em CRITERIOS.
 */
export function useCriterio(alvo?: { grupoId?: string; parametroId?: string; ehPh?: boolean }) {
  const { estado } = useBancada();

  return useMemo(() => {
    const ativos = estado.criterios.filter((c) => c.ativo);
    const doElemento = alvo?.parametroId
      ? ativos.find((c) => c.parametroId === alvo.parametroId) : undefined;
    const doEletrodo = alvo?.ehPh ? ativos.find((c) => c.somentePh) : undefined;
    const doGrupo = alvo?.grupoId
      ? ativos.find((c) => c.grupoId === alvo.grupoId && !c.parametroId && !c.somentePh) : undefined;
    const geral = ativos.find((c) => !c.grupoId && !c.parametroId && !c.somentePh);

    const juntar = (...fontes: Array<CriterioAceitacao | undefined>) => {
      const saida: Record<string, number> = { ...CRITERIOS };
      for (const fonte of [...fontes].reverse()) {
        if (!fonte) continue;
        for (const [chave, valor] of Object.entries(fonte)) {
          if (typeof valor === 'number') saida[chave] = valor;
        }
      }
      return saida as typeof CRITERIOS & { rsdMaxPercentual: number; zScoreMax: number; diferencaMaxPercentual: number };
    };

    return juntar(doElemento, doEletrodo, doGrupo, geral);
  }, [estado.criterios, alvo?.grupoId, alvo?.parametroId, alvo?.ehPh]);
}

/** Lista de ensaios de pH esperando bancada — alimenta a fila da estação. */
export function useFilaPh() {
  const { estado } = useBancada();
  return useMemo(() => {
    const phIds = new Set(estado.parametros.filter((p) => p.ehPh).map((p) => p.id));
    return estado.ensaios
      .filter((e) => phIds.has(e.parametroId) && (e.status === 'pendente' || e.status === 'em-bancada' || e.status === 'repetir'))
      .map((e) => ({
        ensaio: e,
        amostra: estado.amostras.find((a) => a.id === e.amostraId)!,
        parametro: estado.parametros.find((p) => p.id === e.parametroId)!,
      }))
      .filter((x) => x.amostra && x.amostra.status !== 'cancelada')
      .sort((a, b) => {
        const peso = { emergencial: 0, urgente: 1, normal: 2 } as const;
        const d = peso[a.amostra.prioridade] - peso[b.amostra.prioridade];
        if (d !== 0) return d;
        return +new Date(a.amostra.prazoEntrega) - +new Date(b.amostra.prazoEntrega);
      });
  }, [estado.ensaios, estado.amostras, estado.parametros]);
}
