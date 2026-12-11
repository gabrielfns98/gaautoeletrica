/* ============================================================
   BANCADA — lançamento de resultados
   Filtra uma corrida e digita em grade: linhas são amostras,
   colunas são elementos. É assim que a bancada trabalha de
   verdade — lendo uma coluna de béqueres de cima para baixo,
   não uma amostra por vez.
   ============================================================ */

import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router-dom';
import {
  CheckCheck, Eraser, ListFilter, Lock, Printer, Save, Search, TableProperties, TriangleAlert,
} from 'lucide-react';
import { toast } from 'sonner';

import { cn } from '@/lib/utils';
import {
  AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription,
  AlertDialogFooter, AlertDialogHeader, AlertDialogTitle,
} from '@/components/ui/alert-dialog';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { Select, SelectContent, SelectItem, SelectTrigger, SelectValue } from '@/components/ui/select';

import { useAcoes, useBancada, useIndices } from '../data/store';
import { COM_BANCO } from '../data/supabase';
import { MOTIVO_BLOQUEIO, bloqueioDaLiberacao } from '../lib/liberacao';
import type { BloqueioLiberacao } from '../lib/liberacao';
import { classificarPh, corDoPh } from '../lib/ph';
import { data as fData, numero } from '../lib/format';
import { BarraFixa, CabecalhoPagina, Pilula, Secao, Segmentos, Vazio } from '../components/primitivos';
import { SelecaoBusca } from '../components/SelecaoBusca';
import type { TomStatus } from '../components/primitivos';
import type { Amostra, Ensaio, GrupoAnaliseId, Parametro, TipoAnalise } from '../types';
import { PlanilhaTrabalho } from './resultados/PlanilhaTrabalho';
import { rota } from '../base';

type Modo = 'lista' | 'lancamento';
type Situacao = 'pendente' | 'parcial' | 'lido' | 'aprovado';

const ROTULO_SIT: Record<Situacao, string> = {
  pendente: 'PENDENTE', parcial: 'PARCIAL', lido: 'LIDO', aprovado: 'APROVADO',
};
const TOM_SIT: Record<Situacao, TomStatus> = {
  pendente: 'info', parcial: 'alerta', lido: 'primario', aprovado: 'sucesso',
};

interface Filtros {
  codigoBarras: string;
  numeroAmostra: string;
  amostraInicial: string;
  amostraFinal: string;
  grupoId: string;
  tipoAnaliseId: string;
  unidadeId: string;
  de: string;
  ate: string;
  situacao: string;
}

const FILTROS_VAZIOS: Filtros = {
  codigoBarras: '', numeroAmostra: '', amostraInicial: '', amostraFinal: '',
  grupoId: 'todas', tipoAnaliseId: 'todos', unidadeId: 'todas',
  de: '', ate: '', situacao: 'pendentes',
};

/** Só os dígitos do protocolo, para comparar faixas e leitura de código de barras. */
const digitosProtocolo = (p: string) => Number(p.replace(/\D/g, '')) || 0;

export default function Resultados() {
  const { estado, unidade, pode, papel, usuario } = useBancada();
  const { lancarResultados, aprovarEnsaio } = useAcoes();
  const irPara = useNavigate();
  const { clientePorId, grupoPorId, parametroPorId, tipoAnalisePorId, ensaiosPorAmostra } = useIndices();

  const [filtros, setFiltros] = useState<Filtros>({ ...FILTROS_VAZIOS, unidadeId: unidade.id });
  const [aplicados, setAplicados] = useState<Filtros | null>(null);
  const [modo, setModo] = useState<Modo>('lista');
  const [valores, setValores] = useState<Record<string, string>>({});
  const [planilhaAberta, setPlanilhaAberta] = useState(false);
  /* Amostras marcadas na Lista para liberar (quem aprova resultado). */
  const [marcadas, setMarcadas] = useState<ReadonlySet<string>>(() => new Set());
  const [confirmarLiberacao, setConfirmarLiberacao] = useState(false);

  /* Atalhos de outras telas (ficha da amostra, Amostras): já chegam com a
     corrida filtrada e, se pedido, com a planilha aberta ou a grade pronta. */
  const [params] = useSearchParams();
  useEffect(() => {
    const amostra = params.get('amostra') ?? '';
    const ini = params.get('ini') ?? '';
    const fim = params.get('fim') ?? '';
    if (!amostra && !ini && !fim) return;
    const f: Filtros = {
      ...FILTROS_VAZIOS, unidadeId: unidade.id,
      numeroAmostra: amostra, amostraInicial: ini, amostraFinal: fim, situacao: 'todas',
    };
    setFiltros(f);
    setAplicados(f);
    if (params.get('lancar')) {
      setModo('lancamento');
      // A grade fica abaixo dos filtros: leva o analista direto à primeira casa.
      window.setTimeout(() => {
        const grade = document.getElementById('grade-lancamento');
        grade?.scrollIntoView({ behavior: 'smooth', block: 'start' });
        grade?.querySelector<HTMLInputElement>('input:not([disabled])')?.focus({ preventScroll: true });
      }, 250);
    }
    if (params.get('planilha')) setPlanilhaAberta(true);
    // Só na chegada: depois disso quem manda são os filtros da tela.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const mudar = (campo: keyof Filtros, valor: string) =>
    setFiltros((f) => ({ ...f, [campo]: valor }));

  const tiposDoGrupo = useMemo(
    () => estado.tiposAnalise.filter(
      (t) => filtros.grupoId === 'todas' || t.grupoId === filtros.grupoId),
    [estado.tiposAnalise, filtros.grupoId],
  );

  /* ---------------- consulta ---------------- */

  const encontradas = useMemo<Amostra[]>(() => {
    if (!aplicados) return [];
    const f = aplicados;
    const ini = f.amostraInicial ? digitosProtocolo(f.amostraInicial) : undefined;
    const fim = f.amostraFinal ? digitosProtocolo(f.amostraFinal) : undefined;
    const de = f.de ? new Date(`${f.de}T00:00:00`) : undefined;
    const ate = f.ate ? new Date(`${f.ate}T23:59:59`) : undefined;
    const busca = (f.codigoBarras || f.numeroAmostra).replace(/\D/g, '');

    return estado.amostras.filter((a) => {
      if (a.status === 'cancelada') return false;
      if (busca && !a.protocolo.replace(/\D/g, '').includes(busca)) return false;
      const n = digitosProtocolo(a.protocolo);
      if (ini !== undefined && n < ini) return false;
      if (fim !== undefined && n > fim) return false;
      if (f.grupoId !== 'todas' && a.grupoId !== f.grupoId) return false;
      if (f.tipoAnaliseId !== 'todos' && a.tipoAnaliseId !== f.tipoAnaliseId) return false;
      if (f.unidadeId !== 'todas' && a.unidadeId !== f.unidadeId) return false;
      const entrada = new Date(a.dataRecepcao);
      if (de && entrada < de) return false;
      if (ate && entrada > ate) return false;
      if (f.situacao === 'pendentes' && situacaoDa(a) === 'aprovado') return false;
      if (f.situacao !== 'pendentes' && f.situacao !== 'todas' && situacaoDa(a) !== f.situacao) return false;
      return true;
    }).sort((a, b) => digitosProtocolo(a.protocolo) - digitosProtocolo(b.protocolo));

    function situacaoDa(a: Amostra): Situacao {
      const lista = ensaiosPorAmostra.get(a.id) ?? [];
      if (lista.length === 0) return 'pendente';
      if (lista.every((e) => e.status === 'aprovado')) return 'aprovado';
      const comValor = lista.filter((e) => e.valor !== undefined).length;
      if (comValor === 0) return 'pendente';
      return comValor === lista.length ? 'lido' : 'parcial';
    }
  }, [aplicados, estado.amostras, ensaiosPorAmostra]);

  const situacao = useCallback((a: Amostra): Situacao => {
    const lista = ensaiosPorAmostra.get(a.id) ?? [];
    if (lista.length === 0) return 'pendente';
    if (lista.every((e) => e.status === 'aprovado')) return 'aprovado';
    const comValor = lista.filter((e) => e.valor !== undefined).length;
    if (comValor === 0) return 'pendente';
    return comValor === lista.length ? 'lido' : 'parcial';
  }, [ensaiosPorAmostra]);

  /**
   * As colunas da grade saem do pacote contratado. Amostras de pacotes
   * diferentes não cabem na mesma matriz, então cada pacote vira um bloco —
   * nenhuma linha fica escondida porque não coube.
   */
  const blocos = useMemo(() => {
    const porPacote = new Map<string, Amostra[]>();
    for (const a of encontradas) {
      const chave = a.tipoAnaliseId ?? `avulso:${a.grupoId}`;
      const lista = porPacote.get(chave) ?? [];
      lista.push(a);
      porPacote.set(chave, lista);
    }

    return [...porPacote.entries()].map(([chave, amostras]) => {
      const pacote: TipoAnalise | undefined = tipoAnalisePorId.get(chave);
      // sem pacote, as colunas saem da união dos ensaios abertos das amostras
      const ids = pacote
        ? pacote.parametroIds
        : [...new Set(amostras.flatMap((a) => (ensaiosPorAmostra.get(a.id) ?? []).map((e) => e.parametroId)))];
      const colunas = ids
        .map((id) => parametroPorId.get(id))
        .filter((p): p is Parametro => Boolean(p));
      return { chave, pacote, amostras, colunas };
    }).sort((a, b) => b.amostras.length - a.amostras.length);
  }, [encontradas, tipoAnalisePorId, parametroPorId, ensaiosPorAmostra]);

  /* ---------------- edição em grade ---------------- */

  const celulas = useRef(new Map<string, HTMLInputElement>());

  const registrarCelula = (chave: string) => (el: HTMLInputElement | null) => {
    if (el) celulas.current.set(chave, el);
    else celulas.current.delete(chave);
  };

  /** Enter e setas andam na coluna; é o movimento natural de quem lê a bancada. */
  const navegar = (bloco: string, linha: number, coluna: number, delta: number) => {
    const alvo = celulas.current.get(`${bloco}:${linha + delta}:${coluna}`);
    if (alvo) { alvo.focus(); alvo.select(); }
  };

  const ensaioDe = useCallback((amostraId: string, parametroId: string): Ensaio | undefined =>
    (ensaiosPorAmostra.get(amostraId) ?? []).find((e) => e.parametroId === parametroId),
  [ensaiosPorAmostra]);

  const pendencias = useMemo(() => {
    const lista: Array<{ ensaioId: string; valor: number }> = [];
    for (const [ensaioId, texto] of Object.entries(valores)) {
      const v = Number(texto.replace(',', '.'));
      if (texto.trim() !== '' && Number.isFinite(v)) lista.push({ ensaioId, valor: v });
    }
    return lista;
  }, [valores]);

  const gravar = () => {
    if (pendencias.length === 0) {
      toast.error('Nada para gravar.');
      return;
    }
    const calculados = lancarResultados(pendencias) ?? 0;
    setValores({});
    toast.success(`${pendencias.length} ${pendencias.length === 1 ? 'resultado gravado' : 'resultados gravados'}`, {
      description: calculados > 0
        // Dizer quantos saíram sozinhos: o analista não digitou esses
        // números e precisa saber de onde vieram.
        ? `Mais ${calculados} ${calculados === 1 ? 'calculado' : 'calculados'} pela fórmula cadastrada. Os ensaios seguem para revisão técnica.`
        : 'Os ensaios passaram para “lido” e seguem para revisão técnica.',
    });
  };

  const pesquisar = () => {
    setAplicados({ ...filtros });
    setValores({});
    setMarcadas(new Set());
  };

  const limpar = () => {
    setFiltros({ ...FILTROS_VAZIOS, unidadeId: unidade.id });
    setAplicados(null);
    setValores({});
    setMarcadas(new Set());
  };

  const podeLancar = pode('analises:editar');

  /* ---------------- liberação (responsável técnico) ---------------- */

  /* "Como eu seleciono para enviar o resultado?" — quem aprova marca as
     amostras LIDAS na Lista e libera de uma vez: os ensaios são
     aprovados e a amostra entra no laudo, que espera a assinatura em
     Laudos. A regra de cada ensaio é a mesma da Revisão. */
  const podeLiberar = pode('analises:aprovar');
  const visiveis = useMemo(() => encontradas.slice(0, 200), [encontradas]);

  const bloqueios = useMemo(() => {
    const mapa = new Map<string, BloqueioLiberacao | undefined>();
    if (!podeLiberar) return mapa;
    for (const a of visiveis) {
      mapa.set(a.id, bloqueioDaLiberacao(ensaiosPorAmostra.get(a.id) ?? [], papel, usuario));
    }
    return mapa;
  }, [podeLiberar, visiveis, ensaiosPorAmostra, papel, usuario]);

  const prontas = useMemo(
    () => (podeLiberar ? visiveis.filter((a) => bloqueios.get(a.id) === undefined) : []),
    [podeLiberar, visiveis, bloqueios],
  );
  const lidasPorVoce = useMemo(
    () => visiveis.filter((a) => bloqueios.get(a.id) === 'lida-por-voce').length,
    [visiveis, bloqueios],
  );
  const selecionadas = useMemo(() => prontas.filter((a) => marcadas.has(a.id)), [prontas, marcadas]);
  const ensaiosALiberar = useMemo(
    () => selecionadas.flatMap(
      (a) => (ensaiosPorAmostra.get(a.id) ?? []).filter((e) => e.status !== 'aprovado')),
    [selecionadas, ensaiosPorAmostra],
  );
  const todasProntasMarcadas = prontas.length > 0 && selecionadas.length === prontas.length;

  const marcarAmostra = (id: string, marcar: boolean) => setMarcadas((atual) => {
    const nova = new Set(atual);
    if (marcar) nova.add(id); else nova.delete(id);
    return nova;
  });
  const marcarTodasProntas = () =>
    setMarcadas(todasProntasMarcadas ? new Set() : new Set(prontas.map((a) => a.id)));

  const liberar = () => {
    const amostras = selecionadas;
    const ids = ensaiosALiberar.map((e) => e.id);
    if (amostras.length === 0 || ids.length === 0) {
      toast.error('Nenhuma amostra pronta selecionada.');
      return;
    }
    ids.forEach((id) => aprovarEnsaio(id));
    setMarcadas(new Set());
    const resultados = `${ids.length} ${ids.length === 1 ? 'resultado aprovado' : 'resultados aprovados'}`;
    toast.success(
      amostras.length === 1 ? `Amostra ${amostras[0].protocolo} liberada.` : `${amostras.length} amostras liberadas.`,
      {
        // Com banco, o laudo é montado pelo servidor; não prometer o que a tela não fez.
        description: COM_BANCO
          ? `${resultados}.`
          : `${resultados}. O laudo está em Laudos, esperando a assinatura do responsável técnico; de lá ele é enviado ao cliente.`,
        action: !COM_BANCO && pode('laudos:ver')
          ? { label: 'Abrir Laudos', onClick: () => irPara(rota('/laudos')) }
          : undefined,
      },
    );
  };

  /* A planilha sai da corrida filtrada; sem pesquisa feita, vale o filtro
     que está na tela (por padrão, tudo o que está em aberto). */
  const abrirPlanilha = () => {
    if (!aplicados) pesquisar();
    setPlanilhaAberta(true);
  };

  return (
    <>
      <CabecalhoPagina
        eyebrow="Análises"
        titulo="Resultados"
        descricao="Onde o analista lança o que leu na bancada e o responsável técnico libera para o laudo. Bipe o copo ou informe a faixa de amostras, imprima a planilha de trabalho e digite na grade: Enter e as setas andam na coluna."
        acoes={
          aplicados && (
            <Segmentos
              valor={modo}
              aoMudar={setModo}
              opcoes={[
                { valor: 'lista', rotulo: 'Lista', contagem: encontradas.length },
                { valor: 'lancamento', rotulo: 'Lançamento' },
              ]}
            />
          )
        }
      />

      {/* ---------------- Filtros ---------------- */}
      <Secao className="mb-5">
        <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          <Campo id="f-barras" rotulo="Código de barras" dica="bipe a etiqueta do copo">
            <Input
              id="f-barras"
              value={filtros.codigoBarras}
              onChange={(e) => mudar('codigoBarras', e.target.value)}
              onKeyDown={(e) => { if (e.key === 'Enter') pesquisar(); }}
              placeholder="26.014532" className="num h-9" autoFocus
            />
          </Campo>

          <Campo id="f-numero" rotulo="Nº da amostra">
            <Input
              id="f-numero"
              value={filtros.numeroAmostra}
              onChange={(e) => mudar('numeroAmostra', e.target.value)}
              onKeyDown={(e) => { if (e.key === 'Enter') pesquisar(); }}
              className="num h-9"
            />
          </Campo>

          <Campo id="f-ini" rotulo="Amostra inicial">
            <Input
              id="f-ini"
              value={filtros.amostraInicial}
              onChange={(e) => mudar('amostraInicial', e.target.value)}
              placeholder="26.014000" className="num h-9"
            />
          </Campo>

          <Campo id="f-fim" rotulo="Amostra final">
            <Input
              id="f-fim"
              value={filtros.amostraFinal}
              onChange={(e) => mudar('amostraFinal', e.target.value)}
              placeholder="26.014999" className="num h-9"
            />
          </Campo>

          <Campo id="f-grupo" rotulo="Análise">
            <SelecaoBusca
              id="f-grupo"
              valor={filtros.grupoId}
              aoMudar={(v) => { mudar('grupoId', v); mudar('tipoAnaliseId', 'todos'); }}
              opcoes={[
                { valor: 'todas', rotulo: 'Todas' },
                ...estado.grupos.map((g) => ({ valor: g.id, rotulo: g.nome.toUpperCase(), codigo: g.abreviacao })),
              ]}
              className="h-9"
            />
          </Campo>

          <Campo id="f-tipo" rotulo="Tipo de análise">
            <SelecaoBusca
              id="f-tipo"
              valor={filtros.tipoAnaliseId}
              aoMudar={(v) => mudar('tipoAnaliseId', v)}
              opcoes={[
                { valor: 'todos', rotulo: 'Todos' },
                ...tiposDoGrupo.map((t) => ({ valor: t.id, rotulo: t.nome, codigo: t.codigo })),
              ]}
              className="h-9"
            />
          </Campo>

          <Campo id="f-empresa" rotulo="Empresa">
            <Select value={filtros.unidadeId} onValueChange={(v) => mudar('unidadeId', v)}>
              <SelectTrigger id="f-empresa" className="h-9"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="todas">Todas</SelectItem>
                {estado.unidades.map((u) => (
                  <SelectItem key={u.id} value={u.id}>
                    <span className="num mr-2 text-[0.65rem] text-muted-foreground">{u.codigo}</span>
                    {u.sigla} — {u.nome}
                  </SelectItem>
                ))}
              </SelectContent>
            </Select>
          </Campo>

          <Campo id="f-situacao" rotulo="Situação">
            <Select value={filtros.situacao} onValueChange={(v) => mudar('situacao', v)}>
              <SelectTrigger id="f-situacao" className="h-9"><SelectValue /></SelectTrigger>
              <SelectContent>
                <SelectItem value="pendentes">Em aberto</SelectItem>
                <SelectItem value="pendente">Pendente</SelectItem>
                <SelectItem value="parcial">Parcial</SelectItem>
                <SelectItem value="lido">Lido</SelectItem>
                <SelectItem value="aprovado">Aprovado</SelectItem>
                <SelectItem value="todas">Todas</SelectItem>
              </SelectContent>
            </Select>
          </Campo>

          <Campo id="f-de" rotulo="Entrada — de">
            <Input id="f-de" type="date" value={filtros.de} onChange={(e) => mudar('de', e.target.value)} className="num h-9" />
          </Campo>

          <Campo id="f-ate" rotulo="Entrada — até">
            <Input id="f-ate" type="date" value={filtros.ate} onChange={(e) => mudar('ate', e.target.value)} className="num h-9" />
          </Campo>
        </div>

        <div className="mt-5 flex flex-wrap items-center gap-2 border-t border-[hsl(var(--line-soft))] pt-5">
          <Button onClick={pesquisar} className="gap-2">
            <Search className="h-4 w-4" /> Pesquisar
          </Button>
          <Button variant="ghost" onClick={limpar} className="gap-2 text-xs">
            <Eraser className="h-3.5 w-3.5" /> limpar filtros
          </Button>
          <Button
            variant="outline" onClick={abrirPlanilha} className="gap-2"
            disabled={aplicados !== null && encontradas.length === 0}
          >
            <Printer className="h-4 w-4" /> Planilha de trabalho
          </Button>
          {aplicados && (
            <span className="num ml-auto text-xs text-muted-foreground">
              {encontradas.length} {encontradas.length === 1 ? 'amostra' : 'amostras'}
              {blocos.length > 1 && ` · ${blocos.length} pacotes`}
            </span>
          )}
        </div>
      </Secao>

      {/* ---------------- Resultado da consulta ---------------- */}
      {!aplicados ? (
        <Secao>
          <Vazio
            icone={ListFilter}
            titulo="Defina a corrida"
            descricao={`1. Bipe o código de barras do copo, ou informe a amostra inicial e a final do pedido. 2. Pesquisar. 3. Imprima a planilha de trabalho para a bancada e, com as leituras, lance os valores na aba Lançamento.${
              podeLiberar ? ' 4. Para liberar: na Lista, marque as amostras LIDAS e clique em Liberar resultados.' : ''}`}
            acao={(
              <Button variant="outline" onClick={pesquisar} className="gap-2">
                <Search className="h-4 w-4" /> Ver tudo o que está em aberto
              </Button>
            )}
          />
        </Secao>
      ) : encontradas.length === 0 ? (
        <Secao>
          <Vazio icone={Search} titulo="Nenhuma amostra nesse filtro" descricao="Confira a faixa, a análise e o período." />
        </Secao>
      ) : modo === 'lista' ? (
        <>
        <Secao semPadding>
          <div className="overflow-x-auto">
            <table className="w-full border-collapse text-sm">
              <thead>
                <tr className="border-b border-[hsl(var(--line-soft))]">
                  {podeLiberar && (
                    <th className="w-10 py-2.5 pl-4 pr-0 text-left">
                      <Checkbox
                        checked={selecionadas.length === 0 ? false : todasProntasMarcadas ? true : 'indeterminate'}
                        onCheckedChange={marcarTodasProntas}
                        disabled={prontas.length === 0}
                        aria-label="Marcar todas as amostras prontas para liberar"
                      />
                    </th>
                  )}
                  {['Amostra', 'Análise', 'Tipo de análise', 'Profundidade', 'Propriedade', 'Talhão', 'Cultura', 'Situação']
                    .map((t, i) => (
                      <th key={t} className={cn('label-micro whitespace-nowrap px-4 py-2.5 font-medium',
                        i === 7 ? 'text-right' : 'text-left')}>{t}</th>
                    ))}
                </tr>
              </thead>
              <tbody>
                {visiveis.map((a) => {
                  const sit = situacao(a);
                  const bloqueio = bloqueios.get(a.id);
                  const marcavel = podeLiberar && bloqueio === undefined;
                  const marcada = marcavel && marcadas.has(a.id);
                  return (
                    <tr
                      key={a.id}
                      onClick={marcavel ? () => marcarAmostra(a.id, !marcada) : undefined}
                      className={cn('border-b border-[hsl(var(--line-soft))] last:border-0',
                        marcavel && 'cursor-pointer hover:bg-[hsl(var(--surface-raised))]',
                        marcada && 'bg-primary/5')}
                    >
                      {podeLiberar && (
                        <td className="w-10 py-2.5 pl-4 pr-0" onClick={(e) => e.stopPropagation()}>
                          {sit === 'aprovado' ? (
                            <CheckCheck className="h-4 w-4 text-[hsl(var(--success))]" aria-label="Já liberada" />
                          ) : bloqueio === 'lida-por-voce' ? (
                            <span title={MOTIVO_BLOQUEIO[bloqueio]} className="inline-flex">
                              <Lock className="h-3.5 w-3.5 text-muted-foreground/60" aria-label={MOTIVO_BLOQUEIO[bloqueio]} />
                            </span>
                          ) : (
                            <span title={bloqueio ? MOTIVO_BLOQUEIO[bloqueio] : undefined} className="inline-flex">
                              <Checkbox
                                checked={marcada}
                                disabled={!marcavel}
                                onCheckedChange={(v) => marcarAmostra(a.id, v === true)}
                                aria-label={`Marcar a amostra ${a.protocolo} para liberar`}
                              />
                            </span>
                          )}
                        </td>
                      )}
                      <td className="num whitespace-nowrap px-4 py-2.5 text-xs font-medium">{a.protocolo}</td>
                      <td className="px-4 py-2.5 text-xs uppercase text-muted-foreground">{grupoPorId.get(a.grupoId)?.nome}</td>
                      <td className="num px-4 py-2.5 text-xs">{a.tipoAnaliseId ? tipoAnalisePorId.get(a.tipoAnaliseId)?.codigo : '—'}</td>
                      <td className="num px-4 py-2.5 text-xs text-muted-foreground">{a.profundidade ?? '—'}</td>
                      <td className="px-4 py-2.5 text-xs text-muted-foreground">{a.fazenda ?? clientePorId.get(a.clienteId)?.nomeFantasia ?? '—'}</td>
                      <td className="num px-4 py-2.5 text-xs text-muted-foreground">{a.talhao ?? '—'}</td>
                      <td className="px-4 py-2.5 text-xs text-muted-foreground">{a.cultura ?? '—'}</td>
                      <td className="px-4 py-2.5 text-right">
                        <Pilula tom={TOM_SIT[sit]} className="px-1.5 py-0 text-[0.62rem]">{ROTULO_SIT[sit]}</Pilula>
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
          {encontradas.length > 200 && (
            <p className="num border-t border-[hsl(var(--line-soft))] px-4 py-3 text-center text-xs text-muted-foreground">
              mostrando 200 de {encontradas.length} — estreite o filtro
            </p>
          )}
        </Secao>

        {podeLiberar && (
          <BarraFixa className="mt-4">
            <CheckCheck className="h-4 w-4 shrink-0 text-primary" />
            <div className="min-w-0 flex-1">
              <p className="num text-sm text-foreground">
                {selecionadas.length > 0
                  ? `${selecionadas.length} de ${prontas.length} ${prontas.length === 1 ? 'amostra pronta marcada' : 'amostras prontas marcadas'} · ${ensaiosALiberar.length} ${ensaiosALiberar.length === 1 ? 'resultado' : 'resultados'}`
                  : prontas.length > 0
                    ? `${prontas.length} ${prontas.length === 1 ? 'amostra pronta' : 'amostras prontas'} para liberar. Marque na lista e clique em Liberar resultados.`
                    : 'Nenhuma amostra pronta para liberar nesta pesquisa: só sai a amostra com todas as leituras lançadas (LIDO).'}
              </p>
              <p className="text-xs text-muted-foreground">
                {lidasPorVoce > 0
                  ? `${lidasPorVoce} ${lidasPorVoce === 1 ? 'amostra lida' : 'amostras lidas'} por você: outro responsável técnico libera (ISO/IEC 17025). `
                  : ''}
                Liberar aprova os resultados; o laudo vai para Laudos, onde é assinado e enviado ao cliente.
              </p>
            </div>
            {selecionadas.length > 0 ? (
              <Button variant="ghost" size="sm" onClick={() => setMarcadas(new Set())} className="text-xs">
                limpar
              </Button>
            ) : prontas.length > 0 && (
              <Button variant="outline" size="sm" onClick={marcarTodasProntas} className="text-xs">
                Marcar todas as prontas
              </Button>
            )}
            <Button onClick={() => setConfirmarLiberacao(true)} disabled={selecionadas.length === 0} className="gap-2">
              <CheckCheck className="h-4 w-4" />
              Liberar resultados{selecionadas.length > 0 ? ` (${selecionadas.length})` : ''}
            </Button>
          </BarraFixa>
        )}
        </>
      ) : (
        <div id="grade-lancamento" className="scroll-mt-24 space-y-5">
          {!podeLancar && (
            <div className="flex items-start gap-2.5 rounded-[var(--radius-lg)] faixa-alerta border px-5 py-4">
              <TriangleAlert className="mt-0.5 h-4 w-4 shrink-0 text-[hsl(var(--warning))]" />
              <p className="text-xs leading-relaxed text-foreground">
                Seu papel permite consultar, mas não lançar resultados. A grade está em leitura.
              </p>
            </div>
          )}

          {blocos.map((bloco) => (
            <Secao
              key={bloco.chave}
              titulo={bloco.pacote ? `${bloco.pacote.codigo} — ${bloco.pacote.nome}` : 'Ensaios avulsos'}
              descricao={`${bloco.amostras.length} ${bloco.amostras.length === 1 ? 'amostra' : 'amostras'} · ${bloco.colunas.length} ${bloco.colunas.length === 1 ? 'elemento' : 'elementos'}`}
              semPadding
            >
              <div className="overflow-x-auto">
                <table className="w-full border-collapse text-sm">
                  <thead>
                    <tr className="border-b border-[hsl(var(--line-soft))]">
                      <th className="label-micro sticky left-0 z-10 bg-[hsl(var(--card))] px-4 py-2.5 text-left font-medium">
                        Amostra
                      </th>
                      {bloco.colunas.map((p) => (
                        <th key={p.id} className="label-micro whitespace-nowrap px-2 py-2.5 text-center font-medium">
                          <span className="block" title={p.nome}>{p.codigo}</span>
                          {p.unidade && <span className="block normal-case opacity-60">{p.unidade}</span>}
                        </th>
                      ))}
                    </tr>
                  </thead>
                  <tbody>
                    {bloco.amostras.map((a, linha) => (
                      <tr key={a.id} className="border-b border-[hsl(var(--line-soft))] last:border-0">
                        <td className="sticky left-0 z-10 bg-[hsl(var(--card))] px-4 py-1.5">
                          <span className="num block whitespace-nowrap text-xs font-medium">{a.protocolo}</span>
                          <span className="block max-w-[11rem] truncate text-[0.64rem] text-muted-foreground">
                            {a.identificacaoCampo}
                          </span>
                        </td>
                        {bloco.colunas.map((p, coluna) => {
                          const ensaio = ensaioDe(a.id, p.id);
                          return (
                            <Celula
                              key={p.id}
                              ensaio={ensaio}
                              parametro={p}
                              valor={ensaio ? valores[ensaio.id] : undefined}
                              somenteLeitura={!podeLancar || !ensaio || ensaio.status === 'aprovado'}
                              refCelula={registrarCelula(`${bloco.chave}:${linha}:${coluna}`)}
                              aoMudar={(v) => {
                                if (!ensaio) return;
                                setValores((atual) => ({ ...atual, [ensaio.id]: v }));
                              }}
                              aoNavegar={(delta) => navegar(bloco.chave, linha, coluna, delta)}
                            />
                          );
                        })}
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </Secao>
          ))}

          {podeLancar && (
            <BarraFixa>
              <TableProperties className="h-4 w-4 shrink-0 text-primary" />
              <p className="num flex-1 text-sm text-foreground">
                {pendencias.length === 0
                  ? 'Nenhuma alteração'
                  : `${pendencias.length} ${pendencias.length === 1 ? 'resultado pronto' : 'resultados prontos'} para gravar`}
              </p>
              {pendencias.length > 0 && (
                <Button variant="ghost" size="sm" onClick={() => setValores({})} className="text-xs">
                  descartar
                </Button>
              )}
              <Button onClick={gravar} disabled={pendencias.length === 0} className="gap-2">
                <Save className="h-4 w-4" /> Gravar e enviar para revisão
              </Button>
            </BarraFixa>
          )}
        </div>
      )}

      <AlertDialog open={confirmarLiberacao} onOpenChange={setConfirmarLiberacao}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>
              {selecionadas.length === 1
                ? `Liberar a amostra ${selecionadas[0].protocolo}?`
                : `Liberar ${selecionadas.length} amostras?`}
            </AlertDialogTitle>
            <AlertDialogDescription>
              {ensaiosALiberar.length} {ensaiosALiberar.length === 1 ? 'resultado será aprovado' : 'resultados serão aprovados'} no
              nome de {usuario.nome}.
              {!COM_BANCO && ' As amostras saem para o laudo, que fica em Laudos esperando a assinatura do responsável técnico; depois de assinado, é de lá que ele é enviado ao cliente.'}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>Cancelar</AlertDialogCancel>
            <AlertDialogAction onClick={liberar} className="gap-2">
              <CheckCheck className="h-4 w-4" /> Liberar
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>

      <PlanilhaTrabalho
        aberta={planilhaAberta}
        aoFechar={() => setPlanilhaAberta(false)}
        blocos={blocos}
        ensaioDe={ensaioDe}
      />
    </>
  );
}

/* ---------------- célula da grade ---------------- */

function Celula({
  ensaio, parametro, valor, somenteLeitura, refCelula, aoMudar, aoNavegar,
}: {
  ensaio: Ensaio | undefined;
  parametro: Parametro;
  valor: string | undefined;
  somenteLeitura: boolean;
  refCelula: (el: HTMLInputElement | null) => void;
  aoMudar: (v: string) => void;
  aoNavegar: (delta: number) => void;
}) {
  if (!ensaio) {
    return <td className="px-2 py-1.5 text-center text-xs text-muted-foreground/40">—</td>;
  }

  const texto = valor ?? (ensaio.valor !== undefined ? numero(ensaio.valor, parametro.casasDecimais) : '');
  const numerico = Number(texto.replace(',', '.'));
  const temValor = texto.trim() !== '' && Number.isFinite(numerico);
  const sujo = valor !== undefined && valor !== (ensaio.valor !== undefined ? numero(ensaio.valor, parametro.casasDecimais) : '');

  const foraDeFaixa = temValor && parametro.limiteInferior !== undefined &&
    (numerico < parametro.limiteInferior || numerico > (parametro.limiteSuperior ?? Infinity));

  const cor = parametro.ehPh && temValor ? corDoPh(numerico) : undefined;
  const faixa = parametro.ehPh && temValor
    ? classificarPh(numerico, parametro.extrator ?? 'H2O')
    : undefined;

  return (
    <td className="px-1 py-1">
      <input
        ref={refCelula}
        value={texto}
        readOnly={somenteLeitura}
        inputMode="decimal"
        aria-label={`${parametro.nome}${parametro.unidade ? ` em ${parametro.unidade}` : ''}`}
        title={faixa ? `${faixa.rotulo} — ${faixa.descricao}` : parametro.nome}
        onChange={(e) => aoMudar(e.target.value)}
        onFocus={(e) => e.currentTarget.select()}
        onKeyDown={(e) => {
          if (e.key === 'Enter' || e.key === 'ArrowDown') { e.preventDefault(); aoNavegar(1); }
          if (e.key === 'ArrowUp') { e.preventDefault(); aoNavegar(-1); }
        }}
        className={cn(
          'num h-8 w-[5.5rem] rounded-[var(--radius-sm)] border bg-[hsl(var(--surface-sunken))] px-2 text-center text-sm',
          'transition-colors focus:outline-none focus:ring-2 focus:ring-primary/40',
          somenteLeitura && 'cursor-default opacity-60',
          foraDeFaixa ? 'border-destructive text-destructive'
            : sujo ? 'border-primary/60'
            : 'border-[hsl(var(--line-soft))]',
        )}
        style={cor && !foraDeFaixa ? { color: cor, borderColor: `${cor}66` } : undefined}
      />
    </td>
  );
}

/**
 * O rótulo precisa apontar para o controle: sem isso o leitor de tela
 * anuncia o campo sem nome, e o teste automatizado também não o encontra.
 */
function Campo({
  id, rotulo, dica, children,
}: { id: string; rotulo: string; dica?: string; children: React.ReactNode }) {
  return (
    <div>
      <Label htmlFor={id} className="label-micro mb-2 block">{rotulo}</Label>
      {children}
      {dica && <p className="mt-1 text-[0.64rem] text-muted-foreground">{dica}</p>}
    </div>
  );
}
