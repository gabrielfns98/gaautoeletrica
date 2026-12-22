/* ============================================================
   BANCADA — lista de trabalho de ensaios
   Visão transversal às amostras, para revisar e aprovar em lote.
   ============================================================ */

import { useCallback, useMemo, useState } from 'react';
import { CheckCheck, FlaskConical, Lock, RotateCcw, TriangleAlert } from 'lucide-react';
import { toast } from 'sonner';

import { cn } from '@/lib/utils';
import { Button } from '@/components/ui/button';
import { Checkbox } from '@/components/ui/checkbox';

import { useAcoes, useBancada, useIndices } from '../data/store';
import { podeAprovarEnsaio } from '../lib/rbac';
import { amostraPronta } from '../lib/liberacao';
import { FONTE_CONFERENCIA, alertasDo, conferirSolo } from '../lib/conferencia';
import type { AlertaConferencia, ValoresAmostra } from '../lib/conferencia';
import { numero, tempoRelativo } from '../lib/format';
import { compararNumero } from '../lib/numeracao';
import {
  BarraFiltros, CabecalhoPagina, Indicador, Pilula, Secao, Segmentos, Tabela, Vazio, filtrar,
} from '../components/primitivos';
import { ChipPh } from '../components/ph-visual';
import type { TomStatus } from '../components/primitivos';
import { SelecaoBusca } from '../components/SelecaoBusca';
import { SeloConferencia } from '../components/conferencia';
import type { Ensaio, StatusEnsaio } from '../types';

const TOM: Record<StatusEnsaio, TomStatus> = {
  pendente: 'neutro',
  'em-bancada': 'info',
  lido: 'alerta',
  revisado: 'info',
  aprovado: 'sucesso',
  repetir: 'erro',
};

type Filtro = 'todos' | StatusEnsaio;

export default function Ensaios() {
  const { estado, usuario, papel, pode } = useBancada();
  const { aprovarEnsaio, repetirEnsaio } = useAcoes();
  const { amostraPorId, parametroPorId, usuarioPorId, clientePorId } = useIndices();

  const [filtro, setFiltro] = useState<Filtro>('lido');
  const [busca, setBusca] = useState('');
  const [parametroFiltro, setParametroFiltro] = useState('todos');
  const [marcados, setMarcados] = useState<string[]>([]);
  const [soComAlerta, setSoComAlerta] = useState(false);

  /* A conferência dos dados brutos (FOR-SOL-001) olha a amostra inteira:
     o Ca sozinho não diz nada, o Ca com o Mg, o K, o H+Al e a MO diz. */
  const alertasPorAmostra = useMemo(() => {
    const valores = new Map<string, ValoresAmostra>();
    for (const e of estado.ensaios) {
      if (amostraPorId.get(e.amostraId)?.grupoId !== 'solo') continue;
      const codigo = parametroPorId.get(e.parametroId)?.codigo;
      if (!codigo) continue;
      const daAmostra = valores.get(e.amostraId) ?? {};
      daAmostra[codigo] = e.valor;
      valores.set(e.amostraId, daAmostra);
    }
    const mapa = new Map<string, AlertaConferencia[]>();
    for (const [amostraId, v] of valores) {
      const alertas = conferirSolo(v);
      if (alertas.length > 0) mapa.set(amostraId, alertas);
    }
    return mapa;
  }, [estado.ensaios, amostraPorId, parametroPorId]);

  const alertasDoEnsaio = useCallback((e: Ensaio) => {
    const codigo = parametroPorId.get(e.parametroId)?.codigo;
    return codigo ? alertasDo(alertasPorAmostra.get(e.amostraId) ?? [], codigo) : [];
  }, [alertasPorAmostra, parametroPorId]);

  const contagens = useMemo(() => {
    const c: Record<string, number> = { todos: estado.ensaios.length };
    for (const e of estado.ensaios) c[e.status] = (c[e.status] ?? 0) + 1;
    return c;
  }, [estado.ensaios]);

  /* Na sequência do número da amostra, como no livro de entrada: a fila
     do analista começa pela amostra mais antiga. Os ensaios de uma mesma
     amostra ficam na ordem do pacote (o sort é estável). */
  const emSequencia = useMemo(() => {
    const posicao = new Map(
      [...estado.amostras].sort((a, b) => compararNumero(a.protocolo, b.protocolo)).map((a, i) => [a.id, i]),
    );
    const fim = posicao.size;
    return [...estado.ensaios].sort((a, b) => (posicao.get(a.amostraId) ?? fim) - (posicao.get(b.amostraId) ?? fim));
  }, [estado.amostras, estado.ensaios]);

  const doFiltro = useMemo(() => {
    let base = emSequencia;
    if (filtro !== 'todos') base = base.filter((e) => e.status === filtro);
    if (parametroFiltro !== 'todos') base = base.filter((e) => e.parametroId === parametroFiltro);
    return filtrar(base, busca, (e) => [
      amostraPorId.get(e.amostraId)?.protocolo,
      amostraPorId.get(e.amostraId)?.identificacaoCampo,
      parametroPorId.get(e.parametroId)?.nome,
    ]);
  }, [emSequencia, filtro, parametroFiltro, busca, amostraPorId, parametroPorId]);

  /* O número do botão é o que o filtro vai mostrar nesta aba — e não as
     amostras com alerta do sistema inteiro, aprovadas há meses inclusive. */
  const comAlerta = useMemo(
    () => doFiltro.filter((e) => alertasDoEnsaio(e).length > 0),
    [doFiltro, alertasDoEnsaio],
  );

  const listados = useMemo(
    () => (soComAlerta ? comAlerta : doFiltro).slice(0, 150),
    [soComAlerta, comAlerta, doFiltro],
  );

  const aprovaveis = useMemo(
    () => listados.filter((e) =>
      (e.status === 'lido' || e.status === 'revisado') &&
      podeAprovarEnsaio(papel, usuario, e.analistaId).permitido),
    [listados, papel, usuario],
  );

  const bloqueados = useMemo(
    () => listados.filter((e) =>
      (e.status === 'lido' || e.status === 'revisado') && e.analistaId === usuario.id),
    [listados, usuario.id],
  );

  const aprovarMarcados = () => {
    const validos = marcados.filter((id) => aprovaveis.some((e) => e.id === id));
    if (validos.length === 0) {
      toast.error('Nenhum ensaio elegível selecionado.');
      return;
    }
    validos.forEach((id) => aprovarEnsaio(id));
    setMarcados([]);
    avisarAprovacao(validos);
  };

  /* Quem aprova precisa saber quando a aprovação fechou uma amostra:
     é aí que o laudo dela nasce, esperando a assinatura. A conta é a
     mesma do redutor, feita sobre o estado como vai ficar. */
  const avisarAprovacao = (aprovados: string[]) => {
    const ids = new Set(aprovados);
    const depois = estado.ensaios.map((e) => (ids.has(e.id) ? { ...e, status: 'aprovado' as const } : e));
    const tocadas = new Set(estado.ensaios.filter((e) => ids.has(e.id)).map((e) => e.amostraId));
    const fechadas = [...tocadas].filter((id) => {
      const a = amostraPorId.get(id);
      return a && a.status !== 'liberada' && a.status !== 'cancelada' && amostraPronta(id, depois);
    });
    const titulo = aprovados.length === 1 ? 'Resultado aprovado.' : `${aprovados.length} resultados aprovados.`;
    if (fechadas.length === 0) { toast.success(titulo); return; }
    toast.success(titulo, {
      description: `${fechadas.length === 1 ? 'Uma amostra liberada' : `${fechadas.length} amostras liberadas`}: o laudo já está em Laudos, esperando a assinatura do responsável técnico.`,
    });
  };

  const parametrosEmUso = useMemo(() => {
    const ids = new Set(estado.ensaios.map((e) => e.parametroId));
    return estado.parametros.filter((p) => ids.has(p.id));
  }, [estado.ensaios, estado.parametros]);

  return (
    <>
      <CabecalhoPagina
        eyebrow="Produção"
        titulo="Ensaios"
        descricao="Revisão técnica e liberação de resultados. A segregação de funções exigida pela ISO/IEC 17025 é aplicada aqui: ninguém aprova o próprio resultado."
        acoes={
          <SelecaoBusca
            aria-label="Parâmetro"
            valor={parametroFiltro}
            aoMudar={setParametroFiltro}
            opcoes={[
              { valor: 'todos', rotulo: 'Todos os parâmetros' },
              ...parametrosEmUso.map((p) => ({ valor: p.id, rotulo: p.nome, codigo: p.codigo })),
            ]}
            placeholderBusca="Buscar parâmetro: pH, fósforo, K…"
            className="h-9 w-56 text-xs"
          />
        }
      >
        <div className="mt-6">
          <Segmentos
            valor={filtro}
            aoMudar={(v) => { setFiltro(v); setMarcados([]); }}
            opcoes={[
              { valor: 'todos', rotulo: 'Todos', contagem: contagens.todos },
              { valor: 'pendente', rotulo: 'Pendentes', contagem: contagens.pendente ?? 0 },
              { valor: 'em-bancada', rotulo: 'Em bancada', contagem: contagens['em-bancada'] ?? 0 },
              { valor: 'lido', rotulo: 'Lidos', contagem: contagens.lido ?? 0 },
              { valor: 'revisado', rotulo: 'Revisados', contagem: contagens.revisado ?? 0 },
              { valor: 'aprovado', rotulo: 'Aprovados', contagem: contagens.aprovado ?? 0 },
              { valor: 'repetir', rotulo: 'Repetir', contagem: contagens.repetir ?? 0 },
            ]}
          />
        </div>
      </CabecalhoPagina>

      <div className="mb-5 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <Indicador rotulo="Aguardando revisão" valor={contagens.lido ?? 0} detalhe="resultados lidos na bancada" />
        <Indicador rotulo="Aprovados" valor={contagens.aprovado ?? 0} detalhe={`${numero(((contagens.aprovado ?? 0) / estado.ensaios.length) * 100, 0)}% do total`} />
        <Indicador rotulo="Em repetição" valor={contagens.repetir ?? 0} detalhe="devolvidos pela revisão" destaque={(contagens.repetir ?? 0) > 0} />
        <Indicador
          rotulo="Bloqueados para você"
          valor={bloqueados.length}
          detalhe="lidos por você — exigem outro revisor"
          icone={Lock}
        />
      </div>

      {pode('analises:aprovar') && marcados.length > 0 && (
        <div className="animate-rise mb-4 flex flex-wrap items-center gap-3 rounded-[var(--radius-lg)] border border-primary/30 bg-primary/8 px-5 py-3.5">
          <p className="num flex-1 text-sm text-foreground">
            {marcados.length} {marcados.length === 1 ? 'ensaio selecionado' : 'ensaios selecionados'}
          </p>
          <Button variant="ghost" size="sm" onClick={() => setMarcados([])} className="text-xs">limpar</Button>
          <Button size="sm" onClick={aprovarMarcados} className="gap-1.5 text-xs">
            <CheckCheck className="h-3.5 w-3.5" /> Aprovar selecionados
          </Button>
        </div>
      )}

      <Secao semPadding>
        <div className="px-5 pt-5">
          <BarraFiltros busca={busca} aoBuscar={setBusca} placeholder="Buscar por protocolo, identificação ou parâmetro…">
            {alertasPorAmostra.size > 0 && (
              <Button
                variant={soComAlerta ? 'default' : 'outline'}
                size="sm"
                aria-pressed={soComAlerta}
                onClick={() => { setSoComAlerta((v) => !v); setMarcados([]); }}
                className="h-10 gap-1.5 text-xs"
                title={`Ensaios desta lista em que a conferência dos dados brutos de solo (${FONTE_CONFERENCIA}) pede para repetir ou conferir`}
              >
                <TriangleAlert className="h-3.5 w-3.5" />
                Alertas da conferência
                <span
                  className={cn(
                    'num rounded-full px-1.5 text-[0.62rem]',
                    // Com o filtro ligado o botão fica cheio: o número passa a branco para ser lido.
                    soComAlerta ? 'bg-white/20 text-primary-foreground' : 'bg-[hsl(var(--warning)/0.16)] text-[hsl(var(--warning))]',
                  )}
                >
                  {comAlerta.length}
                </span>
              </Button>
            )}
          </BarraFiltros>
        </div>
        <Tabela
          denso
          colunas={[
            ...(pode('analises:aprovar') ? [{
              chave: 'sel', titulo: '', largura: '2.5rem',
              render: (e: Ensaio) => {
                const elegivel = aprovaveis.some((x) => x.id === e.id);
                const proprio = e.analistaId === usuario.id && (e.status === 'lido' || e.status === 'revisado');
                return proprio ? (
                  <Lock className="h-3.5 w-3.5 text-muted-foreground/50" aria-label="Você leu este ensaio" />
                ) : (
                  <Checkbox
                    disabled={!elegivel}
                    checked={marcados.includes(e.id)}
                    onCheckedChange={(v) => setMarcados((m) => (v ? [...m, e.id] : m.filter((x) => x !== e.id)))}
                    aria-label="Selecionar ensaio"
                  />
                );
              },
            }] : []),
            {
              chave: 'protocolo', titulo: 'Protocolo',
              valor: (e) => amostraPorId.get(e.amostraId)?.protocolo ?? '',
              render: (e) => <span className="num text-xs font-medium">{amostraPorId.get(e.amostraId)?.protocolo}</span>,
            },
            {
              chave: 'cliente', titulo: 'Cliente', secundaria: true,
              render: (e) => {
                const a = amostraPorId.get(e.amostraId);
                return <span className="truncate text-xs text-muted-foreground">{a && clientePorId.get(a.clienteId)?.nomeFantasia}</span>;
              },
            },
            {
              chave: 'parametro', titulo: 'Determinação',
              valor: (e) => parametroPorId.get(e.parametroId)?.nome ?? '',
              render: (e) => {
                const p = parametroPorId.get(e.parametroId);
                return (
                  <span className="flex items-center gap-2">
                    <span className="truncate text-xs">{p?.nome}</span>
                    {p?.ehPh && <Pilula tom="primario" className="shrink-0 px-1.5 py-0 text-[0.56rem]">pH</Pilula>}
                  </span>
                );
              },
            },
            {
              chave: 'resultado', titulo: 'Resultado', alinhamento: 'direita', valor: (e) => e.valor ?? -1,
              render: (e) => {
                const p = parametroPorId.get(e.parametroId);
                if (e.valor === undefined) return <span className="num text-xs text-muted-foreground">—</span>;
                return p?.ehPh
                  ? <ChipPh valor={e.valor} extrator={p.extrator ?? 'H2O'} tamanho="sm" />
                  : <span className="num text-xs">{numero(e.valor, p?.casasDecimais ?? 2)} <span className="text-muted-foreground">{p?.unidade}</span></span>;
              },
            },
            {
              chave: 'conferencia', titulo: 'Conferência',
              valor: (e) => alertasDoEnsaio(e).length,
              render: (e) => <SeloConferencia alertas={alertasDoEnsaio(e)} />,
            },
            {
              chave: 'analista', titulo: 'Analista', secundaria: true,
              render: (e) => <span className="text-xs text-muted-foreground">{e.analistaId ? usuarioPorId.get(e.analistaId)?.nome.split(' ')[0] : '—'}</span>,
            },
            {
              chave: 'quando', titulo: 'Leitura', alinhamento: 'direita', secundaria: true, valor: (e) => e.dataLeitura ?? '',
              render: (e) => <span className="text-xs text-muted-foreground">{e.dataLeitura ? tempoRelativo(e.dataLeitura) : '—'}</span>,
            },
            {
              chave: 'status', titulo: 'Status', alinhamento: 'direita', valor: (e) => e.status,
              render: (e) => <Pilula tom={TOM[e.status]} className="px-1.5 py-0 text-[0.62rem]">{e.status}</Pilula>,
            },
            ...(pode('analises:aprovar') ? [{
              chave: 'acoes', titulo: '', alinhamento: 'direita' as const,
              render: (e: Ensaio) => {
                if (e.status !== 'lido' && e.status !== 'revisado') return null;
                const v = podeAprovarEnsaio(papel, usuario, e.analistaId);
                return (
                  <span className="flex justify-end gap-1">
                    <Button
                      size="sm" variant="ghost" className="h-6 w-6 p-0"
                      disabled={!v.permitido}
                      title={v.motivo ?? 'Aprovar'}
                      onClick={(ev) => {
                        ev.stopPropagation();
                        if (!v.permitido) { toast.error('Aprovação bloqueada', { description: v.motivo }); return; }
                        aprovarEnsaio(e.id);
                        avisarAprovacao([e.id]);
                      }}
                    >
                      <CheckCheck className="h-3.5 w-3.5" />
                    </Button>
                    <Button
                      size="sm" variant="ghost" className="h-6 w-6 p-0" title="Devolver para repetição"
                      onClick={(ev) => {
                        ev.stopPropagation();
                        repetirEnsaio(e.id, 'Repetição solicitada na revisão técnica');
                        toast.info('Ensaio devolvido à bancada.');
                      }}
                    >
                      <RotateCcw className="h-3.5 w-3.5" />
                    </Button>
                  </span>
                );
              },
            }] : []),
          ]}
          dados={listados}
          chaveDe={(e) => e.id}
          vazio={<Vazio icone={FlaskConical} titulo="Nenhum ensaio nesta visão" descricao="Troque o filtro de status ou o parâmetro." />}
        />
      </Secao>
    </>
  );
}
