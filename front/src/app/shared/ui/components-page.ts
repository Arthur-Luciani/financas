import { Component, Injectable, signal } from '@angular/core';
import { Observable, of } from 'rxjs';

import { ChipOption, Chips } from './chips';
import { Column, ColumnHead } from './column-head';
import { EmptyState } from './empty-state';
import { ExploreCard } from './explore-card';
import { FilterChip } from './filter-chip';
import { NoBankData } from './no-bank-data';
import { Money } from './money';
import { PageHeader } from './page-header';
import { Pagination } from './pagination';
import { SearchField } from './search-field';
import { SegmentOption, Segmented } from './segmented';
import { Tag, TagTone } from './tag';
import { Tip } from './tip';
import { PrivacyToggle } from '../privacy';
import { Dialog } from './dialog';
import { Popover } from './popover';
import { PanelPosition } from './panel-position';
import { SidePanel } from './side-panel';
import { Skeleton } from './skeleton';
import { UnsavedChoice } from './unsaved-choice';
import { CategoryPicker } from './category-picker';
import { PayeePicker } from './payee-picker';
import { RuleList } from './rule-list';
import { TabBar, TabItem } from './tab-bar';
import { TopBar } from './top-bar';
import { RuleEntry } from '../../api/types';
import { AccountStore } from '../../ledger/account-store';
import { AccountChange } from '../../api/ledger-api';
import { Account, NewAccount } from '../../api/types';

/**
 * No catálogo, o seletor mostra as categorias do livro, mas a que se cria fica só no cache da página (id negativo): experimentar
 * não grava nada no livro (e ela não entra na lista, que vem do servidor).
 */
@Injectable()
class CatalogAccounts extends AccountStore {
  private nextId = -1;

  override create(account: NewAccount): Observable<AccountChange> {
    const created: Account = {
      id: this.nextId--,
      name: account.name,
      klass: account.klass ?? this.get(account.parentId)?.klass ?? 'EXPENSE',
      type: account.type,
      category: true,
      parentId: account.parentId ?? null,
      position: 99,
      archived: false,
      system: null,
      openedOn: null,
      closedOn: null,
      institution: null,
      identification: null,
    };
    this.put([created]);
    return of({ account: created, changeSetId: null });
  }
}

/**
 * Catalogo dos componentes e tokens do Cofre (/componentes, fora do menu). Serve de
 * referencia ao montar uma tela nova: se algo nao esta aqui, vale criar aqui primeiro.
 */
@Component({
  selector: 'app-components-page',
  imports: [
    ColumnHead,
    PageHeader,
    Pagination,
    Chips,
    Segmented,
    Tag,
    Money,
    SearchField,
    Tip,
    EmptyState,
    ExploreCard,
    FilterChip,
    NoBankData,
    PrivacyToggle,
    Skeleton,
    SidePanel,
    PanelPosition,
    Dialog,
    Popover,
    CategoryPicker,
    PayeePicker,
    RuleList,
    UnsavedChoice,
    TabBar,
    TopBar,
  ],
  providers: [{ provide: AccountStore, useClass: CatalogAccounts }],
  templateUrl: './components-page.html',
  styleUrl: './components-page.css',
})
export class ComponentsPage {
  protected readonly colors = [
    ['--bg', 'Fundo'],
    ['--bg-sidebar', 'Menu'],
    ['--surface', 'Cartão'],
    ['--surface-sunk', 'Rebaixado'],
    ['--field', 'Campo'],
    ['--ink', 'Tinta'],
    ['--ink-body', 'Corpo'],
    ['--ink-soft', 'Suave'],
    ['--ink-muted', 'Apagado'],
    ['--ink-faint', 'Fraco'],
    ['--accent', 'Vinho'],
    ['--accent-soft', 'Vinho claro'],
    ['--brass', 'Latão'],
    ['--ok', 'Luminária'],
    ['--warn-bg', 'Atenção'],
    ['--extra-bg', 'Fora da rotina'],
    ['--error-bg', 'Erro'],
    ['--note-bg', 'Anotação'],
  ];

  protected readonly demoTabs: TabItem[] = [
    { path: '/mes', label: 'Mês', icon: 'month' },
    { path: '/revisar', label: 'Revisar', icon: 'review', count: 12 },
    { path: '/explorar', label: 'Explorar', icon: 'explore', dot: true, dotLabel: 'versão nova disponível' },
  ];

  protected readonly demoColumns: Column[] = [
    { label: 'Data' },
    { label: 'Descrição' },
    { label: 'Categoria', hide: 'narrow' },
    { label: 'Valor', end: true },
  ];
  /** as larguras de lista que o catálogo mostra lado a lado (a grade segue a da lista, não a da janela) */
  protected readonly demoWidths = [760, 600, 360];

  protected readonly tones: { tone: TagTone; label: string }[] = [
    { tone: 'neutral', label: '2 regras' },
    { tone: 'category', label: 'Hobbies › Futebol' },
    { tone: 'accent', label: 'Revisão' },
    { tone: 'ok', label: 'Entrada' },
    { tone: 'warn', label: 'Juntar?' },
    { tone: 'pending', label: 'Sem categoria' },
    { tone: 'extra', label: 'fora da rotina' },
    { tone: 'note', label: '📝 aula de bateria' },
    { tone: 'outline', label: 'sai junto' },
  ];

  protected readonly chipOptions: ChipOption[] = [
    { id: 'all', label: 'Todas' },
    { id: 'spending', label: 'Gastos' },
    { id: 'pending', label: 'Sem categoria' },
    { id: 'suggested', label: 'Juntar?', count: 2 },
  ];
  protected readonly panelOpen = signal(false);
  /** o que o exemplo de alteração não salva escolheu */
  protected readonly choice = signal<string | null>(null);
  /** a posição do exemplo de painel (0 a 4) */
  protected readonly demoAt = signal(1);
  protected readonly dialogOpen = signal(false);
  protected readonly popOpen = signal(false);
  /** a categoria escolhida no seletor de exemplo (as categorias são as do livro) */
  protected readonly category = signal<number | null>(null);
  protected readonly payee = signal<number | null>(null);
  /** as regras de exemplo da lista de regras (a ordem em que valem) */
  protected readonly demoRules: RuleEntry[] = [1, 2].map((id) => ({
    rule: {
      id,
      priority: id,
      enabled: true,
      payeeId: null,
      counterpartyOp: 'CONTAINS',
      counterpartyText: id === 1 ? 'PADARIA' : 'MERCADO',
      descriptionOp: null,
      descriptionText: null,
      channels: null,
      direction: 'OUT',
      amountMin: null,
      amountMax: null,
      dayMin: null,
      dayMax: null,
      accountId: null,
      document: null,
      title: null,
      counterAccountId: 2,
      extraordinary: false,
      createdAt: null,
      updatedAt: null,
    },
    label: id === 1 ? 'nome contém PADARIA · saída → Padaria' : 'nome contém MERCADO · saída → Mercado',
    followCount: id === 1 ? 4 : 0,
    lastMonth: id === 1 ? '2026-10' : null,
    position: id,
  }));

  protected readonly chip = signal('all');

  protected readonly softOptions: SegmentOption[] = [
    { id: 'daily', label: 'Dia a dia' },
    { id: 'all', label: 'Com fora da rotina' },
  ];
  protected readonly soft = signal('daily');

  protected readonly solidOptions: SegmentOption[] = [
    { id: 'only', label: 'Só esta' },
    { id: 'rule', label: 'Sempre para Pessoa A' },
  ];
  protected readonly solid = signal('only');
  protected readonly pageDemo = signal(4);

  protected readonly query = signal('');
  protected readonly toggleOn = signal(true);
  protected readonly extraOn = signal(false);
}
