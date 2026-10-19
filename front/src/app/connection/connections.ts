import { ConnectionStatus, SyncResult } from '../api/types';
import { formatBrl, formatDayMonth } from '../shared/format';
import type { TagTone } from '../shared/ui/tag';

/** O tom da etiqueta do estado da conexão. */
export function statusTone(status: ConnectionStatus): TagTone {
  switch (status) {
    case 'OK':
      return 'ok';
    case 'LOGIN_ERROR':
    case 'OUTDATED':
      return 'warn';
    case 'UPDATING':
      return 'accent';
    default:
      return 'neutral';
  }
}

/** O `pluggy.properties`, que fica ao lado do banco, na pasta dos dados; null sem a pasta. */
export function pluggyPropertiesPath(dataDir: string | null | undefined): string | null {
  if (!dataDir) {
    return null;
  }
  const separator = dataDir.includes('\\') ? '\\' : '/';
  return dataDir.endsWith(separator) ? `${dataDir}pluggy.properties` : `${dataDir}${separator}pluggy.properties`;
}

function count(n: number, one: string, many: string): string {
  return `${n} ${n === 1 ? one : many}`;
}

/** O aviso depois de "Sincronizar agora": o que chegou, mudou e saiu, e o que conferir. */
export function syncSummary(r: SyncResult): { text: string; detail: string } {
  if (!r.read) {
    return { text: 'Nada novo no banco', detail: '' };
  }
  const changes = [
    r.created ? count(r.created, 'nova', 'novas') : '',
    r.revised ? count(r.revised, 'revisada', 'revisadas') : '',
    r.removed ? count(r.removed, 'removida', 'removidas') : '',
  ].filter((s) => s);
  const notes = [changes.length ? changes.join(', ') + '.' : 'Nenhuma mudança.'];
  for (const a of r.anchors.filter((x) => !x.matches)) {
    notes.push(`O saldo de ${formatDayMonth(a.date)} não bate (diferença de ${formatBrl(a.difference)}).`);
  }
  if (r.removedFromJoined.length) {
    const n = r.removedFromJoined.length;
    notes.push(`${count(n, 'lançamento removido', 'lançamentos removidos')} pelo banco ${n === 1 ? 'estava' : 'estavam'} numa junção: confira.`);
  }
  return { text: 'Sincronizado', detail: notes.join(' ') };
}
