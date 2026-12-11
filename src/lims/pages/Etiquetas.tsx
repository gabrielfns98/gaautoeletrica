/* ============================================================
   BANCADA — etiquetas de amostra
   O protocolo impresso em código de barras é o que faz a planilha
   do instrumento casar sozinha com a amostra na importação. Sem
   ele, alguém confere número a número.

   A tela segue o balcão: amostras separadas por dia de entrada e,
   dentro do dia, na ordem em que chegaram. O que já foi impresso
   fica em verde, e a recepção escolhe o que vai para a impressora.
   No papel sai uma folha corrida, sem os títulos dos dias: título
   no meio da folha desalinharia o papel de etiquetas pré-cortado.
   ============================================================ */

import { useMemo, useState } from 'react';
import { Barcode, Check, CheckCheck, Printer, X } from 'lucide-react';
import { toast } from 'sonner';

import { cn } from '@/lib/utils';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';

import { useAcoes, useBancada } from '../data/store';
import { Etiqueta, FORMATOS_ETIQUETA } from '../components/Etiqueta';
import type { FormatoEtiqueta } from '../components/Etiqueta';
import { CabecalhoPagina, BarraFiltros, Secao, Segmentos, Vazio, filtrar } from '../components/primitivos';
import { SelecaoBusca, type OpcaoBusca } from '../components/SelecaoBusca';
import { dataHora, dataISOLocal } from '../lib/format';
import type { Amostra } from '../types';

type Periodo = 'hoje' | '7d' | '30d' | 'tudo' | 'livre';
type Situacao = 'todas' | 'pendentes' | 'impressas';

/* Acima disso a página pesa e ninguém imprime de uma vez. */
const LIMITE = 240;

/** aaaa-mm-dd de n dias atrás, no fuso do laboratório. */
const diaMenos = (n: number) => dataISOLocal(new Date(Date.now() - n * 86_400_000));

/** "Hoje — quinta-feira, 11 de dezembro de 2026". */
function rotuloDia(dia: string, hoje: string, ontem: string): string {
  const [a, m, d] = dia.split('-').map(Number);
  const texto = new Date(Date.UTC(a, m - 1, d, 12)).toLocaleDateString('pt-BR', {
    timeZone: 'UTC', weekday: 'long', day: 'numeric', month: 'long', year: 'numeric',
  });
  if (dia === hoje) return `Hoje — ${texto}`;
  if (dia === ontem) return `Ontem — ${texto}`;
  return texto.charAt(0).toUpperCase() + texto.slice(1);
}

/** "11/12 08:31": o ano só ocupa espaço em cima da etiqueta. */
const quandoImpressa = (iso: string) => dataHora(iso).replace(/\/\d{4},?/, '');

const plural = (n: number, um: string, varios: string) => `${n} ${n === 1 ? um : varios}`;

export default function Etiquetas() {
  const { estado, pode } = useBancada();
  const { marcarEtiquetas } = useAcoes();
  const [formato, setFormato] = useState<FormatoEtiqueta>('a4-3x8');
  /* Quantas etiquetas cada amostra leva: uma no saco, outra no copo da
     bancada, outra na caixa do arquivo — cada laboratório tem o seu. */
  const [copias, setCopias] = useState<'1' | '2' | '3' | '4'>('1');
  const porAmostra = Number(copias);
  const [loteId, setLoteId] = useState<string>('todos');
  const [busca, setBusca] = useState('');
  const [periodo, setPeriodo] = useState<Periodo>('7d');
  const [deLivre, setDeLivre] = useState('');
  const [ateLivre, setAteLivre] = useState('');
  const [situacao, setSituacao] = useState<Situacao>('todas');
  const [selecionadas, setSelecionadas] = useState<Set<string>>(() => new Set());

  const hoje = diaMenos(0);
  const ontem = diaMenos(1);

  const [de, ate] = periodo === 'livre' ? [deLivre, ateLivre]
    : periodo === 'hoje' ? [hoje, hoje]
    : periodo === '7d' ? [diaMenos(6), hoje]
    : periodo === '30d' ? [diaMenos(29), hoje]
    : ['', ''];

  /* Mexer numa das datas transforma o atalho em período livre. */
  const mudarData = (qual: 'de' | 'ate', valor: string) => {
    setDeLivre(qual === 'de' ? valor : de);
    setAteLivre(qual === 'ate' ? valor : ate);
    setPeriodo('livre');
  };

  const clientePorId = useMemo(
    () => new Map(estado.clientes.map((c) => [c.id, c])),
    [estado.clientes],
  );
  const grupoPorId = useMemo(
    () => new Map(estado.grupos.map((g) => [g.id, g])),
    [estado.grupos],
  );

  /* Dia e instante de entrada calculados uma vez: a ordenação compara
     milhares de pares e formatar data em cada comparação pesa. */
  const entrada = useMemo(
    () => new Map(estado.amostras.map((a) => [a.id, { dia: dataISOLocal(a.dataRecepcao), instante: +new Date(a.dataRecepcao) }])),
    [estado.amostras],
  );

  /* Lotes recentes primeiro: etiqueta se imprime logo depois de protocolar. */
  const opcoesLote = useMemo<OpcaoBusca[]>(() => [
    { valor: 'todos', rotulo: 'Todos os lotes' },
    ...[...estado.lotesRecepcao]
      .sort((a, b) => +new Date(b.dataRecepcao) - +new Date(a.dataRecepcao))
      .map((l) => ({
        valor: l.id,
        rotulo: `${l.numero} · ${clientePorId.get(l.clienteId)?.nome ?? '—'}`,
        detalhe: `${dataHora(l.dataRecepcao)} · ${plural(l.quantidadeAmostras, 'amostra', 'amostras')}`,
        palavras: [l.notaFiscalRemessa],
      })),
  ], [estado.lotesRecepcao, clientePorId]);

  const { visiveis, total } = useMemo(() => {
    let lista = loteId === 'todos'
      ? estado.amostras
      : estado.amostras.filter((a) => a.loteRecepcaoId === loteId);
    if (de || ate) {
      lista = lista.filter((a) => {
        const dia = entrada.get(a.id)?.dia ?? '';
        return (!de || dia >= de) && (!ate || dia <= ate);
      });
    }
    if (situacao === 'pendentes') lista = lista.filter((a) => !a.etiquetaImpressaEm);
    if (situacao === 'impressas') lista = lista.filter((a) => a.etiquetaImpressaEm);
    lista = filtrar(lista, busca, (a) => [
      a.protocolo, a.identificacaoCampo, a.fazenda, a.talhao,
      clientePorId.get(a.clienteId)?.nome,
    ]);
    /* Dia mais recente em cima; dentro do dia, na ordem em que chegou. */
    const ordenadas = [...lista].sort((a, b) => {
      const ea = entrada.get(a.id); const eb = entrada.get(b.id);
      if (!ea || !eb) return 0;
      if (ea.dia !== eb.dia) return eb.dia.localeCompare(ea.dia);
      return ea.instante - eb.instante || a.protocolo.localeCompare(b.protocolo);
    });
    return { visiveis: ordenadas.slice(0, LIMITE), total: ordenadas.length };
  }, [estado.amostras, loteId, de, ate, situacao, busca, clientePorId, entrada]);

  const dias = useMemo(() => {
    const grupos: Array<{ dia: string; amostras: Amostra[] }> = [];
    for (const a of visiveis) {
      const dia = entrada.get(a.id)?.dia ?? '';
      const ultimo = grupos[grupos.length - 1];
      if (ultimo?.dia === dia) ultimo.amostras.push(a);
      else grupos.push({ dia, amostras: [a] });
    }
    return grupos;
  }, [visiveis, entrada]);

  const escolhidas = visiveis.filter((a) => selecionadas.has(a.id));
  const paraImprimir = escolhidas.length > 0 ? escolhidas : visiveis;
  const pendentesVisiveis = visiveis.filter((a) => !a.etiquetaImpressaEm);

  if (!pode('amostras:ver')) {
    return (
      <>
        <CabecalhoPagina eyebrow="Recepção" titulo="Etiquetas" />
        <Secao><Vazio icone={Barcode} titulo="Sem permissão para ver amostras" /></Secao>
      </>
    );
  }

  const medidas = FORMATOS_ETIQUETA[formato];

  const alternar = (ids: string[], marcar?: boolean) => {
    setSelecionadas((atual) => {
      const novo = new Set(atual);
      const ligar = marcar ?? !ids.every((id) => atual.has(id));
      for (const id of ids) {
        if (ligar) novo.add(id); else novo.delete(id);
      }
      return novo;
    });
  };

  const imprimir = () => {
    const lista = paraImprimir;
    if (lista.length === 0) return;
    const anteriores = Object.fromEntries(lista.map((a) => [a.id, a.etiquetaImpressaEm]));
    /* A folha de impressão já mostra exatamente `lista`; o navegador
       segura aqui até o diálogo de impressão fechar. */
    window.print();
    const agora = new Date().toISOString();
    marcarEtiquetas(
      Object.fromEntries(lista.map((a) => [a.id, agora])),
      `${plural(lista.length * porAmostra, 'etiqueta', 'etiquetas')} de ${plural(lista.length, 'amostra', 'amostras')}`,
    );
    setSelecionadas(new Set());
    toast.success(`${plural(lista.length, 'amostra marcada', 'amostras marcadas')} como impressa${lista.length === 1 ? '' : 's'}`, {
      description: 'Ficam em verde na lista. Se a impressão não saiu, desfaça.',
      action: { label: 'Desfazer', onClick: () => marcarEtiquetas(anteriores) },
      duration: 10_000,
    });
  };

  const nEtiquetas = paraImprimir.length * porAmostra;

  return (
    <>
      <div className="sem-impressao">
        <CabecalhoPagina
          eyebrow="Recepção"
          titulo="Etiquetas"
          descricao="Protocolo em Code128 para o leitor da bancada casar a amostra sozinho. Separadas por dia de entrada, na ordem em que chegaram; as já impressas ficam em verde."
          acoes={
            <Button onClick={imprimir} disabled={paraImprimir.length === 0}>
              <Printer className="h-4 w-4" />
              {escolhidas.length > 0 ? 'Imprimir selecionadas' : 'Imprimir todas'}
              {paraImprimir.length > 0 ? ` (${nEtiquetas})` : ''}
            </Button>
          }
        />

        <Secao>
          <BarraFiltros busca={busca} aoBuscar={setBusca} placeholder="Protocolo, identificação, cliente, propriedade…">
            <div className="flex items-center gap-2">
              <Label htmlFor="etiqueta-lote" className="text-xs text-muted-foreground">Lote</Label>
              <SelecaoBusca
                id="etiqueta-lote"
                valor={loteId}
                aoMudar={(v) => { setLoteId(v); if (v !== 'todos') setPeriodo('tudo'); }}
                opcoes={opcoesLote}
                placeholderBusca="Pedido, cliente ou NF…"
                className="h-9 w-[17rem] text-sm"
              />
            </div>
          </BarraFiltros>

          <div className="mt-3 flex flex-wrap items-center gap-x-5 gap-y-3">
            <div className="flex flex-wrap items-center gap-2">
              <span className="text-xs text-muted-foreground">Entrada</span>
              <Segmentos
                valor={periodo === 'livre' ? ('' as Periodo) : periodo}
                aoMudar={(v) => setPeriodo(v)}
                opcoes={[
                  { valor: 'hoje' as const, rotulo: 'Hoje' },
                  { valor: '7d' as const, rotulo: '7 dias' },
                  { valor: '30d' as const, rotulo: '30 dias' },
                  { valor: 'tudo' as const, rotulo: 'Tudo' },
                ]}
              />
              <Label htmlFor="etiqueta-de" className="sr-only">De</Label>
              <Input
                id="etiqueta-de" type="date" value={de} max={ate || undefined}
                onChange={(e) => mudarData('de', e.target.value)}
                className="num h-9 w-[9.5rem] text-xs"
              />
              <span className="text-xs text-muted-foreground">até</span>
              <Label htmlFor="etiqueta-ate" className="sr-only">Até</Label>
              <Input
                id="etiqueta-ate" type="date" value={ate} min={de || undefined}
                onChange={(e) => mudarData('ate', e.target.value)}
                className="num h-9 w-[9.5rem] text-xs"
              />
            </div>
            <Segmentos
              valor={situacao}
              aoMudar={setSituacao}
              opcoes={[
                { valor: 'todas' as const, rotulo: 'Todas' },
                { valor: 'pendentes' as const, rotulo: 'A imprimir' },
                { valor: 'impressas' as const, rotulo: 'Impressas' },
              ]}
            />
          </div>

          <div className="mt-3 flex flex-wrap items-center justify-between gap-3">
            <div className="flex flex-wrap items-center gap-3">
              <Segmentos
                valor={formato}
                aoMudar={setFormato}
                opcoes={(Object.keys(FORMATOS_ETIQUETA) as FormatoEtiqueta[]).map((f) => ({
                  valor: f, rotulo: FORMATOS_ETIQUETA[f].rotulo,
                }))}
              />
              <span className="text-xs text-muted-foreground">Por amostra</span>
              <Segmentos
                valor={copias}
                aoMudar={setCopias}
                opcoes={(['1', '2', '3', '4'] as const).map((n) => ({ valor: n, rotulo: `${n}×` }))}
              />
            </div>
            <p className="text-xs text-muted-foreground">
              {total > LIMITE
                ? `Mostrando as ${LIMITE} mais recentes de ${total} — refine o filtro para ver o resto.`
                : `${plural(visiveis.length, 'amostra', 'amostras')} · ${pendentesVisiveis.length} a imprimir`}
            </p>
          </div>

          {/* Seleção: o que vai para a impressora. */}
          <div className="mt-4 flex flex-wrap items-center gap-2 border-t border-[hsl(var(--line-soft))] pt-3">
            {escolhidas.length > 0 ? (
              <>
                <span className="text-xs font-medium text-foreground">
                  {plural(escolhidas.length, 'amostra selecionada', 'amostras selecionadas')} · {plural(escolhidas.length * porAmostra, 'etiqueta', 'etiquetas')}
                </span>
                <Button variant="ghost" size="sm" className="h-7 gap-1 text-xs" onClick={() => setSelecionadas(new Set())}>
                  <X className="h-3.5 w-3.5" /> Limpar seleção
                </Button>
              </>
            ) : (
              <span className="text-xs text-muted-foreground">
                Clique nas etiquetas para escolher quais imprimir. Sem seleção, imprime todas do filtro.
              </span>
            )}
            <Button
              variant="outline" size="sm" className="ml-auto h-7 gap-1.5 text-xs"
              disabled={pendentesVisiveis.length === 0}
              onClick={() => alternar(pendentesVisiveis.map((a) => a.id), true)}
            >
              <CheckCheck className="h-3.5 w-3.5" /> Selecionar as não impressas ({pendentesVisiveis.length})
            </Button>
          </div>
        </Secao>

        {visiveis.length === 0 && (
          <Secao className="mt-5">
            <Vazio
              icone={Barcode}
              titulo={periodo === 'hoje' ? 'Nenhuma amostra recebida hoje' : 'Nenhuma amostra no filtro'}
              descricao="Mude o período de entrada, escolha um lote ou busque pelo protocolo."
            />
          </Secao>
        )}

        {dias.map((g) => {
          const ids = g.amostras.map((a) => a.id);
          const marcadas = ids.filter((id) => selecionadas.has(id)).length;
          const impressas = g.amostras.filter((a) => a.etiquetaImpressaEm).length;
          const rotulo = rotuloDia(g.dia, hoje, ontem);
          return (
            <section key={g.dia} className="mt-6" aria-label={rotulo}>
              <div className="mb-2 flex flex-wrap items-center justify-between gap-2 px-1">
                <label className="flex cursor-pointer items-center gap-2.5">
                  <Checkbox
                    checked={marcadas === 0 ? false : marcadas === ids.length ? true : 'indeterminate'}
                    onCheckedChange={() => alternar(ids)}
                    aria-label={`Selecionar todas de ${rotulo}`}
                  />
                  <span className="text-sm font-semibold text-foreground">{rotulo}</span>
                </label>
                <span className="text-xs text-muted-foreground">
                  {plural(g.amostras.length, 'amostra', 'amostras')}
                  {impressas > 0 && (
                    <>
                      {' · '}
                      <span className="text-emerald-700 dark:text-emerald-400">{plural(impressas, 'impressa', 'impressas')}</span>
                    </>
                  )}
                  {g.amostras.length - impressas > 0 && ` · ${g.amostras.length - impressas} a imprimir`}
                </span>
              </div>
              {/* A folha tem medida de papel, não de tela: no celular ela rola
                  dentro da caixa em vez de empurrar a página. */}
              <div className="overflow-x-auto rounded-[var(--radius-lg)]">
                <div
                  className="grid w-max justify-start gap-2 bg-white p-3"
                  style={{ gridTemplateColumns: `repeat(${medidas.colunas}, ${medidas.largura})` }}
                >
                  {g.amostras.flatMap((a) => Array.from({ length: porAmostra }, (_, i) => {
                    const marcada = selecionadas.has(a.id);
                    const impressa = Boolean(a.etiquetaImpressaEm);
                    return (
                      /* div com papel de botão: a etiqueta é um bloco, e bloco
                         dentro de <button> não é HTML válido. */
                      <div
                        role="button"
                        tabIndex={0}
                        key={`${a.id}-${i}`}
                        onClick={() => alternar([a.id])}
                        onKeyDown={(e) => {
                          if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); alternar([a.id]); }
                        }}
                        aria-pressed={marcada}
                        aria-label={`${a.protocolo}${impressa ? ', já impressa' : ', a imprimir'}`}
                        className={cn(
                          'flex cursor-pointer select-none flex-col rounded-[6px] border p-1 text-left outline-none transition-shadow focus-visible:ring-2 focus-visible:ring-ring',
                          impressa ? 'border-emerald-400 bg-emerald-50' : 'border-transparent hover:border-neutral-300',
                          marcada && 'ring-2 ring-[hsl(var(--foreground))] ring-offset-1',
                        )}
                      >
                        <span className="mb-1 flex h-4 items-center justify-between gap-2 px-0.5 text-[0.6rem] leading-none">
                          <span className="flex items-center gap-1.5">
                            <span
                              aria-hidden
                              className={cn(
                                'flex h-3.5 w-3.5 items-center justify-center rounded-[3px] border',
                                marcada ? 'border-neutral-900 bg-neutral-900 text-white' : 'border-neutral-400 bg-white',
                              )}
                            >
                              {marcada && <Check className="h-2.5 w-2.5" strokeWidth={3} />}
                            </span>
                            {porAmostra > 1 && <span className="text-neutral-500">{i + 1}/{porAmostra}</span>}
                          </span>
                          {impressa
                            ? <span className="font-medium text-emerald-700">✓ impressa {quandoImpressa(a.etiquetaImpressaEm as string)}</span>
                            : <span className="text-neutral-500">a imprimir</span>}
                        </span>
                        <Etiqueta
                          amostra={a}
                          cliente={clientePorId.get(a.clienteId)?.nome ?? ''}
                          grupo={grupoPorId.get(a.grupoId)?.abreviacao ?? ''}
                          altura={medidas.altura}
                          barras={medidas.barras}
                        />
                      </div>
                    );
                  }))}
                </div>
              </div>
            </section>
          );
        })}
      </div>

      {/* O que vai para o papel: só as escolhidas (ou todas do filtro),
          em folha corrida. Na tela não aparece. */}
      <div
        className="folha-etiquetas hidden justify-start print:grid"
        style={{ gridTemplateColumns: `repeat(${medidas.colunas}, ${medidas.largura})` }}
        aria-hidden
      >
        {paraImprimir.flatMap((a) => Array.from({ length: porAmostra }, (_, i) => (
          <Etiqueta
            key={`${a.id}-${i}`}
            amostra={a}
            cliente={clientePorId.get(a.clienteId)?.nome ?? ''}
            grupo={grupoPorId.get(a.grupoId)?.abreviacao ?? ''}
            altura={medidas.altura}
            barras={medidas.barras}
          />
        )))}
      </div>
    </>
  );
}
