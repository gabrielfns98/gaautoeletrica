/* ============================================================
   SAFRA LIMS — perguntas frequentes

   O que o laboratório costuma perguntar antes de decidir, com a
   resposta conferida no próprio sistema. A página é pública e vai
   no link que a DSM manda ao cliente, então duas regras:

   · Nada que o sistema ainda não faça é dito como feito. Onde a
     resposta é "não nesta versão", ela diz isso.
   · O que depende de proposta (preço, prazo, hospedagem) não leva
     número: a resposta diz que a DSM detalha na proposta.
   ============================================================ */

export interface Pergunta {
  id: string;
  pergunta: string;
  resposta: string;
}

export interface SecaoPerguntas {
  id: string;
  titulo: string;
  perguntas: Pergunta[];
}

export const PERGUNTAS: SecaoPerguntas[] = [
  {
    id: 'sistema',
    titulo: 'O sistema',
    perguntas: [
      {
        id: 'o-que-e',
        pergunta: 'O que é o Safra LIMS?',
        resposta: 'É o sistema de gestão do laboratório de análises agronômicas, da DSM Tecnologia Científica. Ele acompanha cada amostra do balcão ao laudo: recepção, etiquetas, planilhas da bancada, resultados, revisão do responsável técnico, laudo e arquivo da contraprova. Vem com 16 grupos de análise, de solo e foliar a fertilizantes, corretivos, água, sementes e bromatologia.',
      },
      {
        id: 'instalar',
        pergunta: 'Precisa instalar alguma coisa?',
        resposta: 'Não. Funciona no navegador (Chrome ou Edge), em qualquer computador com internet. Cada pessoa entra com o próprio usuário e vê só o que o papel dela permite: a recepção não mexe em resultado, o analista não libera laudo.',
      },
      {
        id: 'celular',
        pergunta: 'Funciona no celular ou no tablet?',
        resposta: 'Abre, e o menu se ajusta à tela, mas o sistema foi pensado para o computador da recepção e da bancada, onde se digita e se imprime.',
      },
      {
        id: 'internet',
        pergunta: 'Funciona sem internet?',
        resposta: 'Não. Os dados ficam num banco central, e é isso que deixa a recepção, a bancada e o responsável técnico trabalhando nas mesmas informações ao mesmo tempo.',
      },
      {
        id: 'dados',
        pergunta: 'Onde ficam os dados? É seguro?',
        resposta: 'Num banco de dados na nuvem. Cada pessoa entra com o próprio login, e as regras de acesso ficam no próprio banco: cada papel só vê e grava o que pode, e a regra de que quem lança o resultado não o libera também é travada ali. Onde fica o servidor e como é feita a cópia de segurança, a DSM detalha na proposta.',
      },
      {
        id: 'unidades',
        pergunta: 'Atende mais de um laboratório ou filial?',
        resposta: 'Sim. O sistema trabalha com unidades: cada laboratório ou filial tem a sua, e quem tem acesso troca de unidade sem sair do sistema.',
      },
      {
        id: 'ajuda',
        pergunta: 'Tem ajuda dentro do sistema?',
        resposta: 'Tem. O botão Ajuda, no canto da tela, explica o caminho de cada tarefa: como protocolar um pedido, imprimir etiquetas, lançar resultados ou liberar um laudo.',
      },
    ],
  },
  {
    id: 'rotina',
    titulo: 'A rotina do laboratório',
    perguntas: [
      {
        id: 'entrada',
        pergunta: 'Como a amostra entra no sistema?',
        resposta: 'Pela Recepção: escolhe-se o cliente pela busca (nome, código, CNPJ ou cidade), o grupo de análise e a quantidade de amostras. As análises mais pedidas já vêm marcadas, cada amostra ganha o seu número e o protocolo do pedido sai na hora, com data e hora, para entregar ao cliente no balcão.',
      },
      {
        id: 'etiquetas',
        pergunta: 'As etiquetas têm código de barras?',
        resposta: 'Sim, em Code128. Saem em folha A4 (3×8 ou 2×7) ou em impressora térmica de 50×25 mm, de uma a quatro por amostra. Ficam separadas por dia de entrada, e as que já foram impressas aparecem em verde, com a data e a hora.',
      },
      {
        id: 'leitor',
        pergunta: 'Precisa de leitor de código de barras especial?',
        resposta: 'Não. Um leitor USB comum, desses que funcionam como teclado, lê a etiqueta. Na tela de resultados, basta bipar o copo para achar a amostra.',
      },
      {
        id: 'planilhas',
        pergunta: 'Dá para usar as nossas planilhas de bancada?',
        resposta: 'Sim. Os formulários de cada setor entram no sistema no formato que a bancada já usa e saem impressos em branco ou com as amostras da corrida. Na implantação, a DSM pede as planilhas de vocês.',
      },
      {
        id: 'formulas',
        pergunta: 'E as nossas fórmulas?',
        resposta: 'Ficam cadastradas no sistema. O analista digita a leitura do equipamento (transmitância, volume gasto, peso) e a fórmula do laboratório faz a conta. Se a curva mudar, o laboratório ajusta o número no cadastro, sem programação. A leitura fica gravada junto com o resultado.',
      },
      {
        id: 'equipamento',
        pergunta: 'O sistema lê direto do equipamento?',
        resposta: 'Hoje a leitura é digitada ou importada. A importação traz os resultados do arquivo que o equipamento exporta (Excel, CSV ou texto, ou colados de uma planilha), com um modelo salvo para cada aparelho.',
      },
      {
        id: 'erro',
        pergunta: 'E se o analista digitar errado?',
        resposta: 'Na análise de solo, o sistema confere na hora: cálcio ou magnésio fora do esperado pede para repetir; pH, CTC, V% ou alumínio incoerentes pedem para conferir. Depois, o responsável técnico revisa antes de liberar, e tudo o que cada pessoa fez fica registrado.',
      },
      {
        id: 'liberar',
        pergunta: 'Quem libera os resultados?',
        resposta: 'Só quem tem permissão, o responsável técnico, e nunca o resultado que ele mesmo lançou: nesse caso aparece um cadeado e outro responsável libera. É a segregação de funções que a ISO/IEC 17025 pede.',
      },
    ],
  },
  {
    id: 'laudo',
    titulo: 'O laudo',
    perguntas: [
      {
        id: 'modelo',
        pergunta: 'Dá para usar o nosso modelo de laudo, com a nossa logo?',
        resposta: 'Sim. Os modelos têm logotipo, cabeçalho e a ordem dos ensaios, e são montados a partir do laudo que o laboratório já usa. Cada matriz pode ter o seu.',
      },
      {
        id: 'interpretacao',
        pergunta: 'O laudo traz interpretação e recomendação?',
        resposta: 'Sim. Interpretação por faixa (baixo, médio, alto) para cada elemento e, no solo, recomendação de calagem e adubação pelas tabelas da 5ª Aproximação (CFSEMG), do Boletim 100 (IAC) e do Cerrado.',
      },
      {
        id: 'assinatura',
        pergunta: 'Como o laudo é assinado?',
        resposta: 'O responsável técnico assina dentro do sistema, com o próprio usuário, e o nome e o registro no conselho dele saem no laudo. Assinatura com certificado digital ICP-Brasil não está nesta versão.',
      },
      {
        id: 'envio',
        pergunta: 'Como o laudo chega ao cliente?',
        resposta: 'Sai em PDF, com o número do laudo, pronto para enviar ao cliente.',
      },
    ],
  },
  {
    id: 'qualidade',
    titulo: 'Qualidade e ISO/IEC 17025',
    perguntas: [
      {
        id: 'acreditado',
        pergunta: 'O sistema é acreditado na ISO/IEC 17025?',
        resposta: 'Quem é acreditado é o laboratório, pela Cgcre/Inmetro, não o software. O sistema ajuda a cumprir o que a norma pede: quem lança não libera, rastreabilidade de cada passo, equipamentos com calibração, controle de qualidade, proficiência e auditoria.',
      },
      {
        id: 'controle',
        pergunta: 'Tem controle de qualidade?',
        resposta: 'Sim. Carta de Levey-Jennings com as regras de Westgard no controle interno, e as rodadas de proficiência (PAQLF/Embrapa, IAC) com z, z′ e En calculados.',
      },
      {
        id: 'equipamentos',
        pergunta: 'Controla equipamentos e reagentes?',
        resposta: 'Sim. Equipamentos com calibração, verificação e manutenção preventiva; reagentes por lote e validade, com nível mínimo e os produtos controlados pela Polícia Federal e pelo Exército.',
      },
      {
        id: 'auditoria',
        pergunta: 'Fica registrado quem fez o quê?',
        resposta: 'Sim. A auditoria guarda quem fez, o quê e quando, e exporta em planilha (CSV).',
      },
      {
        id: 'contraprova',
        pergunta: 'E a contraprova?',
        resposta: 'Depois da análise, a amostra vai para o arquivo, numa caixa por matriz e por dia de entrada, e o sistema mostra até quando cada caixa fica guardada: por exemplo, 90 dias para solo e 30 para foliar. O descarte é registrado por caixa.',
      },
    ],
  },
  {
    id: 'implantacao',
    titulo: 'Implantação e custo',
    perguntas: [
      {
        id: 'como',
        pergunta: 'Como é a implantação?',
        resposta: 'Em quatro etapas: levantamento, configuração, treinamento e início da operação. No levantamento, o laboratório passa as análises, os métodos, as planilhas de cada setor, os modelos de laudo e os equipamentos; o prazo sai daí, porque depende do tamanho do laboratório.',
      },
      {
        id: 'custo',
        pergunta: 'Quanto custa?',
        resposta: 'Depende do tamanho do laboratório e do que entra na implantação. A DSM faz o levantamento e manda a proposta.',
      },
      {
        id: 'historico',
        pergunta: 'Dá para trazer o histórico do sistema atual?',
        resposta: 'É avaliado no levantamento, porque depende de como os dados estão hoje. O sistema já importa planilhas em Excel e CSV.',
      },
      {
        id: 'financeiro',
        pergunta: 'Tem financeiro e nota fiscal?',
        resposta: 'Esta fase cuida do fluxo técnico, do balcão ao laudo; financeiro e nota fiscal ficam para uma fase seguinte. O protocolo já calcula o valor do pedido pela tabela de preços do laboratório.',
      },
      {
        id: 'testar',
        pergunta: 'Posso testar antes de decidir?',
        resposta: 'Pode. O endereço safra-lims.vercel.app abre uma demonstração com um laboratório fictício. O que você testar fica só no seu navegador, e o botão Recomeçar a demonstração, no menu do seu nome, volta tudo ao começo.',
      },
    ],
  },
];
