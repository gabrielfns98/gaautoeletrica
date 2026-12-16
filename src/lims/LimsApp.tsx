/* ============================================================
   BANCADA — rotas do sistema de gestão laboratorial
   Montado em /lab dentro da aplicação existente.
   ============================================================ */

import { Navigate, Route, Routes } from 'react-router-dom';
import { ShieldOff } from 'lucide-react';
import type { ReactElement } from 'react';

import { Toaster } from '@/components/ui/sonner';

import { BancadaProvider, useBancada } from './data/store';
import Shell from './components/Shell';
import { Secao, Vazio } from './components/primitivos';
import type { Modulo } from './types';

import Painel from './pages/Painel';
import Recepcao from './pages/Recepcao';
import Importacao from './pages/Importacao';
import Etiquetas from './pages/Etiquetas';
import Amostras from './pages/Amostras';
import EstacaoAquisicao from './pages/ph';
import Resultados from './pages/Resultados';
import Ensaios from './pages/Ensaios';
import Qualidade from './pages/Qualidade';
import Laudos from './pages/Laudos';
import Arquivo from './pages/Arquivo';
import Crm from './pages/Crm';
import Financeiro from './pages/Financeiro';
import Fiscal from './pages/Fiscal';
import Estoque from './pages/Estoque';
import Equipamentos from './pages/Equipamentos';
import Usuarios from './pages/Usuarios';
import Auditoria from './pages/Auditoria';
import Cadastros from './pages/cadastros';
import Configuracoes from './pages/Configuracoes';
import Duvidas from './pages/Duvidas';
import { rota } from './base';
import { adiado } from './escopo';

/** Bloqueia a rota quando o papel do usuário não enxerga o módulo. */
function Protegido({ modulo, children }: { modulo: Modulo; children: ReactElement }) {
  const { podeVerModulo, papel } = useBancada();
  if (podeVerModulo(modulo)) return children;
  return (
    <Secao>
      <Vazio
        icone={ShieldOff}
        titulo="Módulo indisponível para o seu papel"
        descricao={`O papel “${papel?.nome ?? '—'}” não tem permissão de visualização neste módulo. Troque de operador pelo menu do topo ou peça acesso ao administrador.`}
      />
    </Secao>
  );
}

export default function LimsApp() {
  return (
    <Routes>
      {/* Pública: é o link que a DSM manda ao laboratório. Abre sem
          login e sem carregar a demonstração. */}
      <Route path="duvidas" element={<Duvidas />} />
      <Route path="*" element={<Sistema />} />
    </Routes>
  );
}

function Sistema() {
  return (
    <BancadaProvider>
      <Routes>
        <Route element={<Shell />}>
          <Route index element={<Protegido modulo="dashboard"><Painel /></Protegido>} />
          <Route path="recepcao" element={<Protegido modulo="recepcao"><Recepcao /></Protegido>} />
          <Route path="importacao" element={<Protegido modulo="amostras"><Importacao /></Protegido>} />
          <Route path="etiquetas" element={<Protegido modulo="amostras"><Etiquetas /></Protegido>} />
          <Route path="amostras" element={<Protegido modulo="amostras"><Amostras /></Protegido>} />
          {/* A Bancada saiu do menu a pedido do laboratório: a leitura
              de pH é lançada em Resultados. Quem tinha o endereço em
              favorito (ou o antigo /ph) cai lá. */}
          <Route
            path="bancada"
            element={adiado('ph')
              ? <Navigate to={rota('/resultados')} replace />
              : <Protegido modulo="ph"><EstacaoAquisicao /></Protegido>}
          />
          <Route
            path="ph"
            element={<Navigate to={rota(adiado('ph') ? '/resultados' : '/bancada')} replace />}
          />
          <Route path="resultados" element={<Protegido modulo="analises"><Resultados /></Protegido>} />
          <Route path="ensaios" element={<Protegido modulo="analises"><Ensaios /></Protegido>} />
          <Route path="qualidade" element={<Protegido modulo="analises"><Qualidade /></Protegido>} />
          <Route path="laudos" element={<Protegido modulo="laudos"><Laudos /></Protegido>} />
          <Route path="arquivo" element={<Protegido modulo="amostras"><Arquivo /></Protegido>} />
          <Route path="crm" element={<Protegido modulo="crm"><Crm /></Protegido>} />
          {/* Adiados não respondem nem por endereço digitado: um link
              guardado do tempo da demonstração cai no painel. */}
          <Route
            path="financeiro"
            element={adiado('financeiro')
              ? <Navigate to={rota()} replace />
              : <Protegido modulo="financeiro"><Financeiro /></Protegido>}
          />
          <Route
            path="fiscal"
            element={adiado('fiscal')
              ? <Navigate to={rota()} replace />
              : <Protegido modulo="fiscal"><Fiscal /></Protegido>}
          />
          <Route path="estoque" element={<Protegido modulo="estoque"><Estoque /></Protegido>} />
          <Route path="equipamentos" element={<Protegido modulo="equipamentos"><Equipamentos /></Protegido>} />
          <Route path="usuarios" element={<Protegido modulo="usuarios"><Usuarios /></Protegido>} />
          <Route path="auditoria" element={<Protegido modulo="auditoria"><Auditoria /></Protegido>} />
          <Route path="cadastros" element={<Protegido modulo="configuracoes"><Cadastros /></Protegido>} />
          <Route path="configuracoes" element={<Protegido modulo="configuracoes"><Configuracoes /></Protegido>} />
          <Route path="*" element={<Navigate to={rota()} replace />} />
        </Route>
      </Routes>
      <AvisosDoSistema />
    </BancadaProvider>
  );
}

/* Os avisos seguem o tema da Bancada, não o do sistema operacional. */
function AvisosDoSistema() {
  const { tema } = useBancada();
  return <Toaster position="bottom-right" richColors closeButton theme={tema} />;
}
