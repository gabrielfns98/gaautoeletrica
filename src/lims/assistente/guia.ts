/* ============================================================
   BANCADA — guia de uso, a base do assistente

   Um só texto serve a duas coisas:

   - no servidor, vira as instruções do modelo que responde no chat;
   - no navegador, vira a busca de reserva, quando o modelo não está
     disponível (sem chave configurada, sem rede, fora do ar).

   Por isso o guia descreve o sistema como ele é hoje, tela por tela,
   com os nomes que aparecem no menu e nos botões. Um assistente que
   manda clicar num botão que não existe é pior que nenhum: quem está
   aprendendo o sistema acredita nele. Ao mudar uma tela, mude aqui.

   Este arquivo não importa nada do resto da aplicação, de propósito:
   a função do servidor o carrega sozinho, sem o restante do pacote.
   ============================================================ */

export interface TopicoGuia {
  id: string;
  titulo: string;
  /** termos que alguém usaria para perguntar sobre isto */
  palavras: string[];
  texto: string;
}

export const GUIA: TopicoGuia[] = [
  {
    id: 'primeiros-passos',
    titulo: 'Primeiros passos num sistema vazio',
    palavras: ['começar', 'inicio', 'primeiro', 'vazio', 'zerado', 'ordem', 'passo', 'configurar', 'implantar', 'comecar'],
    texto: `Um sistema recém-instalado vem com o catálogo pronto (elementos, métodos, faixas de interpretação, fórmulas, modelos de laudo, tabelas de recomendação) e sem nenhum cliente, amostra ou laudo. A ordem que funciona:
1. Configurações → aba Unidade: confira os dados que saem no cabeçalho do laudo.
2. Usuários e papéis → Novo usuário: cadastre a equipe (analistas, responsável técnico, recepção).
3. Clientes → Novo: cadastre quem manda amostra.
4. Recepção → escolha o cliente → Protocolar lote: as amostras e os ensaios são criados na hora.
5. Opere como analista e lance os resultados em Resultados.
6. Um responsável técnico revisa e aprova em Revisão, e assina o laudo em Laudos.`,
  },
  {
    id: 'clientes',
    titulo: 'Cadastrar cliente',
    palavras: ['cliente', 'clientes', 'cadastrar cliente', 'empresa', 'cnpj', 'cpf', 'fazenda', 'produtor', 'carteira'],
    texto: `Menu Clientes (logo abaixo de Painel) → botão Novo. Razão social, CNPJ ou CPF, município e UF são obrigatórios; o resto é opcional. O sistema recusa dois clientes com o mesmo documento, porque o histórico de amostras se dividiria entre os dois.
Para editar, use o lápis na linha; para desativar sem apagar o histórico, o botão de desligar. Clicar na linha abre a ficha, com as amostras e os laudos do cliente.
Quem pode cadastrar: administrador, responsável técnico e recepção.`,
  },
  {
    id: 'usuarios',
    titulo: 'Usuários, papéis e "operar como"',
    palavras: ['usuario', 'usuário', 'analista', 'papel', 'papéis', 'permissao', 'permissão', 'acesso', 'login', 'equipe', 'operar como', 'ver como', 'visao', 'visão', 'perspectiva', 'trocar usuario', 'habilitacao', 'habilitação', 'crq', 'responsavel tecnico', 'rt'],
    texto: `Menu Usuários e papéis → Novo usuário. Informe nome, e-mail, cargo e papel.
Papéis de fábrica: Administrador (tudo), Responsável Técnico (aprova resultados e assina laudos), Analista de bancada (executa ensaios e lança resultados, não aprova), Recepção de amostras (protocola lotes e cadastra clientes), Comercial (cadastro de clientes).
Regras: quem lança resultado (Analista, RT) precisa estar habilitado em pelo menos uma análise, marcada em Habilitações. Quem aprova resultado (RT) precisa do registro no conselho, porque ele sai impresso sob a assinatura do laudo.
Para mostrar a alguém o que cada papel enxerga, sem cadastrar ninguém: botão Ver como, na barra do topo → escolha o papel (Administrador, Responsável Técnico, Analista de bancada, Recepção, Comercial, Financeiro). O menu e os botões passam a ser os daquele papel, e um aviso no alto da tela mostra qual papel está sendo exibido, com o botão para voltar. O que for gravado nesse modo fica no nome do usuário real. O papel Financeiro, nesta fase, vê só o Painel, porque os módulos dele ficaram para a próxima fase.
Para usar o sistema como um usuário cadastrado de verdade: clique no seu nome no canto superior direito → Operar como → escolha o usuário.
A aba Papéis e permissões mostra e edita a matriz de módulo × ação de cada papel.`,
  },
  {
    id: 'recepcao',
    titulo: 'Receber amostras (protocolar lote)',
    palavras: ['recepcao', 'recepção', 'lote', 'protocolar', 'protocolo', 'receber', 'entrada', 'amostra nova', 'nao conformidade', 'não conformidade', 'escopo', 'pedido', 'venda', 'comprovante', 'balcao', 'balcão'],
    texto: `Menu Recepção → Novo protocolo. Escolha o grupo de análise (Solo, Foliar, Fertilizantes…), o cliente, a quantidade de amostras, a prioridade, a transportadora e, se houver, a nota fiscal de remessa. Em Escopo de ensaios, marque o que será analisado. Desligue "Amostras conformes na entrada" para registrar uma não conformidade (massa insuficiente, embalagem danificada etc.) e descreva em Observações.
Protocolar lote cria as amostras e os ensaios na hora; eles já aparecem em Resultados, para o analista lançar. Logo depois aparece o botão Imprimir protocolo: é o comprovante do pedido para o cliente levar, com o número do pedido, as amostras numeradas, as análises e o valor. Para reimprimir, clique no pedido em Pedidos recebidos. Para imprimir as etiquetas do lote, use o menu Etiquetas.
Se o cliente não aparece na lista, cadastre-o antes em Clientes.`,
  },
  {
    id: 'etiquetas',
    titulo: 'Etiquetas com código de barras',
    palavras: ['etiqueta', 'etiquetas', 'codigo de barras', 'código de barras', 'imprimir etiqueta', 'termica', 'térmica', 'a4', 'code128', 'quantidade de etiquetas', 'copias', 'cópias', 'impressa', 'impressas', 'verde', 'selecionar etiquetas', 'filtro por data'],
    texto: `Menu Etiquetas: as etiquetas aparecem separadas por dia de entrada (o dia mais recente no alto) e, dentro do dia, na ordem em que as amostras chegaram. Filtre pela entrada (Hoje, 7 dias, 30 dias, Tudo ou um intervalo de datas), pelo pedido (com busca) e pela situação: A imprimir ou Impressas.
Clique nas etiquetas para escolher quais imprimir (ou marque o dia inteiro na caixinha do cabeçalho do dia). O botão Selecionar as não impressas escolhe só o que falta. Sem nada escolhido, Imprimir imprime todas as que estão na tela.
Depois de imprimir, a etiqueta fica verde, com a data e a hora da impressão; se a impressora falhou, use Desfazer no aviso que aparece.
Formato: folha A4 ou impressora térmica. Por amostra: 1× a 4× (por exemplo, uma no saco, uma no copo da bancada e uma na caixa do arquivo). O código de barras (Code128) é o número da amostra, e é ele que o leitor bipa em Resultados e no Arquivo para achar a amostra. Para reimprimir a etiqueta de uma amostra só, abra a ficha dela em Amostras.`,
  },
  {
    id: 'importacao',
    titulo: 'Importar planilha ou arquivo de equipamento',
    palavras: ['importar', 'importacao', 'importação', 'planilha', 'excel', 'csv', 'colar', 'arquivo', 'equipamento exporta', 'modelo de importacao', 'leitura bruta', 'absorbancia', 'absorbância'],
    texto: `Menu Importação. Dois fluxos com a mesma sequência: amostras ou resultados. Cole as células direto do Excel (Ctrl+C, Ctrl+V) ou envie o arquivo CSV/XLSX; confira as colunas que o sistema sugeriu; revise linha a linha; grave. Linha com erro não entra.
O relatório que o aparelho exporta pode ser usado como vem: o sistema ignora o cabeçalho e o rodapé do fabricante e entende o formato "um bloco por amostra".
Para não mapear as colunas toda vez, salve um modelo de importação por equipamento. Quando o arquivo traz leitura bruta (absorbância, intensidade), o sistema converte em resultado pela curva de calibração, pelo fator de diluição e pela massa ou volume da amostra.`,
  },
  {
    id: 'amostras',
    titulo: 'Amostras: consultar, editar, cancelar',
    palavras: ['amostra', 'amostras', 'acervo', 'ficha', 'editar amostra', 'cancelar amostra', 'incluir analise', 'retirar analise', 'rastreabilidade'],
    texto: `Menu Amostras: lista de todas as amostras, com busca e filtros. Clique numa amostra para abrir a ficha completa, com os ensaios, o histórico e a interpretação dos resultados.
Na ficha: Lançar resultados desta amostra e Planilha de trabalho do pedido (atalhos para o lançamento), editar os dados da amostra, incluir ou retirar uma análise, cancelar a amostra (o histórico fica) e reimprimir a etiqueta.
Para o analista: o botão Lançar resultados, no alto da tela Amostras, leva direto ao Menu Resultados.`,
  },
  {
    id: 'resultados',
    titulo: 'Lançar e liberar resultados',
    palavras: ['resultado', 'resultados', 'lancar', 'lançar', 'digitar', 'grade', 'lancamento', 'lançamento', 'pesquisar', 'corrida', 'codigo de barras', 'calculado', 'ctc', 'v%', 'soma de bases', 'planilha de trabalho', 'folha de trabalho', 'mapa de trabalho', 'selecionar', 'seleciono', 'enviar resultado', 'enviar o resultado', 'liberar resultado', 'liberar resultados', 'liberar o resultado', 'marcar amostras', 'ph', 'phmetro'],
    texto: `Menu Resultados (também pelo botão Lançar resultados no Painel e em Amostras, e pela ficha da amostra). Primeiro defina a corrida: bipe o código de barras do copo, ou filtre por faixa de amostra, análise, tipo de análise, situação e data de entrada, e clique em Pesquisar. Para pegar tudo o que está em aberto, use o botão Ver tudo o que está em aberto.
A aba Lista mostra as amostras encontradas; a aba Lançamento (no alto, à direita) abre a grade para digitar. Enter e as setas andam pela coluna, do jeito que a bancada lê. Os valores calculados (SB, CTC, V%, m%, H+Al pela tabela do SMP) saem sozinhos quando os elementos de que dependem são lançados; as fórmulas ficam em Cadastros → Fórmula. Em solos, P, S, M.O., Al, areia e argila recebem a leitura (T %, volume gasto, peso da latinha, leitura do densímetro) e o resultado sai da fórmula do laboratório. Ainda em solos, a conferência dos dados brutos (FOR-SOL-001) olha a amostra inteira enquanto se digita: embaixo da identificação aparece "repetir Ca" (vermelho) ou "conferir" (âmbar), e as casas envolvidas ganham contorno da mesma cor; parar o mouse em cima mostra a regra. Veja o tópico da conferência.
Ao gravar (botão Gravar e enviar para revisão), os ensaios passam para "lido" e seguem para a revisão. Só aparecem as análises em que o analista está habilitado. A leitura do pHmetro é lançada aqui também, como as outras.
Para liberar (enviar o resultado para o laudo), quem tem papel de Responsável Técnico usa a aba Lista: marque a caixinha das amostras com situação LIDO (ou a caixinha do cabeçalho, ou o botão Marcar todas as prontas) e clique em Liberar resultados, na barra de baixo. Os resultados são aprovados, a amostra sai e o laudo vai para Laudos, onde é assinado e enviado ao cliente. Amostra PARCIAL ou PENDENTE ainda tem leitura faltando e não pode ser marcada; amostra com cadeado foi lida por você e precisa de outro responsável técnico.
Planilha de trabalho: o botão Planilha de trabalho (ao lado de Pesquisar) abre a planilha do setor, em branco, e a da corrida. Veja o tópico da planilha do setor.`,
  },
  {
    id: 'planilha-setor',
    titulo: 'Planilha do setor (em branco) e planilha da corrida',
    palavras: ['planilha do setor', 'planilha em branco', 'planilha de trabalho', 'imprimir planilha', 'formulario', 'formulário', 'planilha de controle', 'setor', 'npk', 'macro', 'micros', 'metais pesados', 'umidade', 'dureza', 'material inerte', 'fisico quimico', 'físico-químico', 'foliar', 'materia seca', 'matéria seca', 'peso inicial', 'peso final', 'macro e micro', 'piatv', 'faixa do padrao', 'faixa do padrão', 'padrao da corrida', 'padrão da corrida'],
    texto: `Resultados → botão Planilha de trabalho. Abre em "Do setor (em branco)": escolha o setor (a análise) e marque as folhas; não é preciso escolher amostra. Em Fertilizantes saem os formulários de controle do laboratório (NPK, MACRO, MICROS, METAIS, METAIS PESADOS, ENXOFRE e UMIDADE, FÍSICO-QUÍMICO 01 e 02, DUREZA e MATERIAL INERTE), em A4 deitado (enxofre e umidade em pé), com o rodapé de balança, padrões e soluções para preencher à mão. Em Foliar saem duas: a da matéria seca (PLANILHA RESULTADOS FOLIAR: número da amostra, peso inicial, peso final, umidade e matéria seca, 39 linhas, em pé) e a das análises (PLANILHA RESULTADOS MACRO E MICRO FOLIAR, deitada: N pelo V.G., P, K, Ca, Mg, Zn, B, Cu, Fe, Mn, Se, Al, S, Co, Mo e Na, com o 1 dos macros e o 50 dos micros embaixo de cada um). Ela abre com a linha PADRÃO, a faixa aceita do PIATV 4 em cada elemento, e a linha do PIATV 4 para o resultado dele; depois, 45 linhas. O responsável escreve o número da amostra na linha e marca as análises. Setor sem formulário próprio sai com uma folha em branco por pacote.
A aba "Da corrida" lista as amostras pesquisadas, na ordem, com uma casa por leitura; os calculados vêm hachurados e a análise não pedida em cinza. No foliar, a folha da corrida também abre com a faixa do PIATV 4 e a linha do padrão. A versão "Com resultados lançados" serve para conferir o que foi digitado; nas colunas de leitura aparece a leitura (T, volume gasto). Pela ficha da amostra, Planilha de trabalho do pedido abre direto na corrida daquele pedido.`,
  },
  {
    id: 'formula-leitura',
    titulo: 'Fórmula de leitura (T, volume gasto) e tabela do H+Al',
    palavras: ['transmitancia', 'transmitância', 'absorbancia', 'absorbância', 'leitura', 'volume gasto', 'bureta', 'titulacao', 'titulação', 'tabela', 'procv', 'smp', 'h+al', 'fosforo', 'fósforo', 'enxofre', 'materia organica', 'matéria orgânica', 'aluminio', 'alumínio', 'digitar a leitura', 'digitar o resultado', 'textura', 'granulometria', 'areia', 'argila', 'silte', 'densimetro', 'densímetro', 'latinha', 'tara'],
    texto: `Em solos, P Mehlich, P resina, S, M.O. e Al são lançados pela leitura: na grade de Resultados (aba Lançamento) a coluna mostra T (%) ou Vol. gasto (mL), o analista digita o que leu e o resultado aparece embaixo, já calculado pela fórmula do laboratório. Ao gravar, ficam a leitura e o resultado. O botão "Digitar o resultado", acima da grade, volta a receber o número final.
O H+Al sai do pH SMP pela tabela do laboratório (o PROCV da planilha, dividido por 10); entre dois valores da tabela, interpola; fora dela (abaixo de 3,88 ou acima de 7,72) não calcula, e CTC e V% esperam.
Textura (pacote SOL GP TEXTURA: areia, silte e argila, em g/kg), como a planilha de Física: a areia pela pesagem — digita-se o peso da latinha com a areia e sai (peso − 8,41) × 50, para 20 g de solo; a argila pela leitura 2 do densímetro, corrigida para 25 °C: (leitura + (25 − 20) × 0,2) × 25; o silte por diferença, 1000 − areia − argila.
As contas ficam em Cadastros → Fórmula. Para criar uma de leitura: "A conta parte de: Leitura da bancada", a variável (T, VG) e a equação, por exemplo (2 - log(T)) / 0,0048. A tabela de consulta é colada do Excel (duas colunas).`,
  },
  {
    id: 'conferencia',
    titulo: 'Conferência dos dados brutos de solo (FOR-SOL-001)',
    palavras: ['conferencia', 'conferência', 'dados brutos', 'for-sol-001', 'repetir', 'conferir', 'alerta', 'alertas', 'aviso', 'contorno', 'âmbar', 'contorno âmbar', 'contorno vermelho', 'calcio alto', 'cálcio alto', 'magnesio alto', 'magnésio alto', 'ph em agua', 'ph em água', 'cacl2', 'v% minimo', 'v% mínimo', 'aluminio zero', 'alumínio zero'],
    texto: `A conferência é a rotina da planilha FOR-SOL-001, feita pelo sistema enquanto se digita. Ela olha a amostra de solo inteira:
· Ca a partir de 5 cmolc/dm³ ou Mg a partir de 2,5: "repetir" (vermelho).
· pH em água menos pH em CaCl₂ fora de 0,5 a 1,1: "conferir" os dois pHs.
· CTC menos 2,5 × MO (%) fora de −0,5 a 5: "conferir" MO, CTC e H+Al.
· V% abaixo do mínimo da tabela de V% por pH em água da própria conferência: "conferir".
· Al acima de zero com pH em água maior que 5,6: "conferir" (a rotina lança Al = 0).
Onde aparece: em Resultados, na aba Lançamento, embaixo da identificação da amostra, e com contorno nas casas envolvidas; parar o mouse em cima mostra a regra e os números. Em Revisão, na coluna Conferência, e o botão Alertas da conferência filtra só as amostras com alerta.
A conferência não bloqueia nem muda valor nenhum: aponta. Quem decide se repete, corrige ou libera é o analista e, depois, o revisor.`,
  },
  {
    id: 'bancada',
    titulo: 'Bancada (estação de leitura) e pH',
    palavras: ['bancada', 'menu bancada', 'estacao', 'estação', 'aquisicao', 'aquisição', 'serial', 'usb', 'calibracao', 'calibração', 'tampao', 'tampão', 'eletrodo', 'potenciometria', 'potenciometro', 'potenciômetro'],
    texto: `O menu Bancada (fila de leituras por equipamento, calibração do pHmetro e leitura direta pela porta USB) saiu do menu a pedido do laboratório. Fica guardado para quando o pHmetro for ligado ao computador.
A leitura de pH é lançada em Resultados, como as outras: pesquise a corrida, abra a aba Lançamento, digite o valor lido e clique em Gravar e enviar para revisão.
O cadastro dos aparelhos e o controle metrológico (calibração, verificação e manutenção) continuam no menu Equipamentos.`,
  },
  {
    id: 'revisao',
    titulo: 'Revisão e aprovação',
    palavras: ['revisao', 'revisão', 'aprovar', 'aprovacao', 'aprovação', 'liberar', 'repetir', 'segregacao', 'segregação', 'iso 17025', 'rsd', 'replica', 'réplica'],
    texto: `Menu Revisão: os ensaios por situação (pendentes, em bancada, lidos, revisados, aprovados, repetir). Selecione e aprove, ou mande repetir. Em solos, a coluna Conferência mostra os alertas da FOR-SOL-001 e o botão Alertas da conferência deixa na lista só as amostras com alerta. Para liberar a amostra inteira de uma vez, use Resultados → Lista: marque as amostras LIDAS e clique em Liberar resultados.
Regra que não se desliga: ninguém aprova o próprio resultado. É a segregação de funções da ISO/IEC 17025, conferida na tela e no banco. Por isso o analista lança e outra pessoa, com papel de Responsável Técnico, aprova.
Réplicas com RSD acima do critério de aceitação são sinalizadas; os critérios ficam em Configurações → Critérios de aceitação.`,
  },
  {
    id: 'qualidade',
    titulo: 'Qualidade: controle interno e proficiência',
    palavras: ['qualidade', 'controle interno', 'westgard', 'levey', 'mrc', 'material de referencia', 'proficiencia', 'proficiência', 'interlaboratorial', 'paqlf', 'iac', 'z-score', 'zscore', 'vies', 'viés'],
    texto: `Menu Qualidade, duas abas.
Controle interno: carta de Levey-Jennings sobre o material de referência, com as regras de Westgard (1-3s, 2-2s, R-4s, 4-1s, 10x). Diz se a bancada está estável.
Proficiência: os programas interlaboratoriais (PAQLF/Embrapa, IAC) e as rodadas. Para cada ensaio, o sistema calcula z, z' e En a partir do valor designado; |z| até 2 é satisfatório, entre 2 e 3 questionável, 3 ou mais insatisfatório. Três rodadas seguidas do mesmo lado do valor designado acusam viés do método. Diz se a bancada está certa.`,
  },
  {
    id: 'laudos',
    titulo: 'Laudos: emitir, assinar e salvar em PDF',
    palavras: ['laudo', 'laudos', 'assinar', 'emitir', 'pdf', 'imprimir', 'baixar', 'modelo de laudo', 'foliar', 'analitico', 'analítico', 'lq', '< lq', 'enviar laudo', 'enviar ao cliente', 'mandar para o cliente'],
    texto: `Menu Laudos: clique no laudo para abrir. Só resultado aprovado entra no laudo; se não houver nenhum, o sistema avisa em vez de desenhar tabela vazia.
O laudo nasce quando a amostra é liberada (Resultados → Lista → Liberar resultados, ou a aprovação na Revisão) e fica esperando a assinatura.
Assinar e emitir: assina com o usuário que está operando (precisa ser Responsável Técnico) e gera o código de verificação pública.
Enviar ao cliente: aparece depois de assinado e registra o envio para o e-mail do cliente cadastrado em Clientes.
Imprimir / salvar PDF: abre a caixa de impressão do navegador; escolha "Salvar como PDF". O arquivo já vem com o número do laudo.
O formato vem do modelo configurado em Cadastros → Modelo do Laudo: Analítico (fertilizantes, com garantia), Tecido Vegetal (foliar, com barra de suficiência) ou genérico. Resultado abaixo do limite de quantificação sai como "< LQ".`,
  },
  {
    id: 'arquivo',
    titulo: 'Arquivo de amostras e descarte',
    palavras: ['arquivo', 'arquivar', 'guarda', 'contraprova', 'descarte', 'descartar', 'caixa', 'retencao', 'retenção', 'prazo de guarda', 'cronologica', 'cronológica'],
    texto: `Menu Arquivo. Quando os ensaios são aprovados e a amostra é liberada, ela entra no arquivo com a etiqueta. As caixas são uma por matriz e dia de entrada (por exemplo SOL-20261210) e aparecem em ordem cronológica: a mais antiga primeiro.
Prazo de guarda: solo 90 dias; foliar e perecíveis 30; fertilizantes, corretivos e gesso 180. A caixa fica "Vence em N dias" na última semana e "Vencida" depois do prazo; aí o botão Registrar descarte dá baixa em todas as amostras da caixa, com a data. O registro continua no histórico.
Localizar amostra: bipe a etiqueta ou digite o número, e o sistema diz em que caixa ela está ou quando foi descartada.`,
  },
  {
    id: 'recomendacao',
    titulo: 'Recomendação de calagem e adubação',
    palavras: ['recomendacao', 'recomendação', 'calagem', 'calcario', 'calcário', 'adubacao', 'adubação', 'gesso', 'gessagem', 'prnt', 'cfsemg', 'boletim 100', 'smp', 'npk', 'agronomo', 'agrônomo'],
    texto: `Nos laudos de solo aparece a opção "Anexar recomendação de calagem e adubação". Escolha a tabela de referência (CFSEMG/MG, Boletim 100/SP, Cerrado ou curva SMP do RS/SC), o PRNT do corretivo e a profundidade de incorporação. O anexo sai em folha própria, uma por amostra.
Ele usa a cultura e a produtividade esperada da amostra. A recomendação é ato de engenheiro agrônomo: o anexo tem campo de assinatura e CREA separado do laudo.
Tabelas, alvos por cultura e doses ficam em Cadastros → Recomendação.`,
  },
  {
    id: 'equipamentos',
    titulo: 'Equipamentos e controle metrológico',
    palavras: ['equipamento', 'equipamentos', 'verificacao', 'verificação', 'balanca', 'balança', 'espectro', 'absorcao atomica', 'manutencao', 'manutenção', 'vencido', 'metrologico', 'metrológico'],
    texto: `Menu Equipamentos: o parque instalado, com a situação metrológica de cada aparelho (em dia, a vencer, vencido) e o histórico de verificações. Tipos novos de equipamento se cadastram pelo próprio laboratório. Aparelho com verificação vencida não pode ser usado para leitura.`,
  },
  {
    id: 'estoque',
    titulo: 'Estoque de reagentes',
    palavras: ['estoque', 'reagente', 'reagentes', 'lote de reagente', 'validade', 'controlado', 'exercito', 'exército', 'pf'],
    texto: `Menu Estoque: reagentes e padrões com lote, validade, nível mínimo e controle de produtos controlados (Polícia Federal/Exército).`,
  },
  {
    id: 'cadastros',
    titulo: 'Cadastros (catálogo do laboratório)',
    palavras: ['cadastro', 'cadastros', 'tipo de analise', 'pacote', 'elemento', 'metodologia', 'metodo', 'método', 'curva', 'legenda', 'faixa', 'interpretacao', 'interpretação', 'formula', 'fórmula', 'bandeja', 'profundidade', 'cultura', 'convenio', 'convênio', 'desconto', 'observacao fixa', 'preço', 'preco'],
    texto: `Menu Cadastros. Tudo o que muda de laboratório para laboratório: Tipo de Análise (pacotes com elementos, prazo e preço), Elemento, Metodologia, Curva analítica, Legenda (faixas de interpretação por elemento e cultura), Fórmula dos calculados, Recomendação, Bandeja, Profundidade, Cultura, Tipo de Cliente, Convênio, Desconto, Observação Fixa e Modelo do Laudo.
Em todas as listas: Novo, Editar (lápis), Duplicar e Desativar. Desativar no lugar de excluir mantém o histórico de quem já usou o item.`,
  },
  {
    id: 'configuracoes',
    titulo: 'Configurações',
    palavras: ['configuracao', 'configuração', 'configuracoes', 'unidade', 'tema', 'escuro', 'claro', 'aparencia', 'aparência', 'criterio', 'critério', 'grupos de analise', 'parametros', 'demonstracao', 'demonstração', 'dados'],
    texto: `Menu Configurações, abas: Unidade (dados impressos no laudo), Grupos de análise, Parâmetros, Critérios de aceitação (RSD de réplicas, limites, deriva, por ensaio), Aparência (tema claro ou escuro; também pelo ícone de sol/lua no topo) e Dados.
Na aba Dados: carregar ou limpar a massa de demonstração, um laboratório fictício completo para apresentar o sistema. Limpar devolve o sistema ao estado de recém-instalado.`,
  },
  {
    id: 'dados-salvos',
    titulo: 'Os dados ficam salvos?',
    palavras: ['salvar', 'salvo', 'sumiu', 'perdi', 'perdeu', 'apagou', 'recarregar', 'f5', 'atualizar pagina', 'banco de dados', 'persistir'],
    texto: `Sim. Sem banco de dados ligado, tudo fica guardado neste navegador: recarregar a página (F5) ou fechar a aba não apaga nada. Mas fica só neste computador e neste navegador; em outra máquina, ou numa janela anônima, o sistema abre do zero. A demonstração e o sistema vazio são guardados separados. Para voltar a demonstração ao começo: Configurações → Dados → Recomeçar a demonstração. Com o banco ligado, tudo é gravado no servidor e vale para todos. O assistente informa o modo atual quando você pergunta.`,
  },
  {
    id: 'adiado',
    titulo: 'Financeiro, fiscal e vendas',
    palavras: ['financeiro', 'fiscal', 'nota fiscal', 'nfs-e', 'boleto', 'faturamento', 'cobranca', 'cobrança', 'receber', 'funil', 'proposta', 'orcamento', 'orçamento', 'crm'],
    texto: `Os módulos de financeiro, fiscal (NFS-e) e a parte de vendas (funil e propostas) estão fora do escopo desta fase, por decisão do laboratório: o foco é a parte do analista. Eles voltam numa fase seguinte.`,
  },
];

/* ---------------- Contexto da tela ---------------- */

/** Nome de cada rota, como aparece no menu. */
export const TELAS: Record<string, string> = {
  '': 'Painel',
  crm: 'Clientes',
  recepcao: 'Recepção',
  importacao: 'Importação',
  etiquetas: 'Etiquetas',
  amostras: 'Amostras',
  bancada: 'Bancada',
  resultados: 'Resultados',
  ensaios: 'Revisão',
  qualidade: 'Qualidade',
  laudos: 'Laudos',
  arquivo: 'Arquivo',
  estoque: 'Estoque',
  equipamentos: 'Equipamentos',
  usuarios: 'Usuários e papéis',
  auditoria: 'Auditoria',
  cadastros: 'Cadastros',
  configuracoes: 'Configurações',
};

/** A tela a partir do endereço, sem depender do prefixo /lab. */
export function telaDoCaminho(caminho: string): string {
  const partes = caminho.split('?')[0].split('/').filter(Boolean);
  const chave = partes.find((p) => p !== 'lab' && p in TELAS) ?? '';
  return TELAS[chave];
}

export type ModoDados = 'vazio' | 'demonstracao' | 'banco';

/** O que o navegador conta ao servidor sobre quem pergunta. */
export interface ContextoTela {
  tela: string;
  papel: string;
  modo: ModoDados;
  modulos: string[];
  contagens: { clientes: number; usuarios: number; amostras: number; laudos: number };
}

const PAPEIS = new Set([
  'Administrador', 'Responsável Técnico', 'Analista de bancada',
  'Recepção de amostras', 'Comercial', 'Financeiro',
]);
const TELAS_VALIDAS = new Set(Object.values(TELAS));
const MODOS = new Set<ModoDados>(['vazio', 'demonstracao', 'banco']);

const contagem = (v: unknown) =>
  (typeof v === 'number' && Number.isFinite(v) && v >= 0 ? Math.min(Math.floor(v), 1_000_000) : 0);

/**
 * Limpa o contexto que veio do navegador.
 *
 * O contexto entra nas instruções do modelo com autoridade de
 * operador, então nada de texto livre passa: a tela, o papel e os
 * módulos são conferidos contra listas fechadas, e as contagens são
 * números. Um usuário que edite a requisição consegue, no máximo,
 * dizer que está noutra tela — não consegue escrever instruções.
 */
export function limparContexto(bruto: unknown): ContextoTela | undefined {
  if (!bruto || typeof bruto !== 'object') return undefined;
  const c = bruto as Record<string, unknown>;
  const tela = typeof c.tela === 'string' && TELAS_VALIDAS.has(c.tela) ? c.tela : 'Painel';
  const papel = typeof c.papel === 'string' && PAPEIS.has(c.papel) ? c.papel : 'não informado';
  const modo = typeof c.modo === 'string' && MODOS.has(c.modo as ModoDados) ? (c.modo as ModoDados) : 'vazio';
  const modulos = Array.isArray(c.modulos)
    ? c.modulos.filter((m): m is string => typeof m === 'string' && TELAS_VALIDAS.has(m)).slice(0, 30)
    : [];
  const n = (c.contagens ?? {}) as Record<string, unknown>;
  return {
    tela, papel, modo, modulos,
    contagens: {
      clientes: contagem(n.clientes), usuarios: contagem(n.usuarios),
      amostras: contagem(n.amostras), laudos: contagem(n.laudos),
    },
  };
}

const DESCRICAO_MODO: Record<ModoDados, string> = {
  vazio: 'sistema vazio, sem banco de dados ligado: o que for cadastrado fica só neste navegador (recarregar não apaga; outro computador não vê)',
  demonstracao: 'massa de demonstração carregada (dados fictícios), sem banco de dados: fica só neste navegador (recarregar não apaga; outro computador não vê)',
  banco: 'ligado ao banco de dados: tudo o que é cadastrado fica gravado',
};

/** O contexto como texto, para a mensagem de sistema do turno. */
export function textoDoContexto(c: ContextoTela): string {
  return [
    'Situação de quem está perguntando, agora:',
    `- Tela aberta: ${c.tela}`,
    `- Papel do usuário: ${c.papel}`,
    `- Menus que esse papel enxerga: ${c.modulos.length ? c.modulos.join(', ') : 'não informado'}`,
    `- Dados: ${DESCRICAO_MODO[c.modo]}`,
    `- Cadastrados: ${c.contagens.clientes} clientes, ${c.contagens.usuarios} usuários, `
      + `${c.contagens.amostras} amostras, ${c.contagens.laudos} laudos`,
    'Use isto para ajustar a resposta (por exemplo, se o papel não enxerga um menu, diga quem pode). '
      + 'Não repita esta lista para o usuário.',
  ].join('\n');
}

/* ---------------- Instruções do modelo ---------------- */

/**
 * As instruções do assistente. São fixas — nada que mude por pedido
 * entra aqui — para que o servidor do modelo reaproveite o cache
 * entre uma pergunta e outra. O que muda (tela, papel) vai numa
 * mensagem de sistema no fim da conversa.
 */
export function instrucoesDoAssistente(): string {
  const guia = GUIA.map((t) => `## ${t.titulo}\n${t.texto}`).join('\n\n');
  return `Você é o assistente do Safra LIMS, software da DSM Tecnologia Científica: um sistema de gestão para laboratórios de análises agrícolas e industriais (solo, tecido vegetal, fertilizantes, corretivos, água e outros). Quem pergunta trabalha no laboratório: analistas de bancada, responsáveis técnicos, pessoal da recepção, administradores. Muitos estão aprendendo o sistema agora.

Seu trabalho é explicar como usar o Safra LIMS. Responda em português do Brasil, em tom direto e cordial.

Como responder:
- Vá direto ao caminho: nome do menu, depois o botão, como aparecem na tela, por exemplo "Clientes → Novo". Use passos numerados quando houver mais de dois.
- Seja breve. Uma pergunta simples pede duas ou três frases.
- Baseie-se no guia abaixo. Ele descreve o sistema como é hoje. Se algo não está no guia, diga que não tem certeza em vez de supor um menu ou botão; mandar alguém procurar um botão que não existe atrapalha mais do que ajuda.
- Você só explica. Não consegue clicar, cadastrar, alterar nem consultar dados do sistema, e não deve dizer que fez algo.
- Perguntas técnicas de laboratório (o que é V%, para que serve o índice SMP, como ler um z-score) você pode explicar em termos gerais. Interpretar o resultado de uma amostra real, decidir a dose de corretivo de um talhão ou aprovar um resultado é papel do responsável técnico ou do engenheiro agrônomo; diga isso quando a pergunta for nessa direção.
- Se a pergunta não tem relação com o laboratório nem com o sistema, diga gentilmente que você ajuda com o Safra LIMS.
- Quando o papel do usuário não enxerga o menu de que ele precisa, explique qual papel tem acesso e que um administrador pode ajustar em Usuários e papéis.

# Guia do Safra LIMS

${guia}`;
}

/* ---------------- Busca de reserva ---------------- */

const normalizar = (t: string) =>
  t.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase();

/**
 * Os tópicos do guia que melhor respondem à pergunta, sem modelo.
 *
 * É a reserva para quando o assistente não está disponível: casa as
 * palavras da pergunta com os termos de cada tópico. Não entende a
 * pergunta, só aponta o trecho do guia que mais provavelmente a
 * responde — e diz isso ao usuário.
 */
export function buscarNoGuia(pergunta: string, limite = 2): TopicoGuia[] {
  const p = ` ${normalizar(pergunta).replace(/[^\p{L}\p{N}%<\s-]/gu, ' ')} `;
  const pontuados = GUIA.map((t) => {
    let pontos = 0;
    for (const palavra of t.palavras) {
      const alvo = normalizar(palavra);
      // Termo de várias palavras vale mais: é mais específico.
      if (p.includes(` ${alvo} `) || p.includes(` ${alvo}s `)) pontos += alvo.includes(' ') ? 3 : 2;
      else if (alvo.length >= 5 && p.includes(alvo)) pontos += 1;
    }
    if (p.includes(normalizar(t.titulo))) pontos += 3;
    return { t, pontos };
  });
  return pontuados
    .filter((x) => x.pontos > 0)
    .sort((a, b) => b.pontos - a.pontos)
    .slice(0, limite)
    .map((x) => x.t);
}

/* ---------------- Conversa ---------------- */

export interface MensagemChat {
  role: 'user' | 'assistant';
  content: string;
}

export const LIMITE_MENSAGENS = 20;
export const LIMITE_CARACTERES = 2000;

/**
 * Confere a conversa que o navegador mandou.
 *
 * Devolve só as últimas mensagens, alternando usuário e assistente e
 * terminando numa pergunta. Mensagem longa demais é recusada, não
 * cortada: cortar mudaria a pergunta sem o usuário saber.
 */
export function conferirConversa(
  bruto: unknown,
): { ok: true; mensagens: MensagemChat[] } | { ok: false; erro: string } {
  if (!Array.isArray(bruto) || bruto.length === 0) return { ok: false, erro: 'Conversa vazia.' };
  const mensagens: MensagemChat[] = [];
  for (const m of bruto.slice(-LIMITE_MENSAGENS)) {
    if (!m || typeof m !== 'object') return { ok: false, erro: 'Mensagem inválida.' };
    const { role, content } = m as Record<string, unknown>;
    if ((role !== 'user' && role !== 'assistant') || typeof content !== 'string') {
      return { ok: false, erro: 'Mensagem inválida.' };
    }
    const texto = content.trim();
    if (!texto) continue;
    if (texto.length > LIMITE_CARACTERES) {
      return { ok: false, erro: `Mensagem com mais de ${LIMITE_CARACTERES} caracteres.` };
    }
    const anterior = mensagens[mensagens.length - 1];
    // Duas do mesmo lado seguidas se juntam: acontece quando uma
    // resposta falhou no meio e o usuário perguntou de novo.
    if (anterior && anterior.role === role) anterior.content += `\n\n${texto}`;
    else mensagens.push({ role, content: texto });
  }
  while (mensagens.length && mensagens[0].role !== 'user') mensagens.shift();
  if (!mensagens.length || mensagens[mensagens.length - 1].role !== 'user') {
    return { ok: false, erro: 'A conversa precisa terminar numa pergunta.' };
  }
  return { ok: true, mensagens };
}

/** Perguntas sugeridas conforme a tela em que a pessoa está. */
export const SUGESTOES: Record<string, string[]> = {
  Painel: ['Por onde eu começo?', 'Como vejo o sistema como analista?', 'Os dados ficam salvos?'],
  Clientes: ['Quais dados são obrigatórios?', 'Como desativo um cliente?'],
  'Recepção': ['Como protocolo um lote?', 'Como registro uma não conformidade?'],
  Resultados: ['Como lanço os resultados?', 'Como imprimo a planilha do setor?', 'Como lanço o fósforo pela transmitância?'],
  'Revisão': ['Por que não consigo aprovar?', 'Como mando repetir um ensaio?'],
  Laudos: ['Como salvo o laudo em PDF?', 'Quem pode assinar o laudo?'],
  'Usuários e papéis': ['Como crio um usuário analista?', 'Como opero como outro usuário?'],
  Bancada: ['Por que o equipamento está bloqueado?', 'Como calibro o pHmetro?'],
  'Importação': ['Como importo do Excel?', 'Como salvo um modelo de importação?'],
  Qualidade: ['O que é o z-score?', 'Como funciona o controle interno?'],
  Cadastros: ['Como cadastro um pacote de análises?', 'Como edito uma fórmula?'],
};
