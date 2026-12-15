import { Component, computed, effect, inject, signal, untracked } from '@angular/core';

import { HistoryApi } from '../api/history-api';
import { ChangeSet } from '../api/types';
import { formatDateTime, maskAmounts } from '../shared/format';
import { PAGE_SIZE, clampPage, pageCount, urlPage } from '../shared/pagination';
import { EmptyState } from '../shared/ui/empty-state';
import { Pagination } from '../shared/ui/pagination';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { canUndo, causeLabel, causeTone } from '../shared/history';
import { UndoService } from '../shared/undo';
import { Viewport } from '../shared/viewport';

/**
 * A seção Histórico do Sistema (ADR-0016; a antiga tela Atividade): o que o app, o banco e você mudaram, alteração a alteração, do mais novo para
 * o mais velho. Cada alteração é uma ação (uma revisão, uma correção, juntar ou separar, uma
 * sincronização) com quantas coisas ela mudou. Dá para desfazer qualquer decisão que não tenha
 * sido mexida depois (desfazer um desfazer é refazer); o que veio do banco não se desfaz.
 */
@Component({
  selector: 'app-history-section',
  imports: [EmptyState, Tag, Skeleton, Pagination],
  templateUrl: './history-section.html',
  styleUrl: './history-section.css',
})
export class HistorySection {
  private readonly api = inject(HistoryApi);
  /** no celular, o que a lista estreita esconde volta na linha de baixo (.phone-line) */
  protected readonly phone = inject(Viewport).phone;
  private readonly undoService = inject(UndoService);

  protected readonly changeSets = signal<ChangeSet[]>([]);
  protected readonly loading = signal(true);
  protected readonly total = signal(0);
  private readonly url = urlPage();
  /** A página aberta (`?pagina=`), limitada ao que existe. */
  protected readonly page = computed(() => clampPage(this.url.page(), pageCount(this.total())));
  /**
   * A alteração mais nova quando a lista foi aberta: as alterações feitas depois (um desfazer) não empurram as
   * páginas. Na primeira página, que começa no topo, o desfazer aparece e o limite se renova.
   */
  private anchor: number | null = null;
  /** As alterações agrupadas por dia ("sex., 02/10"), na ordem. */
  protected readonly days = computed(() => {
    const groups: { day: string; items: ChangeSet[] }[] = [];
    for (const b of this.changeSets()) {
      const day = new Date(b.at).toLocaleDateString('pt-BR', { weekday: 'short', day: '2-digit', month: '2-digit' });
      const last = groups.at(-1);
      if (last && last.day === day) {
        last.items.push(b);
      } else {
        groups.push({ day, items: [b] });
      }
    }
    return groups;
  });

  protected readonly causeLabel = causeLabel;
  protected readonly causeTone = causeTone;
  protected readonly canUndo = canUndo;
  protected readonly mask = maskAmounts;

  constructor() {
    // carrega de novo a cada troca de página (também pelo voltar e avançar do navegador)
    effect(() => {
      const page = this.url.page();
      untracked(() => this.load(page));
    });
  }

  protected goTo(page: number): void {
    this.url.go(page);
    window.scrollTo?.({ top: 0 });
  }

  /** O botão: desfazer um desfazer é refazer. */
  protected undoLabel(b: ChangeSet): string {
    return b.cause === 'UNDO' ? 'Refazer' : 'Desfazer';
  }

  /** Desfaz a alteração (ou refaz, se ela é um desfazer); conflito aparece no aviso. */
  protected undo(b: ChangeSet): void {
    this.undoService.undo(b.id, () => this.load(this.page()));
  }

  /** Carrega a página pedida; se a URL passou do fim, vai para a última. */
  private load(wanted: number): void {
    const upTo = wanted === 1 ? null : this.anchor;
    this.api.changeSets({ limit: PAGE_SIZE, offset: (wanted - 1) * PAGE_SIZE, upTo }).subscribe((result) => {
      if (upTo === null) this.anchor = result.newest;
      this.total.set(result.total);
      const last = pageCount(result.total);
      if (wanted > last) {
        this.url.go(last);
        return;
      }
      this.changeSets.set(result.changeSets);
      this.loading.set(false);
    });
  }

  protected time(iso: string): string {
    return formatDateTime(iso).split(' às ')[1] ?? '';
  }

  protected counts(b: ChangeSet): string {
    return b.changeCount === 1 ? '1 mudança' : `${b.changeCount} mudanças`;
  }
}
