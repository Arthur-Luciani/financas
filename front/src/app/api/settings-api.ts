import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

import { OrderSettings, OrderSettingsInput, PluggySettings, PluggySettingsInput, SettingsTest } from './types';

/** O que cada botão Testar do email e do modelo chama (`POST /api/orders/settings/test/{item}`). */
export type OrderTestItem = 'gmail' | 'ollama' | 'modelo';

/**
 * A configuração do Pluggy, do Gmail e do modelo local (#422, ADR-0044). Os segredos só vão: o back nunca os devolve.
 * Campo `null` no `PUT` mantém o que está gravado; `""` apaga a chave (menos o segredo, que vazio mantém).
 */
@Injectable({ providedIn: 'root' })
export class SettingsApi {
  private readonly http = inject(HttpClient);

  pluggy(): Observable<PluggySettings> {
    return this.http.get<PluggySettings>('/api/connections/settings');
  }

  savePluggy(input: PluggySettingsInput): Observable<PluggySettings> {
    return this.http.put<PluggySettings>('/api/connections/settings', input);
  }

  testPluggy(): Observable<SettingsTest> {
    return this.http.post<SettingsTest>('/api/connections/settings/test', {});
  }

  orders(): Observable<OrderSettings> {
    return this.http.get<OrderSettings>('/api/orders/settings');
  }

  saveOrders(input: OrderSettingsInput): Observable<OrderSettings> {
    return this.http.put<OrderSettings>('/api/orders/settings', input);
  }

  testOrders(item: OrderTestItem): Observable<SettingsTest> {
    return this.http.post<SettingsTest>(`/api/orders/settings/test/${item}`, {});
  }
}
