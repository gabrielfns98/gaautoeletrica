import { BrowserRouter, Navigate, Route, Routes } from "react-router-dom";
import { Toaster } from "@/components/ui/sonner";
import CursoNatal from "./pages/CursoNatal";
import { OFERTAS } from "./config/curso";

/** Site independente do curso (build com `--mode curso`): só a página do treinamento. */
const CursoApp = () => (
  <BrowserRouter>
    <Toaster />
    <Routes>
      <Route path="/" element={<CursoNatal oferta={OFERTAS.padrao} />} />
      {/* Link de condição especial (só Pix), enviado pela oficina para pessoas específicas. */}
      <Route path="/especial" element={<CursoNatal key="especial" oferta={OFERTAS.especial} />} />
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  </BrowserRouter>
);

export default CursoApp;
