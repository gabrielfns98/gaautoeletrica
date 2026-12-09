/* ============================================================
   BANCADA — o estado guardado no navegador

   Sem banco ligado, o sistema roda em memória: recarregar a página
   apagava tudo o que tinha sido feito. Numa apresentação isso é o
   pior que pode acontecer — o cliente cadastrado, o lote protocolado
   e o laudo emitido somem com um F5.

   Aqui o estado inteiro vai para o IndexedDB do navegador e volta
   quando a página abre. IndexedDB e não localStorage: a massa de
   demonstração passa de 5 MB, que é o teto do localStorage, e o
   IndexedDB guarda o objeto como está, sem converter para texto.

   Demonstração e sistema zerado ficam em gavetas separadas. Quem
   ensaia a apresentação na demonstração não suja a configuração
   real do laboratório, e vice-versa.

   Nada disto vale com banco ligado: ali o dado é do servidor.
   ============================================================ */

const BANCO = 'bancada';
const LOJA = 'estado';

/**
 * Sobe quando o formato do estado muda de um jeito que o guardado
 * não serve mais. O que estiver salvo com outra versão é ignorado, e
 * o sistema abre como na primeira vez.
 */
export const VERSAO_ESTADO = 1;

export type Gaveta = 'demonstracao' | 'zerado';

interface Guardado<T> {
  versao: number;
  salvoEm: string;
  estado: T;
}

const disponivel = () => typeof indexedDB !== 'undefined';

let conexao: Promise<IDBDatabase> | null = null;

function abrir(): Promise<IDBDatabase> {
  conexao ??= new Promise<IDBDatabase>((ok, falha) => {
    const pedido = indexedDB.open(BANCO, 1);
    pedido.onupgradeneeded = () => {
      if (!pedido.result.objectStoreNames.contains(LOJA)) pedido.result.createObjectStore(LOJA);
    };
    pedido.onsuccess = () => ok(pedido.result);
    pedido.onerror = () => falha(pedido.error);
    // Outra aba com versão antiga aberta: melhor seguir sem guardar que travar.
    pedido.onblocked = () => falha(new Error('IndexedDB bloqueado por outra aba'));
  }).catch((e) => {
    conexao = null;
    throw e;
  });
  return conexao;
}

function transacao<R>(
  modo: IDBTransactionMode,
  fazer: (loja: IDBObjectStore) => IDBRequest<R>,
): Promise<R> {
  return abrir().then((db) => new Promise<R>((ok, falha) => {
    const t = db.transaction(LOJA, modo);
    const pedido = fazer(t.objectStore(LOJA));
    t.oncomplete = () => ok(pedido.result);
    t.onerror = () => falha(t.error);
    t.onabort = () => falha(t.error ?? new Error('transação abortada'));
  }));
}

/** O estado guardado nesta gaveta e quando, ou `null` se não há (ou não serve). */
export async function lerEstado<T>(gaveta: Gaveta): Promise<{ estado: T; salvoEm: Date } | null> {
  if (!disponivel()) return null;
  try {
    const guardado = await transacao<Guardado<T> | undefined>('readonly', (l) => l.get(gaveta));
    if (!guardado || guardado.versao !== VERSAO_ESTADO) return null;
    return { estado: guardado.estado, salvoEm: new Date(guardado.salvoEm) };
  } catch {
    // Navegação privada, cota cheia, site data bloqueado: abre como novo.
    return null;
  }
}

const DATA_HORA = /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/;
const SO_DATA = /^\d{4}-\d{2}-\d{2}$/;
const DIA = 86_400_000;

/**
 * Leva todas as datas do estado `ms` milissegundos para a frente.
 *
 * Só para a demonstração. Ela é gerada em relação a "agora": o
 * pHmetro calibrado há duas horas, o lote que vence amanhã. Guardada
 * na quinta e aberta na sexta, a calibração da massa estaria vencida
 * e a bancada não leria — justo na apresentação. Andar com o
 * relógio de todo o estado mantém as distâncias entre as coisas
 * como estavam quando foi guardado.
 *
 * Data com hora anda o tempo exato; data sem hora anda dias
 * inteiros. Texto que não é data (protocolo, método, "Embrapa 2017")
 * não casa com os padrões e fica como está.
 */
export function deslocarDatas<T>(valor: T, ms: number): T {
  if (ms === 0) return valor;
  const dias = Math.round(ms / DIA);
  const andar = (v: unknown): unknown => {
    if (typeof v === 'string') {
      if (DATA_HORA.test(v)) {
        const t = Date.parse(v);
        return Number.isNaN(t) ? v : new Date(t + ms).toISOString();
      }
      if (dias !== 0 && SO_DATA.test(v)) {
        const t = Date.parse(`${v}T12:00:00Z`);
        return Number.isNaN(t) ? v : new Date(t + dias * DIA).toISOString().slice(0, 10);
      }
      return v;
    }
    if (Array.isArray(v)) return v.map(andar);
    if (v && typeof v === 'object' && Object.getPrototypeOf(v) === Object.prototype) {
      const novo: Record<string, unknown> = {};
      for (const [k, x] of Object.entries(v)) novo[k] = andar(x);
      return novo;
    }
    return v;
  };
  return andar(valor) as T;
}

export async function gravarEstado<T>(gaveta: Gaveta, estado: T): Promise<boolean> {
  if (!disponivel()) return false;
  try {
    const guardado: Guardado<T> = { versao: VERSAO_ESTADO, salvoEm: new Date().toISOString(), estado };
    await transacao('readwrite', (l) => l.put(guardado, gaveta));
    return true;
  } catch {
    return false;
  }
}

export async function apagarEstado(gaveta: Gaveta): Promise<void> {
  if (!disponivel()) return;
  try {
    await transacao('readwrite', (l) => l.delete(gaveta));
  } catch {
    // Se não deu para apagar, o próximo gravar sobrescreve.
  }
}
