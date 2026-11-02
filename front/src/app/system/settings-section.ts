import { Component, WritableSignal, computed, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Observable } from 'rxjs';

import { apiMessage } from '../api/errors';
import { OrderTestItem, SettingsApi } from '../api/settings-api';
import { OrderSettings, PluggySettings, SettingsTest } from '../api/types';
import { Tag } from '../shared/ui/tag';
import { AppMode } from './app-mode';

/** O que a demonstração responde a gravar e a testar (o back também recusa, com 409). */
export const DEMO_NOTICE = 'Na demonstração nada é gravado nem testado.';

/** Os campos de texto de um cartão e o segredo (que só vai, nunca volta). */
interface Card {
  /** o que o back tem gravado (sem o segredo) */
  saved: Record<string, string>;
  /** o que está no formulário */
  form: Record<string, string>;
  secret: string;
  loaded: boolean;
  busy: boolean;
  error: string | null;
  /** o último resultado de teste, com a chave do botão que o gerou */
  result: (SettingsTest & { key: string }) | null;
}

type CardSignal = WritableSignal<Card>;

function emptyCard(): Card {
  return { saved: {}, form: {}, secret: '', loaded: false, busy: false, error: null, result: null };
}

/**
 * A seção Configuração, no Sistema (#422, ADR-0044): o Pluggy, o Gmail e o modelo local, gravados e testados sem abrir
 * arquivo nenhum. O arquivo continua sendo a fonte (o back grava o `pluggy.properties` e o `email.properties`).
 * O segredo é só de escrita: o campo vem vazio, e vazio mantém o gravado. Testar usa o que está gravado, então fica
 * desligado com mudança não gravada.
 */
@Component({
  selector: 'app-settings-section',
  imports: [FormsModule, Tag],
  templateUrl: './settings-section.html',
  styleUrl: './settings-section.css',
})
export class SettingsSection {
  private readonly api = inject(SettingsApi);
  protected readonly demo = inject(AppMode).demo;
  protected readonly demoNotice = DEMO_NOTICE;

  protected readonly pluggy = signal<Card>(emptyCard());
  protected readonly gmail = signal<Card>(emptyCard());
  protected readonly model = signal<Card>(emptyCard());

  private readonly pluggyView = signal<PluggySettings | null>(null);
  private readonly ordersView = signal<OrderSettings | null>(null);

  protected readonly fromEnvironment = computed(() => this.pluggyView()?.fromEnvironment === true);
  protected readonly pluggyFile = computed(() => this.pluggyView()?.file ?? '');
  protected readonly ordersFile = computed(() => this.ordersView()?.file ?? '');
  protected readonly pluggySecret = computed(() => this.pluggyView()?.secretConfigured === true);
  protected readonly gmailSecret = computed(() => this.ordersView()?.passwordConfigured === true);

  constructor() {
    this.api.pluggy().subscribe({
      next: (v) => this.applyPluggy(v),
      error: (e) => this.pluggy.update((c) => ({ ...c, error: apiMessage(e) })),
    });
    this.api.orders().subscribe({
      next: (v) => this.applyOrders(v),
      error: (e) => {
        this.gmail.update((c) => ({ ...c, error: apiMessage(e) }));
        this.model.update((c) => ({ ...c, error: apiMessage(e) }));
      },
    });
  }

  private applyPluggy(v: PluggySettings): void {
    this.pluggyView.set(v);
    const fields = { clientId: v.clientId, itemId: v.itemId, since: v.since };
    this.pluggy.update((c) => ({ ...c, saved: fields, form: { ...fields }, secret: '', loaded: true, error: null }));
  }

  private applyOrders(v: OrderSettings): void {
    this.ordersView.set(v);
    const mail = { user: v.user, since: v.since, ignore: v.ignore };
    const llm = { ollama: v.ollama, model: v.model };
    this.gmail.update((c) => ({ ...c, saved: mail, form: { ...mail }, secret: '', loaded: true, error: null }));
    this.model.update((c) => ({ ...c, saved: llm, form: { ...llm }, loaded: true, error: null }));
  }

  /** Há mudança não gravada no cartão (campo diferente do gravado ou segredo digitado). */
  protected dirty(c: Card): boolean {
    return c.secret !== '' || Object.keys(c.saved).some((k) => c.form[k] !== c.saved[k]);
  }

  protected canTest(c: Card): boolean {
    return c.loaded && !c.busy && !this.demo() && !this.dirty(c);
  }

  protected edit(card: CardSignal, field: string, value: string): void {
    card.update((c) => (field === 'secret' ? { ...c, secret: value } : { ...c, form: { ...c.form, [field]: value } }));
  }

  protected savePluggy(): void {
    const c = this.pluggy();
    const input = {
      clientId: c.form['clientId'],
      itemId: c.form['itemId'],
      since: c.form['since'],
      clientSecret: c.secret === '' ? null : c.secret,
    };
    this.run(this.pluggy, this.api.savePluggy(input), (v) => this.applyPluggy(v));
  }

  protected saveGmail(): void {
    const c = this.gmail();
    const input = {
      user: c.form['user'],
      since: c.form['since'],
      ignore: c.form['ignore'],
      appPassword: c.secret === '' ? null : c.secret,
      ollama: null,
      model: null,
    };
    this.run(this.gmail, this.api.saveOrders(input), (v) => this.applyOrders(v));
  }

  protected saveModel(): void {
    const c = this.model();
    const input = { ollama: c.form['ollama'], model: c.form['model'], user: null, appPassword: null, since: null, ignore: null };
    this.run(this.model, this.api.saveOrders(input), (v) => this.applyOrders(v));
  }

  protected testPluggy(): void {
    this.test(this.pluggy, 'pluggy', this.api.testPluggy());
  }

  protected testOrders(card: CardSignal, item: OrderTestItem): void {
    this.test(card, item, this.api.testOrders(item));
  }

  private run<T>(card: CardSignal, call: Observable<T>, apply: (v: T) => void): void {
    card.update((c) => ({ ...c, busy: true, error: null, result: null }));
    call.subscribe({
      next: (v) => {
        apply(v);
        card.update((c) => ({ ...c, busy: false }));
      },
      error: (e) => card.update((c) => ({ ...c, busy: false, error: apiMessage(e) })),
    });
  }

  private test(card: CardSignal, key: string, call: Observable<SettingsTest>): void {
    card.update((c) => ({ ...c, busy: true, error: null, result: null }));
    call.subscribe({
      next: (r) => card.update((c) => ({ ...c, busy: false, result: { ...r, key } })),
      error: (e) => card.update((c) => ({ ...c, busy: false, error: apiMessage(e) })),
    });
  }
}
