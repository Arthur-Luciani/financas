import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { Observable, map, of, switchMap } from 'rxjs';

import { AccountStore } from '../account/account-store';
import { ClassificationApi, PayeeChange } from '../api/classification-api';
import { apiMessage } from '../api/errors';
import { Account, PayeeEntry, PayeeIdentifier, RuleEntry } from '../api/types';
import { UndoService } from '../history/undo';
import { OverviewStore } from '../overview/overview-store';
import { formatDayMonth, formatMoney } from '../shared/format';
import { ChipOption, Chips } from '../shared/ui/chips';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { SearchField } from '../shared/ui/search-field';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { Tip } from '../shared/ui/tip';
import { MAX_TITLE_LENGTH } from '../transaction/correction';

type Filter = 'all' | 'registered' | 'suggested';

interface Draft {
  nickname: string;
  /** '' = sem categoria padrão */
  accountId: string;
  self: boolean;
}

const IDENTIFIER_LABELS: Record<PayeeIdentifier['kind'], string> = {
  DOCUMENT: 'Documento',
  ACCOUNT: 'Conta',
  NAME: 'Nome',
};

/**
 * Tela Favorecidos (ADR-0008, com a conta padrão do ADR-0014, item 7): ver e ajustar o cadastro —
 * apelido, conta padrão (uma categoria ou uma conta sua), "sou eu", as regras que têm o favorecido
 * como condição (só para ver; editar é na tela Regras) — e juntar ou separar identificadores (nomes,
 * documento, conta). O caminho normal continua sendo a sidebar e a revisão; aqui é para conferir e
 * consertar. Um nome sem cadastro vira favorecido na primeira vez que algo é salvo.
 */
@Component({
  selector: 'app-payees-page',
  imports: [RouterLink, PageHeader, SearchField, Chips, EmptyState, Tag, Tip, Money, Skeleton],
  templateUrl: './payees-page.html',
  styleUrl: './payees-page.css',
})
export class PayeesPage {
  private readonly api = inject(ClassificationApi);
  private readonly undoService = inject(UndoService);
  private readonly overview = inject(OverviewStore);
  protected readonly accounts = inject(AccountStore);

  protected readonly entries = signal<PayeeEntry[]>([]);
  private readonly rules = signal<Map<number, RuleEntry>>(new Map());
  protected readonly loading = signal(true);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly query = signal('');
  protected readonly filter = signal<Filter>('all');
  /** linha aberta (o id muda ao cadastrar: a chave é o nome) */
  protected readonly openKey = signal<string | null>(null);
  protected readonly draft = signal<Draft | null>(null);

  protected readonly filters = computed<ChipOption<Filter>[]>(() => [
    { id: 'all', label: 'Todos' },
    { id: 'registered', label: 'Cadastrados' },
    { id: 'suggested', label: 'Juntar?', count: this.suggestedCount() },
  ]);

  protected readonly rows = computed(() => {
    const q = this.query().trim().toLowerCase();
    const f = this.filter();
    return this.entries().filter((e) => {
      if (f === 'registered' && e.id === null) return false;
      if (f === 'suggested' && e.mergeSuggestions.length === 0) return false;
      if (!q) return true;
      return e.name.toLowerCase().includes(q) || e.identifiers.some((i) => i.value.toLowerCase().includes(q));
    });
  });
  protected readonly suggestedCount = computed(() => this.entries().filter((e) => e.mergeSuggestions.length > 0).length);

  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;
  protected readonly maxNickname = MAX_TITLE_LENGTH;
  protected readonly identifierLabel = (i: PayeeIdentifier) => IDENTIFIER_LABELS[i.kind];

  constructor() {
    this.accounts.ensureLoaded();
    this.load();
  }

  protected keyOf(e: PayeeEntry): string {
    return e.id === null ? 'name:' + e.name : 'id:' + e.id;
  }

  /** Os outros nomes com que aparece (quando o nome é apelido, ou há mais de um). */
  protected originals(e: PayeeEntry): string {
    return e.identifiers
      .filter((i) => i.kind === 'NAME' && i.value !== e.name)
      .map((i) => i.value)
      .join(' · ');
  }

  protected accountLabel(e: PayeeEntry): string {
    const label = e.defaultAccountId === null ? '' : this.accounts.label(e.defaultAccountId);
    return e.self ? (label ? `Sou eu · ${label}` : 'Sou eu') : label;
  }

  /** As suas contas que servem de conta padrão: não a das próprias transações (salvo a já escolhida, para aparecer). */
  protected ownOptions(e: PayeeEntry): Account[] {
    return this.accounts.options().own.filter((a) => !e.factAccountIds.includes(a.id) || a.id === e.defaultAccountId);
  }

  protected rulesOf(e: PayeeEntry): RuleEntry[] {
    const all = this.rules();
    return e.ruleIds.map((id) => all.get(id)).filter((r): r is RuleEntry => !!r);
  }

  protected toggle(e: PayeeEntry): void {
    const key = this.keyOf(e);
    if (this.openKey() === key) {
      this.close();
      return;
    }
    this.openKey.set(key);
    this.error.set(null);
    this.draft.set({
      nickname: e.nickname ?? '',
      accountId: e.defaultAccountId === null ? '' : String(e.defaultAccountId),
      self: e.self,
    });
  }

  protected close(): void {
    this.openKey.set(null);
    this.draft.set(null);
    this.error.set(null);
  }

  protected patch(change: Partial<Draft>): void {
    const d = this.draft();
    if (d) this.draft.set({ ...d, ...change });
  }

  protected changed(e: PayeeEntry, d: Draft): boolean {
    return (
      d.nickname.trim() !== (e.nickname ?? '') ||
      d.accountId !== (e.defaultAccountId === null ? '' : String(e.defaultAccountId)) ||
      d.self !== e.self
    );
  }

  protected save(e: PayeeEntry): void {
    const d = this.draft();
    if (!d || this.busy() || !this.changed(e, d)) return;
    const changes = {
      nickname: d.nickname.trim() || null,
      defaultAccountId: d.accountId === '' ? null : Number(d.accountId),
      self: d.self,
    };
    this.run(
      this.idFor(e).pipe(switchMap((id) => this.api.updatePayee(id, changes))),
      `Favorecido salvo: ${changes.nickname ?? e.name}`,
    );
  }

  /** Junta nesta linha o outro favorecido (ou o nome sem cadastro). */
  protected merge(e: PayeeEntry, other: { payeeId: number | null; name: string }): void {
    const what = other.payeeId === null ? { name: other.name } : { otherId: other.payeeId };
    this.run(this.idFor(e).pipe(switchMap((id) => this.api.mergePayee(id, what))), `Juntei ${other.name} em ${e.name}`);
  }

  protected separate(e: PayeeEntry, identifier: PayeeIdentifier): void {
    if (e.id === null) return;
    this.run(this.api.separatePayee(e.id, identifier), `Separei ${identifier.value} de ${e.name}`);
  }

  /** O id do cadastro; um nome sem cadastro é cadastrado agora. */
  private idFor(e: PayeeEntry): Observable<number> {
    return e.id !== null ? of(e.id) : this.api.createPayee({ name: e.name }).pipe(map((r) => r.payee.id));
  }

  private run(action: Observable<PayeeChange>, text: string): void {
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        this.undoService.offer(text, '', r.batchId, () => this.load());
        this.busy.set(false);
        this.close();
        this.overview.refresh();
        this.load();
      },
      error: (err) => {
        this.busy.set(false);
        this.error.set(apiMessage(err));
        // o cadastro pode ter sido criado antes do passo que falhou: a lista traz o id novo
        this.load();
      },
    });
  }

  private load(): void {
    this.api.payees().subscribe((list) => {
      this.entries.set(list);
      this.loading.set(false);
    });
    this.api.rules().subscribe((list) => this.rules.set(new Map(list.map((r) => [r.rule.id!, r]))));
  }
}
