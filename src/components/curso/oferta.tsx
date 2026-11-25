import { createContext, useContext } from "react";
import { OFERTAS, type Oferta } from "@/config/curso";

export const OfertaContext = createContext<Oferta>(OFERTAS.padrao);

/** Condição de preço da página atual (normal ou especial). */
export const useOferta = () => useContext(OfertaContext);
