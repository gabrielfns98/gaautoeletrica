/* ============================================================
   BANCADA — recomeçar neste navegador

   O que se faz no sistema sem banco fica guardado no navegador, e
   isso é o que se quer: recarregar a página não apaga o cliente
   cadastrado nem o laudo emitido. O outro lado é que o ensaio da
   véspera também fica. Antes de apresentar, quem vai mostrar o
   sistema precisa de um jeito de voltar à demonstração limpa.
   ============================================================ */

import { useState } from 'react';
import { RotateCcw } from 'lucide-react';
import { toast } from 'sonner';

import { Button } from '@/components/ui/button';
import {
  AlertDialog, AlertDialogAction, AlertDialogCancel, AlertDialogContent, AlertDialogDescription,
  AlertDialogFooter, AlertDialogHeader, AlertDialogTitle,
} from '@/components/ui/alert-dialog';

import { useBancada } from '../data/store';

export function DialogoRecomecar({ aberto, aoMudar }: { aberto: boolean; aoMudar: (a: boolean) => void }) {
  const { demonstracao, recomecar } = useBancada();
  const [trabalhando, setTrabalhando] = useState(false);

  const confirmar = async () => {
    setTrabalhando(true);
    try {
      await recomecar();
      toast.success(demonstracao ? 'Demonstração recomeçada' : 'Sistema zerado', {
        description: demonstracao
          ? 'Dados de demonstração novos, com as datas de hoje.'
          : 'Só o catálogo de referência ficou.',
      });
    } finally {
      setTrabalhando(false);
      aoMudar(false);
    }
  };

  return (
    <AlertDialog open={aberto} onOpenChange={aoMudar}>
      <AlertDialogContent>
        <AlertDialogHeader>
          <AlertDialogTitle>
            {demonstracao ? 'Recomeçar a demonstração?' : 'Apagar o que foi lançado?'}
          </AlertDialogTitle>
          <AlertDialogDescription>
            {demonstracao
              ? 'Tudo o que foi feito neste navegador — clientes, lotes, resultados, laudos — sai, e a demonstração volta como nova, com as datas de hoje. Bom para fazer antes de uma apresentação.'
              : 'O sistema volta a ficar como recém-instalado neste navegador: fica só o catálogo de referência.'}
          </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
          <AlertDialogCancel disabled={trabalhando}>Cancelar</AlertDialogCancel>
          <AlertDialogAction
            disabled={trabalhando}
            onClick={(e) => { e.preventDefault(); void confirmar(); }}
          >
            {demonstracao ? 'Recomeçar' : 'Apagar e recomeçar'}
          </AlertDialogAction>
        </AlertDialogFooter>
      </AlertDialogContent>
    </AlertDialog>
  );
}

export function BotaoRecomecar() {
  const { demonstracao } = useBancada();
  const [aberto, setAberto] = useState(false);
  return (
    <>
      <Button variant="outline" className="gap-2" onClick={() => setAberto(true)}>
        <RotateCcw className="h-4 w-4" />
        {demonstracao ? 'Recomeçar a demonstração' : 'Apagar o que foi lançado'}
      </Button>
      <DialogoRecomecar aberto={aberto} aoMudar={setAberto} />
    </>
  );
}
