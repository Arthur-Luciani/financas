import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Access } from './types';

/** O Cofre instalado: por onde ele abre fora deste PC (ADR-0025). */
@Injectable({ providedIn: 'root' })
export class SystemApi {
  private readonly http = inject(HttpClient);

  access(): Observable<Access> {
    return this.http.get<Access>('/api/sistema/acesso');
  }
}
