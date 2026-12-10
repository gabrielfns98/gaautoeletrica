/* ============================================================
   SAFRA LIMS — protocolo do pedido (comprovante de balcão)

   O cliente chega ao balcão, deixa a amostra e sai com um papel: o
   número do pedido, as amostras numeradas e o que ele pediu, com o
   valor. É o que o laboratório chama de venda, e é com esse número
   que ele volta para perguntar pelo laudo.

   Abre logo depois de protocolar e de novo clicando no pedido na
   lista da recepção, para reimprimir. Sai em papel branco, como o
   laudo: as regras de impressão estão em bancada.css (.folha-protocolo).
   ============================================================ */

import { useMemo } from 'react';
import { Printer } from 'lucide-react';

import { Button } from '@/components/ui/button';
import {
  Dialog, DialogContent, DialogDescription, DialogHeader, DialogTitle,
} from '@/components/ui/dialog';

import { useBancada } from '../../data/store';
import { data as fData, dataHora, moeda } from '../../lib/format';
import { NOME_SISTEMA } from '../../marca';

const ROTULO_PRIORIDADE: Record<string, string> = {
  normal: 'Normal', urgente: 'Urgente', emergencial: 'Emergencial',
};

export function ComprovantePedido({ loteId, aoFechar }: { loteId: string | null; aoFechar: () => void }) {
  const { estado, unidade } = useBancada();

  const dados = useMemo(() => {
    const lote = estado.lotesRecepcao.find((l) => l.id === loteId);
    if (!lote) return null;
    const cliente = estado.clientes.find((c) => c.id === lote.clienteId);
    const amostras = estado.amostras
      .filter((a) => a.loteRecepcaoId === lote.id)
      .sort((a, b) => a.protocolo.localeCompare(b.protocolo));
    const ids = new Set(amostras.map((a) => a.id));
    const ensaios = estado.ensaios.filter((e) => ids.has(e.amostraId));
    const tabela = estado.tabelasPreco.find((t) => t.id === cliente?.tabelaPrecoId);
    const desconto = tabela?.desconto ?? 0;

    // Cada ensaio pedido, com quantas amostras o levam e o valor de tabela.
    const porParametro = new Map<string, number>();
    for (const e of ensaios) porParametro.set(e.parametroId, (porParametro.get(e.parametroId) ?? 0) + 1);
    const itens = [...porParametro.entries()].map(([parametroId, qtd]) => {
      const p = estado.parametros.find((x) => x.id === parametroId);
      return { codigo: p?.codigo ?? '', nome: p?.nome ?? parametroId, metodo: p?.metodo ?? '', qtd, unitario: p?.preco ?? 0 };
    }).sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR'));
    const bruto = itens.reduce((s, i) => s + i.unitario * i.qtd, 0);
    const grupo = estado.grupos.find((g) => g.id === amostras[0]?.grupoId);
    const recebedor = estado.usuarios.find((u) => u.id === lote.recebidoPorId);
    return { lote, cliente, amostras, itens, bruto, desconto, total: bruto * (1 - desconto / 100), grupo, recebedor, tabela };
  }, [estado, loteId]);

  const imprimir = () => {
    if (!dados) return;
    // O nome do PDF salvo é o título da página: o número do pedido.
    const titulo = document.title;
    document.title = `Protocolo ${dados.lote.numero}`;
    window.print();
    document.title = titulo;
  };

  return (
    <Dialog open={Boolean(loteId)} onOpenChange={(a) => { if (!a) aoFechar(); }}>
      <DialogContent className="max-h-[92vh] overflow-y-auto sm:max-w-3xl">
        <DialogHeader className="sem-impressao">
          <DialogTitle>Protocolo do pedido</DialogTitle>
          <DialogDescription>
            Entregue ao cliente no balcão: o número do pedido é o que ele usa para acompanhar as amostras e o laudo.
          </DialogDescription>
        </DialogHeader>

        {dados && (
          <>
            <div className="sem-impressao flex justify-end">
              <Button onClick={imprimir} className="gap-2">
                <Printer className="h-4 w-4" /> Imprimir protocolo
              </Button>
            </div>

            <article className="folha-protocolo rounded-[var(--radius)] border border-[hsl(var(--border))] bg-white p-8 text-[13px] text-neutral-900">
              <header className="flex items-start justify-between gap-6 border-b border-neutral-300 pb-4">
                <div>
                  <p className="font-marca text-2xl leading-tight">{unidade.nome}</p>
                  <p className="mt-1 text-xs text-neutral-600">
                    CNPJ {unidade.cnpj} · {unidade.municipio}/{unidade.uf}
                  </p>
                  {unidade.acreditacao && <p className="text-xs text-neutral-600">{unidade.acreditacao}</p>}
                </div>
                <div className="text-right">
                  <p className="text-[11px] font-semibold uppercase tracking-[0.12em] text-neutral-500">Protocolo do pedido</p>
                  <p className="num text-2xl font-semibold">{dados.lote.numero}</p>
                  <p className="text-xs text-neutral-600">Recebido em {dataHora(dados.lote.dataRecepcao)}</p>
                </div>
              </header>

              <section className="grid gap-x-8 gap-y-1.5 border-b border-neutral-200 py-4 sm:grid-cols-2">
                <Par rotulo="Cliente" valor={dados.cliente?.nome ?? '—'} />
                <Par rotulo="CNPJ / CPF" valor={dados.cliente?.documento ?? '—'} />
                <Par rotulo="Município" valor={dados.cliente ? `${dados.cliente.municipio}/${dados.cliente.uf}` : '—'} />
                <Par rotulo="Contato" valor={[dados.cliente?.email, dados.cliente?.telefone].filter(Boolean).join(' · ') || '—'} />
                <Par rotulo="Análise" valor={dados.grupo?.nome ?? '—'} />
                <Par rotulo="Prazo de entrega" valor={fData(dados.amostras[0]?.prazoEntrega)} />
              </section>

              <section className="py-4">
                <h3 className="mb-2 text-[11px] font-semibold uppercase tracking-[0.12em] text-neutral-500">
                  Amostras ({dados.amostras.length})
                </h3>
                <table className="w-full border-collapse text-left">
                  <thead>
                    <tr className="border-b border-neutral-300 text-[11px] text-neutral-500">
                      <th className="py-1.5 pr-3 font-semibold">Nº da amostra</th>
                      <th className="py-1.5 pr-3 font-semibold">Identificação do cliente</th>
                      <th className="py-1.5 font-semibold">Prioridade</th>
                    </tr>
                  </thead>
                  <tbody>
                    {dados.amostras.map((a) => (
                      <tr key={a.id} className="border-b border-neutral-100">
                        <td className="num py-1.5 pr-3 font-medium">{a.protocolo}</td>
                        <td className="py-1.5 pr-3">{a.identificacaoCampo}</td>
                        <td className="py-1.5">{ROTULO_PRIORIDADE[a.prioridade] ?? a.prioridade}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </section>

              <section className="py-2">
                <h3 className="mb-2 text-[11px] font-semibold uppercase tracking-[0.12em] text-neutral-500">
                  Análises solicitadas
                </h3>
                <table className="w-full border-collapse text-left">
                  <thead>
                    <tr className="border-b border-neutral-300 text-[11px] text-neutral-500">
                      <th className="py-1.5 pr-3 font-semibold">Ensaio</th>
                      <th className="py-1.5 pr-3 font-semibold">Método</th>
                      <th className="py-1.5 pr-3 text-right font-semibold">Amostras</th>
                      <th className="py-1.5 pr-3 text-right font-semibold">Unitário</th>
                      <th className="py-1.5 text-right font-semibold">Subtotal</th>
                    </tr>
                  </thead>
                  <tbody>
                    {dados.itens.map((i) => (
                      <tr key={i.nome} className="border-b border-neutral-100">
                        <td className="py-1.5 pr-3">{i.nome}</td>
                        <td className="py-1.5 pr-3 text-xs text-neutral-600">{i.metodo}</td>
                        <td className="num py-1.5 pr-3 text-right">{i.qtd}</td>
                        <td className="num py-1.5 pr-3 text-right">{moeda(i.unitario)}</td>
                        <td className="num py-1.5 text-right">{moeda(i.unitario * i.qtd)}</td>
                      </tr>
                    ))}
                  </tbody>
                  <tfoot>
                    {dados.desconto > 0 && (
                      <tr>
                        <td colSpan={4} className="pt-2 pr-3 text-right text-neutral-600">
                          Desconto {dados.tabela?.nome ? `(${dados.tabela.nome})` : ''} {dados.desconto}%
                        </td>
                        <td className="num pt-2 text-right text-neutral-600">− {moeda(dados.bruto - dados.total)}</td>
                      </tr>
                    )}
                    <tr>
                      <td colSpan={4} className="pt-2 pr-3 text-right font-semibold">Valor do pedido</td>
                      <td className="num pt-2 text-right text-base font-semibold">{moeda(dados.total)}</td>
                    </tr>
                  </tfoot>
                </table>
              </section>

              <section className="mt-3 grid gap-x-8 gap-y-1.5 border-t border-neutral-200 pt-4 sm:grid-cols-2">
                <Par rotulo="NF de remessa" valor={dados.lote.notaFiscalRemessa ?? '—'} />
                <Par rotulo="Transporte" valor={dados.lote.transportadora ?? '—'} />
                <Par
                  rotulo="Conferência na entrada"
                  valor={dados.amostras.every((a) => a.conformeNoRecebimento)
                    ? 'Amostras conformes'
                    : `Não conforme: ${dados.amostras.find((a) => !a.conformeNoRecebimento)?.naoConformidade ?? ''}`}
                />
                <Par rotulo="Recebido por" valor={dados.recebedor?.nome ?? '—'} />
                {dados.lote.observacoes && <Par rotulo="Observações" valor={dados.lote.observacoes} />}
              </section>

              <footer className="mt-10 grid grid-cols-2 gap-10 text-center text-xs text-neutral-600">
                <div>
                  <div className="mb-1.5 border-b border-neutral-400 pb-8" />
                  Entregue por (cliente)
                </div>
                <div>
                  <div className="mb-1.5 border-b border-neutral-400 pb-8" />
                  Recebido por — {dados.recebedor?.nome ?? 'laboratório'}
                </div>
              </footer>
              <p className="mt-6 text-center text-[11px] text-neutral-500">
                Guarde este protocolo: com o número do pedido o laboratório localiza suas amostras e o laudo.
                · Emitido pelo {NOME_SISTEMA}
              </p>
            </article>
          </>
        )}
      </DialogContent>
    </Dialog>
  );
}

function Par({ rotulo, valor }: { rotulo: string; valor: string }) {
  return (
    <p className="flex gap-2">
      <span className="w-36 shrink-0 text-xs text-neutral-500">{rotulo}</span>
      <span className="min-w-0 font-medium">{valor}</span>
    </p>
  );
}
