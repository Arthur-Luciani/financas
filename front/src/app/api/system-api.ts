import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Access, UpdateStatus } from './types';

/** O Cofre instalado: por onde ele abre fora deste PC e a atualização pelo app (ADR-0025). */
@Injectable({ providedIn: 'root' })
export class SystemApi {
  private readonly http = inject(HttpClient);

  access(): Observable<Access> {
    return this.http.get<Access>('/api/sistema/acesso');
  }

  update(): Observable<UpdateStatus> {
    return this.http.get<UpdateStatus>('/api/sistema/atualizacao');
  }

  /** Consulta as releases agora, sem esperar a resposta guardada (no máximo uma vez por minuto). */
  verifyUpdate(): Observable<UpdateStatus> {
    return this.http.post<UpdateStatus>('/api/sistema/atualizacao/verificar', {});
  }

  /** Atualiza para a versão nova que o app mostrou (202: a tarefa começou). */
  requestUpdate(version: string): Observable<UpdateStatus> {
    return this.http.post<UpdateStatus>('/api/sistema/atualizacao', { version });
  }
}
