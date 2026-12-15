import { Component, DOCUMENT, DestroyRef, computed, effect, inject, signal } from '@angular/core';
import { Location } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';

import { CATALOGS, PHONE_TABS, VIEWS } from './shared/navigation';
import { SyncService } from './shared/sync';
import { OverviewStore } from './shared/overview-store';
import { TodoItem } from './shared/todo';
import { formatDateTime } from './shared/format';
import { PrivacyToggle } from './shared/privacy';
import { ToastHost } from './shared/toast';
import { AppMode } from './system/app-mode';
import { UpdateNotice } from './system/update-notice';
import { UpdatePanel } from './system/update-panel';
import { UpdateStore } from './shared/update-store';
import { RuleDialog } from './rule/rule-dialog';
import { SidePanels } from './shared/side-panels';
import { ShellUpdateNotice, ShellUpdateStore } from './shared/sw-update';
import { watchStandalone } from './shared/standalone';
import { EmptyState } from './shared/ui/empty-state';
import { TransactionDrawer } from './transaction/transaction-drawer';
import { Viewport } from './shared/viewport';
import { TabBar, TabItem } from './shared/ui/tab-bar';
import { TopBar } from './shared/ui/top-bar';

/** As telas por mês (`/<tela>/<mês>`): no celular, o seletor de mês fica no topo. */
const BY_MONTH = new Set(['mes', 'transacoes', 'recorrentes', 'tendencias']);
/** As que, sem mês na URL, abrem no último mês com dado (`OverviewStore.lastMonth`). */
const LAST_MONTH_BY_DEFAULT = new Set(['mes', 'transacoes']);

/** As telas que são aba no celular: as outras mostram o ‹ no topo. */
const TAB_SCREENS = new Set(PHONE_TABS.map((t) => t.path.slice(1)));

/** Um id da query (`?favorecido=3`): como as Transações o leem, só inteiro positivo vale. */
function idParam(value: string | null): boolean {
  const id = Number(value);
  return value !== null && Number.isInteger(id) && id > 0;
}

/**
 * Casca do app: barra lateral (as Visões e os Cadastros, o "A fazer", sincronizar, versão nova e a
 * engrenagem do Sistema; ADR-0027, item 2) + conteúdo. No celular (`Viewport.phone`, #627), a barra
 * lateral sai: o topo tem o seletor de mês compacto e o olho, e embaixo ficam as abas Mês, Revisar
 * (com o número de pendências) e Explorar (com um ponto quando há versão nova).
 * A revisão (`/revisar/...`) é imersiva: ocupa a tela toda, sem a barra lateral. `?atualizacao=1`
 * (o item da bandeja) abre o painel da atualização. Sem resposta do Cofre na primeira carga, mostra
 * "Não consegui falar com o Cofre" no lugar das telas; a casca nova do app instalável avisa no topo
 * (ADR-0023, item 1).
 */
@Component({
  selector: 'app-root',
  imports: [
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    TransactionDrawer,
    RuleDialog,
    ToastHost,
    PrivacyToggle,
    UpdateNotice,
    UpdatePanel,
    ShellUpdateNotice,
    EmptyState,
    TabBar,
    TopBar,
  ],
  host: { '[class.with-tabs]': 'phone() && !immersive()' },
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  private readonly router = inject(Router);
  private readonly location = inject(Location);
  protected readonly overview = inject(OverviewStore);
  protected readonly syncService = inject(SyncService);
  private readonly update = inject(UpdateStore);
  private readonly shellUpdate = inject(ShellUpdateStore);
  private readonly panels = inject(SidePanels);
  protected readonly mode = inject(AppMode);

  protected readonly immersive = signal(false);
  protected readonly phone = inject(Viewport).phone;
  /** o caminho aberto, sem a query, e se a lista vale sem período (Transações de um favorecido ou de uma conta) */
  private readonly path = signal('');
  private readonly allDates = signal(false);

  protected readonly views = VIEWS;
  protected readonly catalogs = CATALOGS;

  protected readonly when = formatDateTime;

  /** As pendências de todos os meses (o número do "A fazer"), na aba Revisar; zero some. */
  private readonly toReview = computed(() => (this.overview.overview()?.toReview ?? []).reduce((sum, r) => sum + r.count, 0));
  /** Versão nova: a casca nova baixada no aparelho ou o Cofre novo para instalar no PC. */
  private readonly newVersion = computed(() => this.shellUpdate.ready() || !!this.update.available());

  protected readonly tabs = computed<TabItem[]>(() =>
    PHONE_TABS.map((t) => ({
      ...t,
      count: t.icon === 'review' ? this.toReview() : 0,
      dot: t.icon === 'explore' && this.newVersion(),
      dotLabel: 'versão nova disponível',
    })),
  );

  /**
   * O seletor de mês do topo: nas telas por mês, a base e o mês aberto. Sem mês na URL, o Mês e as Transações abrem no
   * último com dado; Tendências e Recorrentes escolhem o mês pela resposta delas, e aí o seletor fica na tela.
   */
  /** Fora das abas (as telas que o Explorar abre), o topo tem o ‹. */
  protected readonly backable = computed(() => !TAB_SCREENS.has(this.path().split('/').filter(Boolean)[0] ?? ''));
  /**
   * Quantas entradas do histórico esta carga empilhou (a navegação que troca a URL não conta; o voltar desempilha):
   * com mais de uma, o ‹ volta pelo histórico, sem sair do Cofre.
   */
  private depth = 0;

  protected readonly month = computed(() => {
    const [screen, period] = this.path().split('/').filter(Boolean);
    if (!BY_MONTH.has(screen) || this.allDates() || (!period && !LAST_MONTH_BY_DEFAULT.has(screen))) {
      return { base: null, current: null, prefix: '' };
    }
    return { base: '/' + screen, current: period ?? this.overview.lastMonth(), prefix: screen === 'tendencias' ? 'até' : '' };
  });

  constructor() {
    this.overview.refresh();
    this.update.start();
    this.shellUpdate.start();
    const doc = inject(DOCUMENT);
    inject(DestroyRef).onDestroy(watchStandalone(doc));
    // o CSS do celular (styles/phone.css) vale sob a marca, lida do mesmo sinal da casca
    effect(() => doc.documentElement.toggleAttribute('data-phone', this.phone()));
    this.mode.load();
    let path = '';
    this.router.events
      .pipe(
        filter((e) => e instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe(() => {
        // mudar de tela fecha o painel lateral, qualquer um (#356); paginar ou trocar o filtro (só a query) não
        const nav = this.router.lastSuccessfulNavigation();
        if (nav?.trigger === 'popstate') {
          this.depth = Math.max(1, this.depth - 1);
        } else if (!nav?.extras.replaceUrl || this.depth === 0) {
          this.depth++;
        }
        const now = this.router.url.split(/[?#]/)[0];
        if (now !== path) {
          path = now;
          this.panels.close();
        }
        this.path.set(now);
        const query = this.router.parseUrl(this.router.url).queryParamMap;
        this.allDates.set(now.startsWith('/transacoes') && (idParam(query.get('favorecido')) || idParam(query.get('conta'))));
        this.immersive.set(this.router.url.startsWith('/revisar'));
        if (this.router.parseUrl(this.router.url).queryParamMap.has('atualizacao')) {
          // a abertura pela bandeja não é de quem clicou: sem a transição, como o favorecido aberto pela URL
          this.update.open(false);
          // consumido: fechar o painel e navegar não o reabre
          void this.router.navigate([], { queryParams: { atualizacao: null }, queryParamsHandling: 'merge', replaceUrl: true });
        }
      });
  }

  /**
   * O ‹ do topo: volta pelo histórico (ao Explorar, de onde a tela abriu); aberta direto, sem nada antes nesta carga,
   * leva ao Explorar.
   */
  protected back(): void {
    if (this.depth > 1) {
      this.location.back();
    } else {
      void this.router.navigateByUrl('/explorar');
    }
  }

  protected openTask(task: TodoItem): void {
    if (task.kind === 'more') {
      this.overview.allReviews.update((all) => !all);
      return;
    }
    void this.router.navigate(task.route, { fragment: task.fragment });
  }
}
