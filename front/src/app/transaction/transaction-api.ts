import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export type TransactionKind =
  | 'DEBIT_CARD'
  | 'PIX_SENT'
  | 'PIX_RECEIVED'
  | 'PIX_RETURNED'
  | 'TRANSFER_SENT'
  | 'TRANSFER_RECEIVED'
  | 'BILL_PAYMENT'
  | 'INVESTMENT_YIELD'
  | 'OTHER';

export interface Transaction {
  id: number;
  /** data do lancamento, "2026-08-03" */
  date: string;
  purchaseDate: string | null;
  kind: TransactionKind;
  description: string;
  counterparty: string | null;
  /** negativo = saida */
  amount: number;
  categoryId: number | null;
  categorySource: 'AUTO' | 'RULE' | 'MANUAL' | null;
  extraordinary: boolean;
  /** favorecido normalizado (chave das regras); null sem favorecido */
  counterpartyKey: string | null;
  /** falso para favorecido generico/pessoa: melhor corrigir item a item */
  rememberByDefault: boolean;
  /** anotacao do usuario ("aula de bateria") */
  note: string | null;
  /** nome dado pelo usuario a esta transacao ("Churrasco"); null se nao ha */
  title: string | null;
  /** o nome para a tela: o dado pelo usuario, o apelido do favorecido ou o do extrato */
  name: string;
  /** o nome sem o dado pelo usuario: o apelido ou o do extrato */
  payeeName: string;
  /** o que o extrato diz: favorecido, descricao ou "Rendimento da aplicacao" */
  originalName: string;
  nameSource: 'MANUAL' | 'RULE' | 'NICKNAME' | 'ORIGINAL';
  /** favorecido cadastrado; null se a chave nao tem cadastro */
  payeeId: number | null;
  /** favorecido generico (PIX Marketplace): sem categoria padrao */
  genericPayee: boolean;
  /** as linhas do extrato desta movimentacao, como sairam do PDF; null se nao guardado */
  rawText: string | null;
  /**
   * a regra que esta transacao segue (ADR-0012): a que da a categoria, senao a do nome,
   * senao a do extraordinario; null se nenhuma casa
   */
  matchedRule: Rule | null;
  /** a regra que da o nome, quando nao e a mesma de `matchedRule` */
  nameRuleId: number | null;
}

/** Como uma condicao de texto compara (sempre pela forma normalizada, sem acento). */
export type TextOp = 'IS' | 'CONTAINS' | 'STARTS_WITH';

/**
 * Uma regra (ADR-0012): condicoes que precisam casar todas e o que ela da. Valores sem
 * sinal; textos ja normalizados (maiusculas, sem acento).
 */
export interface Rule {
  id: number | null;
  /** menor vale antes */
  priority: number | null;
  enabled: boolean | null;
  /** favorecido cadastrado (todos os nomes do extrato dele); null = qualquer */
  payeeId: number | null;
  counterpartyOp: TextOp | null;
  counterpartyText: string | null;
  descriptionOp: TextOp | null;
  descriptionText: string | null;
  /** tipos aceitos; null ou vazio = qualquer */
  kinds: TransactionKind[] | null;
  direction: 'IN' | 'OUT' | null;
  amountMin: number | null;
  amountMax: number | null;
  /** dia do mes do lancamento */
  dayMin: number | null;
  dayMax: number | null;
  title: string | null;
  categoryId: number | null;
  extraordinary: boolean | null;
  /** so na leitura: quantas transacoes seguem a regra */
  matchCount?: number | null;
}

/**
 * A condicao da regra da sidebar. A direcao e sempre a da transacao (o backend poe).
 * `byPayee` = "e o favorecido desta transacao"; sem ele, `counterpartyOp` compara o nome do
 * extrato (ou, nulo, qualquer favorecido).
 */
export interface RuleCondition {
  byPayee: boolean;
  counterpartyOp: TextOp | null;
  counterpartyText: string | null;
  descriptionOp: TextOp | null;
  descriptionText: string | null;
  kinds: TransactionKind[] | null;
  amountMin: number | null;
  amountMax: number | null;
  dayMin: number | null;
  dayMax: number | null;
}

/**
 * A regra da sidebar como a API recebe: condicao, resultado e, saindo da previa, as manuais
 * que passam a segui-la (`adopt`) e a regra logo abaixo da qual ela entra (`aboveRuleId`).
 */
export type RuleRequest = RuleCondition & {
  title: string | null;
  categoryId: number | null;
  extraordinary: boolean;
  adopt?: number[];
  aboveRuleId?: number | null;
};

/** Uma transacao que a mudanca no cadastro muda. */
export interface PreviewChange {
  transactionId: number;
  date: string;
  amount: number;
  originalName: string;
  nameBefore: string;
  nameAfter: string;
  categoryBefore: number | null;
  categoryAfter: number | null;
  extraordinaryBefore: boolean;
  extraordinaryAfter: boolean;
  /** fica sem categoria: volta para a revisao */
  pendingAfter: boolean;
}

/** Uma regra existente e quantas transacoes ela perde (ou continua pegando). */
export interface PreviewRuleCount {
  ruleId: number;
  priority: number;
  /** "Beltrano · saída · R$ 55 → Futebol" */
  label: string;
  count: number;
}

/** Uma transacao escolhida a mao que a regra casa (nao muda, a nao ser que seja adotada). */
export interface PreviewManual {
  transactionId: number;
  date: string;
  amount: number;
  name: string;
  categoryId: number | null;
  extraordinary: boolean;
}

/** A previa de uma mudanca no cadastro (ADR-0012, item 5). */
export interface RulePreview {
  /** a regra simulada (-1 = nova); null ao mexer so no favorecido */
  draftId: number | null;
  changes: PreviewChange[];
  /** regras que perdem transacoes para esta */
  takenFrom: PreviewRuleCount[];
  /** regras acima que continuam pegando transacoes que esta casaria */
  shadowedBy: PreviewRuleCount[];
  manual: PreviewManual[];
  /** quantas transacoes a regra casa, mudem ou nao (0 ao mexer so no favorecido) */
  matchCount: number;
}

/** Onde vale o nome: so nesta transacao ou como apelido do favorecido. */
export type NameScope = 'ONLY_THIS' | 'PAYEE';

/** Uma linha de anotacao ja entendida ("390 aula de bateria"). */
export interface NoteLine {
  line: string;
  amount: number;
  date: string | null;
  text: string;
}

/** Resultado de colar as anotacoes do mes. */
export interface NotesResult {
  attached: { note: NoteLine; transaction: Transaction }[];
  /** bate com mais de uma transacao: o usuario escolhe */
  ambiguous: { note: NoteLine; candidates: Transaction[] }[];
  unmatched: NoteLine[];
  invalidLines: string[];
}

/** Categoria de topo; o total e a soma das `parts`. */
export interface CategoryGroup {
  /** null = "Sem categoria" */
  categoryId: number | null;
  name: string;
  total: number;
  totalWithoutExtraordinary: number;
  parts: CategoryPart[];
}

/** Subcategoria dentro do grupo. */
export interface CategoryPart {
  /** null = "Geral" (categorizado so na categoria de topo) */
  subcategoryId: number | null;
  name: string;
  total: number;
  totalWithoutExtraordinary: number;
  transactions: Transaction[];
}

export interface MonthSummary {
  period: string;
  spent: number;
  spentWithoutExtraordinary: number;
  income: number;
  /** entradas - gasto total (com extraordinarios) */
  balance: number;
  pendingCount: number;
  categories: CategoryGroup[];
  incomes: Transaction[];
}

export const KIND_LABELS: Record<TransactionKind, string> = {
  DEBIT_CARD: 'Débito',
  PIX_SENT: 'Pix',
  PIX_RECEIVED: 'Pix recebido',
  PIX_RETURNED: 'Pix devolvido',
  TRANSFER_SENT: 'TED',
  TRANSFER_RECEIVED: 'TED',
  BILL_PAYMENT: 'Boleto',
  INVESTMENT_YIELD: 'Rendimento',
  OTHER: 'Outro',
};

/** O nome da transacao na tela: o dado pelo usuario ou o que o extrato diz. */
export function payee(t: Transaction): string {
  return t.name;
}

/** O que o extrato diz (favorecido): e a ele que as regras se referem. */
export function originalName(t: Transaction): string {
  return t.originalName;
}

/** O favorecido do extrato quando a transacao tem outro nome, para mostrar menor; senao null. */
export function renamedFrom(t: Transaction): string | null {
  return t.name !== t.originalName ? t.originalName : null;
}

/** O nome do favorecido: o apelido ou o do extrato (sem o nome dado a transacao). */
export function payeeName(t: Transaction): string {
  return t.payeeName;
}

/** Tamanho maximo do nome (igual ao backend). */
export const MAX_TITLE_LENGTH = 60;

/** Cliente HTTP de `/api/transactions`. */
@Injectable({ providedIn: 'root' })
export class TransactionApi {
  private readonly http = inject(HttpClient);

  /** Todas as transacoes do mes, em ordem de data. */
  list(period: string): Observable<Transaction[]> {
    return this.http.get<Transaction[]>('/api/transactions', { params: new HttpParams().set('period', period) });
  }

  /**
   * O que salvar a regra faria, sem gravar (ADR-0012): sem condicao alem do favorecido, o
   * padrao dele (`title` vira apelido, `categoryId` categoria padrao); senao, a regra.
   */
  previewRule(id: number, rule: RuleRequest): Observable<RulePreview> {
    return this.http.post<RulePreview>(`/api/transactions/${id}/rule/preview`, rule);
  }

  /** A regra da sidebar: cria a partir desta transacao (a direcao e a dela) ou edita a que ela segue. */
  addRule(id: number, rule: RuleRequest): Observable<{ changed: number; batchId: number | null }> {
    return this.http.post<{ changed: number; batchId: number | null }>(`/api/transactions/${id}/rule`, rule);
  }

  /**
   * A correcao da sidebar numa chamada so (um lote so no historico): `name` null nao mexe
   * no nome; `categoryId` null nao mexe na categoria.
   */
  correct(
    id: number,
    correction: {
      name: string | null;
      nameScope: NameScope;
      categoryId: number | null;
      extraordinary: boolean;
      updateRule: boolean;
    },
  ): Observable<{ changed: number; batchId: number | null }> {
    return this.http.post<{ changed: number; batchId: number | null }>(`/api/transactions/${id}/correction`, correction);
  }

  /** Associa as anotacoes coladas as transacoes do mes, pelo valor (e data). */
  attachNotes(period: string, text: string): Observable<NotesResult> {
    return this.http.post<NotesResult>(`/api/notes/${period}`, { text });
  }

  /** Define a anotacao de uma transacao (vazia remove). */
  setNote(id: number, note: string): Observable<Transaction> {
    return this.http.put<Transaction>(`/api/transactions/${id}/note`, { note });
  }

  summary(period: string): Observable<MonthSummary> {
    return this.http.get<MonthSummary>('/api/transactions/summary', {
      params: new HttpParams().set('period', period),
    });
  }
}
