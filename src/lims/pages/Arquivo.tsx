/* ============================================================
   SAFRA LIMS — arquivo de amostras

   Depois da análise a amostra vai para o arquivo com a etiqueta e
   fica guardada como contraprova. O laboratório acompanha o arquivo
   em ordem cronológica: a caixa que entrou primeiro é a primeira a
   vencer, e o descarte é registrado por caixa.

   A regra (caixa por matriz e dia, prazo de guarda por matriz) está
   em lib/arquivo.ts; aqui só se mostra e se registra o descarte.
   ============================================================ */

import { Fragment, useMemo, useState } from 'react';
import {
  Archive, ChevronDown, ChevronRight, Clock, PackageCheck, ScanBarcode, Trash2, TriangleAlert,
} from 'lucide-react';
import { toast } from 'sonner';

import { cn } from '@/lib/utils';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import {
  AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription,
  AlertDialogFooter, AlertDialogHeader, AlertDialogTitle,
} from '@/components/ui/alert-dialog';

import { useAcoes, useBancada, useIndices } from '../data/store';
import { AVISO_DIAS, montarArquivo, prazoGuarda } from '../lib/arquivo';
import type { CaixaArquivo, SituacaoArquivo } from '../lib/arquivo';
import { data as fData } from '../lib/format';
import { CabecalhoPagina, Indicador, Pilula, Secao, Segmentos, Vazio } from '../components/primitivos';
import type { TomStatus } from '../components/primitivos';

type Filtro = 'arquivo' | 'descartar' | 'descartadas' | 'todas';

const TOM: Record<SituacaoArquivo, TomStatus> = {
  guardada: 'sucesso', vencendo: 'alerta', vencida: 'erro', descartada: 'neutro',
};

const ROTULO_STATUS: Record<string, string> = {
  recebida: 'recebida na recepção', preparo: 'em preparo', 'em-analise': 'em análise',
  'aguardando-revisao': 'aguardando revisão', liberada: 'liberada', cancelada: 'cancelada',
};

const plural = (n: number, um: string, varios: string) => `${n} ${n === 1 ? um : varios}`;

function rotuloSituacao(c: CaixaArquivo): string {
  switch (c.situacao) {
    case 'descartada': return `Descartada em ${fData(c.descartadaEm)}`;
    case 'vencida': return c.diasParaDescarte === 0 ? 'Vence hoje' : `Vencida há ${plural(-c.diasParaDescarte, 'dia', 'dias')}`;
    case 'vencendo': return `Vence em ${plural(c.diasParaDescarte, 'dia', 'dias')}`;
    default: return 'Guardada';
  }
}

export default function Arquivo() {
  const { estado, pode } = useBancada();
  const { descartarAmostras } = useAcoes();
  const { clientePorId, grupoPorId } = useIndices();

  const [filtro, setFiltro] = useState<Filtro>('arquivo');
  const [abertas, setAbertas] = useState<Set<string>>(new Set());
  const [busca, setBusca] = useState('');
  const [confirmar, setConfirmar] = useState<CaixaArquivo | null>(null);

  const podeDescartar = pode('amostras:editar');

  // Laudo de cada amostra: o número aparece na caixa, e a emissão
  // serve de data de entrada para o registro anterior ao arquivo.
  const laudoPorAmostra = useMemo(() => {
    const mapa = new Map<string, { numero: string; emitidoEm?: string }>();
    for (const l of estado.laudos) {
      if (l.status === 'cancelado') continue;
      for (const id of l.amostraIds) mapa.set(id, { numero: l.numero, emitidoEm: l.emitidoEm });
    }
    return mapa;
  }, [estado.laudos]);

  const caixas = useMemo(() => {
    const emissao = new Map<string, string>();
    for (const [id, l] of laudoPorAmostra) if (l.emitidoEm) emissao.set(id, l.emitidoEm);
    return montarArquivo(
      estado.amostras,
      (g) => grupoPorId.get(g)?.abreviacao ?? g.slice(0, 3).toUpperCase(),
      new Date(),
      emissao,
    );
  }, [estado.amostras, grupoPorId, laudoPorAmostra]);

  /* ---------------- indicadores ---------------- */

  const numeros = useMemo(() => {
    const desde = Date.now() - 30 * 86_400_000;
    let noArquivo = 0; let vencendo = 0; let vencidas = 0; let descartadas30 = 0; let caixasAtivas = 0;
    for (const c of caixas) {
      const guardadas = c.amostras.filter((x) => !x.amostra.descartadaEm).length;
      if (guardadas > 0) caixasAtivas++;
      noArquivo += guardadas;
      if (c.situacao === 'vencendo') vencendo += guardadas;
      if (c.situacao === 'vencida') vencidas += guardadas;
      descartadas30 += c.amostras.filter((x) => x.amostra.descartadaEm && Date.parse(x.amostra.descartadaEm) >= desde).length;
    }
    return { noArquivo, vencendo, vencidas, descartadas30, caixasAtivas };
  }, [caixas]);

  const contagem = useMemo(() => ({
    arquivo: caixas.filter((c) => c.situacao !== 'descartada').length,
    descartar: caixas.filter((c) => c.situacao === 'vencida').length,
    descartadas: caixas.filter((c) => c.situacao === 'descartada').length,
    todas: caixas.length,
  }), [caixas]);

  const visiveis = useMemo(() => caixas.filter((c) => {
    if (filtro === 'arquivo') return c.situacao !== 'descartada';
    if (filtro === 'descartar') return c.situacao === 'vencida';
    if (filtro === 'descartadas') return c.situacao === 'descartada';
    return true;
  }), [caixas, filtro]);

  /* ---------------- localizar pela etiqueta ---------------- */

  const achado = useMemo(() => {
    const digitos = busca.replace(/\D/g, '');
    if (digitos.length < 4) return null;
    const amostra = estado.amostras.find((a) => a.protocolo.replace(/\D/g, '') === digitos)
      ?? estado.amostras.find((a) => a.protocolo.replace(/\D/g, '').endsWith(digitos));
    if (!amostra) return { amostra: undefined, caixa: undefined };
    const caixa = caixas.find((c) => c.amostras.some((x) => x.amostra.id === amostra.id));
    return { amostra, caixa };
  }, [busca, estado.amostras, caixas]);

  const alternar = (codigo: string) => setAbertas((atual) => {
    const nova = new Set(atual);
    if (nova.has(codigo)) nova.delete(codigo); else nova.add(codigo);
    return nova;
  });

  const irPara = (caixa: CaixaArquivo) => {
    setFiltro('todas');
    setAbertas((atual) => new Set(atual).add(caixa.codigo));
    // Espera a lista trocar de filtro antes de rolar até a caixa.
    window.setTimeout(() => {
      document.getElementById(`caixa-${caixa.codigo}`)?.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }, 60);
  };

  const descartar = (caixa: CaixaArquivo) => {
    const ids = caixa.amostras.filter((x) => !x.amostra.descartadaEm).map((x) => x.amostra.id);
    descartarAmostras(ids, caixa.codigo);
    toast.success(`Caixa ${caixa.codigo} descartada`, {
      description: `${plural(ids.length, 'amostra saiu', 'amostras saíram')} do arquivo. O registro fica no histórico com a data do descarte.`,
    });
    setConfirmar(null);
  };

  return (
    <>
      <CabecalhoPagina
        eyebrow="Operação"
        titulo="Arquivo de amostras"
        descricao="Depois da análise a amostra vai para o arquivo com a etiqueta e fica guardada como contraprova. As caixas são acompanhadas em ordem cronológica até o descarte."
      />

      <div className="mb-5 grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <Indicador
          rotulo="No arquivo"
          valor={numeros.noArquivo.toLocaleString('pt-BR')}
          detalhe={`${plural(numeros.caixasAtivas, 'caixa', 'caixas')} em ordem de entrada`}
          icone={Archive}
          destaque
        />
        <Indicador
          rotulo={`Vencem em ${AVISO_DIAS} dias`}
          valor={numeros.vencendo.toLocaleString('pt-BR')}
          detalhe="amostras perto do fim da guarda"
          icone={Clock}
        />
        <Indicador
          rotulo="Aguardando descarte"
          valor={numeros.vencidas.toLocaleString('pt-BR')}
          detalhe={numeros.vencidas > 0 ? 'prazo de guarda vencido' : 'nada vencido'}
          icone={TriangleAlert}
        />
        <Indicador
          rotulo="Descartadas em 30 dias"
          valor={numeros.descartadas30.toLocaleString('pt-BR')}
          detalhe="com data registrada"
          icone={PackageCheck}
        />
      </div>

      {/* ---------------- Localizar ---------------- */}
      <Secao className="mb-5">
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center">
          <div className="lg:w-80">
            <label htmlFor="arq-busca" className="label-micro mb-2 block">Localizar amostra</label>
            <div className="relative">
              <ScanBarcode className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted-foreground" />
              <Input
                id="arq-busca"
                value={busca}
                onChange={(e) => setBusca(e.target.value)}
                placeholder="bipe a etiqueta ou digite o número"
                className="num h-10 pl-9"
              />
            </div>
          </div>

          <div className="min-w-0 flex-1 text-sm">
            {!achado ? (
              <p className="text-xs text-muted-foreground">
                O cliente contestou um laudo? Bipe a etiqueta e o sistema diz em que caixa a amostra está — ou quando saiu.
              </p>
            ) : !achado.amostra ? (
              <p className="text-xs text-muted-foreground">Nenhuma amostra com esse número.</p>
            ) : !achado.caixa ? (
              <p>
                <span className="num font-semibold">{achado.amostra.protocolo}</span>
                <span className="text-muted-foreground">
                  {' '}· ainda não foi para o arquivo — está {ROTULO_STATUS[achado.amostra.status] ?? achado.amostra.status}.
                </span>
              </p>
            ) : (
              <div className="flex flex-wrap items-center gap-x-3 gap-y-2">
                <span className="num font-semibold">{achado.amostra.protocolo}</span>
                <span className="text-muted-foreground">
                  caixa <button type="button" onClick={() => irPara(achado.caixa!)} className="num font-semibold text-primary underline-offset-2 hover:underline">{achado.caixa.codigo}</button>
                  {' '}· entrou em {fData(achado.caixa.dia + 'T12:00:00')}
                  {achado.amostra.descartadaEm
                    ? ` · descartada em ${fData(achado.amostra.descartadaEm)}`
                    : ` · guarda até ${fData(achado.caixa.descarteEm)}`}
                </span>
                <Pilula tom={achado.amostra.descartadaEm ? 'neutro' : TOM[achado.caixa.situacao]}>
                  {achado.amostra.descartadaEm ? 'Descartada' : rotuloSituacao(achado.caixa)}
                </Pilula>
              </div>
            )}
          </div>
        </div>
      </Secao>

      {/* ---------------- Caixas ---------------- */}
      <Secao
        titulo="Caixas em ordem cronológica"
        descricao={`Uma caixa por matriz e dia de entrada. Guarda: solo ${prazoGuarda('solo')} dias, foliar e perecíveis ${prazoGuarda('foliar')}, fertilizantes e corretivos ${prazoGuarda('fertilizantes')}.`}
        acoes={(
          <Segmentos
            valor={filtro}
            aoMudar={setFiltro}
            opcoes={[
              { valor: 'arquivo', rotulo: 'No arquivo', contagem: contagem.arquivo },
              { valor: 'descartar', rotulo: 'A descartar', contagem: contagem.descartar },
              { valor: 'descartadas', rotulo: 'Descartadas', contagem: contagem.descartadas },
              { valor: 'todas', rotulo: 'Todas', contagem: contagem.todas },
            ]}
          />
        )}
        semPadding
      >
        {visiveis.length === 0 ? (
          <Vazio
            icone={Archive}
            titulo={filtro === 'descartar' ? 'Nenhuma caixa vencida' : 'Nenhuma caixa aqui'}
            descricao={filtro === 'descartar'
              ? 'Tudo o que está no arquivo ainda está dentro do prazo de guarda.'
              : 'A amostra entra no arquivo quando é liberada, depois da aprovação dos ensaios.'}
          />
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full border-collapse text-sm">
              <thead>
                <tr className="border-b border-[hsl(var(--line-soft))]">
                  {['Caixa', 'Entrada', 'Análise', 'Amostras', 'Faixa', 'Descarte a partir de', 'Situação', '']
                    .map((t, i) => (
                      <th key={i} className={cn('label-micro whitespace-nowrap px-4 py-2.5 text-left font-medium',
                        i === 3 && 'text-right')}>{t}</th>
                    ))}
                </tr>
              </thead>
              <tbody>
                {visiveis.map((c) => {
                  const aberta = abertas.has(c.codigo);
                  const guardadas = c.amostras.filter((x) => !x.amostra.descartadaEm).length;
                  const primeira = c.amostras[0]?.amostra.protocolo;
                  const ultima = c.amostras[c.amostras.length - 1]?.amostra.protocolo;
                  return (
                    <Fragment key={c.codigo}>
                      <tr
                        id={`caixa-${c.codigo}`}
                        onClick={() => alternar(c.codigo)}
                        className={cn(
                          'cursor-pointer border-b border-[hsl(var(--line-soft))] transition-colors hover:bg-[hsl(var(--surface-sunken))]',
                          aberta && 'bg-[hsl(var(--surface-sunken))]',
                        )}
                      >
                        <td className="whitespace-nowrap px-4 py-2.5">
                          <span className="inline-flex items-center gap-1.5">
                            {aberta
                              ? <ChevronDown className="h-3.5 w-3.5 text-muted-foreground" />
                              : <ChevronRight className="h-3.5 w-3.5 text-muted-foreground" />}
                            <span className="num text-xs font-semibold">{c.codigo}</span>
                          </span>
                        </td>
                        <td className="num whitespace-nowrap px-4 py-2.5 text-xs">{fData(c.dia + 'T12:00:00')}</td>
                        <td className="px-4 py-2.5 text-xs text-muted-foreground">{grupoPorId.get(c.grupoId)?.nome ?? c.grupoId}</td>
                        <td className="num px-4 py-2.5 text-right text-xs">
                          {c.situacao === 'descartada' || guardadas === c.amostras.length
                            ? c.amostras.length
                            : `${guardadas} de ${c.amostras.length}`}
                        </td>
                        <td className="num whitespace-nowrap px-4 py-2.5 text-xs text-muted-foreground">
                          {primeira}{ultima && ultima !== primeira ? ` – ${ultima.slice(-6)}` : ''}
                        </td>
                        <td className="num whitespace-nowrap px-4 py-2.5 text-xs">
                          {fData(c.descarteEm)}
                          <span className="ml-1.5 text-muted-foreground">({c.guardaDias} d)</span>
                        </td>
                        <td className="whitespace-nowrap px-4 py-2.5">
                          <Pilula tom={TOM[c.situacao]} pontinho className="text-[0.7rem]">{rotuloSituacao(c)}</Pilula>
                        </td>
                        <td className="whitespace-nowrap px-4 py-2 text-right">
                          {c.situacao === 'vencida' && podeDescartar && (
                            <Button
                              size="sm"
                              variant="outline"
                              className="h-8 gap-1.5 text-xs"
                              onClick={(e) => { e.stopPropagation(); setConfirmar(c); }}
                            >
                              <Trash2 className="h-3.5 w-3.5" /> Registrar descarte
                            </Button>
                          )}
                        </td>
                      </tr>
                      {aberta && (
                        <tr className="border-b border-[hsl(var(--line-soft))] bg-[hsl(var(--surface-sunken))]">
                          <td colSpan={8} className="px-4 pb-4 pt-1">
                            <div className="overflow-hidden rounded-[var(--radius)] border border-[hsl(var(--line-soft))] bg-[hsl(var(--card))]">
                              <table className="w-full border-collapse text-xs">
                                <thead>
                                  <tr className="border-b border-[hsl(var(--line-soft))]">
                                    {['Amostra', 'Cliente', 'Identificação', 'Laudo', 'Entrou em', 'Saiu em'].map((t) => (
                                      <th key={t} className="label-micro px-3 py-2 text-left font-medium">{t}</th>
                                    ))}
                                  </tr>
                                </thead>
                                <tbody>
                                  {c.amostras.map(({ amostra: a, entrada }) => (
                                    <tr key={a.id} className={cn('border-b border-[hsl(var(--line-soft))] last:border-0', a.descartadaEm && 'text-muted-foreground')}>
                                      <td className="num px-3 py-1.5 font-medium">{a.protocolo}</td>
                                      <td className="max-w-[14rem] truncate px-3 py-1.5">{clientePorId.get(a.clienteId)?.nome ?? '—'}</td>
                                      <td className="max-w-[12rem] truncate px-3 py-1.5 text-muted-foreground">{a.identificacaoCampo}</td>
                                      <td className="num px-3 py-1.5">{laudoPorAmostra.get(a.id)?.numero ?? '—'}</td>
                                      <td className="num px-3 py-1.5">{fData(entrada)}</td>
                                      <td className="num px-3 py-1.5">{a.descartadaEm ? fData(a.descartadaEm) : '—'}</td>
                                    </tr>
                                  ))}
                                </tbody>
                              </table>
                            </div>
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  );
                })}
              </tbody>
            </table>
          </div>
        )}
      </Secao>

      <AlertDialog open={Boolean(confirmar)} onOpenChange={(a) => { if (!a) setConfirmar(null); }}>
        <AlertDialogContent>
          <AlertDialogHeader>
            <AlertDialogTitle>Registrar o descarte da caixa {confirmar?.codigo}?</AlertDialogTitle>
            <AlertDialogDescription>
              {confirmar && (
                <>
                  {plural(confirmar.amostras.filter((x) => !x.amostra.descartadaEm).length, 'amostra sai', 'amostras saem')} do
                  arquivo. O prazo de guarda de {confirmar.guardaDias} dias venceu em {fData(confirmar.descarteEm)}.
                  O registro de cada amostra continua no histórico, com a data do descarte.
                </>
              )}
            </AlertDialogDescription>
          </AlertDialogHeader>
          <AlertDialogFooter>
            <AlertDialogCancel>Cancelar</AlertDialogCancel>
            <AlertDialogAction onClick={() => { if (confirmar) descartar(confirmar); }}>
              Registrar descarte
            </AlertDialogAction>
          </AlertDialogFooter>
        </AlertDialogContent>
      </AlertDialog>
    </>
  );
}
