/* ============================================================
   BANCADA — cadastro rápido de cliente no balcão
   ------------------------------------------------------------
   Cliente novo chega com a primeira amostra. Em vez de mandar a
   recepção para outra tela (e perder o protocolo pela metade),
   o essencial para o laudo é cadastrado aqui e o cliente já sai
   escolhido no pedido. O resto do cadastro fica em Clientes.
   ============================================================ */

import { useEffect, useState } from 'react';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import { Dialog, DialogContent, DialogDescription, DialogFooter, DialogHeader, DialogTitle } from '@/components/ui/dialog';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';

import { useAcoes, useBancada } from '../../data/store';
import { novoId } from '../../components/editor';
import { documentoRepetido, proximoCodigoCliente, soDigitos } from '../../lib/clientes';
import type { Cliente } from '../../types';

const VAZIO = { nome: '', nomeFantasia: '', documento: '', municipio: '', uf: '', email: '', telefone: '' };

export function ClienteRapido({
  aberto, nomeInicial, aoFechar, aoCriar,
}: {
  aberto: boolean;
  nomeInicial: string;
  aoFechar: () => void;
  aoCriar: (id: string) => void;
}) {
  const { estado } = useBancada();
  const { salvarCliente } = useAcoes();
  const [form, setForm] = useState(VAZIO);
  const [tentou, setTentou] = useState(false);

  useEffect(() => {
    if (aberto) { setForm({ ...VAZIO, nome: nomeInicial.trim() }); setTentou(false); }
  }, [aberto, nomeInicial]);

  const mudar = (campo: keyof typeof VAZIO, valor: string) => setForm((f) => ({ ...f, [campo]: valor }));

  const repetido = documentoRepetido(estado.clientes, form.documento);
  const erro = !form.nome.trim() ? 'A razão social vai impressa no laudo.'
    : !soDigitos(form.documento) ? 'O CNPJ ou CPF vai impresso no laudo.'
    : !form.municipio.trim() || !form.uf.trim() ? 'Informe município e UF.'
    : repetido ? `Este documento já está em ${repetido.nome}${repetido.ativo ? '' : ' (inativo — reative em Clientes)'}.`
    : undefined;

  const salvar = () => {
    setTentou(true);
    if (erro) return;
    const cliente: Cliente = {
      id: novoId('cli'),
      codigo: proximoCodigoCliente(estado.clientes),
      nome: form.nome.trim(),
      nomeFantasia: form.nomeFantasia.trim() || undefined,
      tipo: soDigitos(form.documento).length === 11 ? 'PF' : 'PJ',
      documento: form.documento.trim(),
      email: form.email.trim(),
      telefone: form.telefone.trim(),
      municipio: form.municipio.trim(),
      uf: form.uf.trim().toUpperCase(),
      cep: '', logradouro: '',
      segmento: estado.tiposCliente.find((t) => t.ativo)?.nome ?? '',
      tabelaPrecoId: estado.tabelasPreco[0]?.id ?? '',
      limiteCredito: 0, condicaoPagamento: '28 DDL',
      ativo: true,
      criadoEm: new Date().toISOString(),
    };
    salvarCliente(cliente);
    toast.success('Cliente cadastrado', { description: `${cliente.codigo} · ${cliente.nome}. Já está escolhido no pedido.` });
    aoCriar(cliente.id);
  };

  const campo = (chave: keyof typeof VAZIO, rotulo: string, extra?: { obrigatorio?: boolean; classe?: string; placeholder?: string }) => (
    <div className={extra?.classe}>
      <Label htmlFor={`cr-${chave}`} className="label-micro mb-1.5 block">
        {rotulo}{extra?.obrigatorio && <span className="text-destructive"> *</span>}
      </Label>
      <Input
        id={`cr-${chave}`} value={form[chave]} placeholder={extra?.placeholder}
        onChange={(e) => mudar(chave, e.target.value)} className="h-9"
      />
    </div>
  );

  return (
    <Dialog open={aberto} onOpenChange={(a) => { if (!a) aoFechar(); }}>
      <DialogContent className="sm:max-w-lg">
        <DialogHeader>
          <DialogTitle>Cadastrar cliente</DialogTitle>
          <DialogDescription>
            O essencial para o laudo. Endereço, segmento e tabela de preços se completam depois em Clientes.
          </DialogDescription>
        </DialogHeader>
        <div className="grid gap-3 sm:grid-cols-2">
          {campo('nome', 'Razão social', { obrigatorio: true, classe: 'sm:col-span-2' })}
          {campo('nomeFantasia', 'Nome fantasia')}
          {campo('documento', 'CNPJ / CPF', { obrigatorio: true })}
          {campo('municipio', 'Município', { obrigatorio: true })}
          {campo('uf', 'UF', { obrigatorio: true, placeholder: 'MG' })}
          {campo('email', 'E-mail')}
          {campo('telefone', 'Telefone')}
        </div>
        {tentou && erro && (
          <p role="alert" className="rounded-[var(--radius-sm)] bg-destructive/10 px-3 py-2 text-xs text-destructive">{erro}</p>
        )}
        <DialogFooter className="gap-2">
          <Button variant="ghost" onClick={aoFechar}>Cancelar</Button>
          <Button onClick={salvar}>Cadastrar e usar no pedido</Button>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}
