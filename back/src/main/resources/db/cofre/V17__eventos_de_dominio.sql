-- Eventos de domínio (#421, ADR-0045): o registro de publicações do núcleo do Spring Modulith, no SQLite. A publicação
-- é gravada na mesma transação que muda o estado e entregue ao listener depois do commit; o que falha fica aqui e o
-- despertador (EventRetry) o reenvia. As colunas até last_resubmission_date são o esquema v2 do Modulith; as demais são
-- do Cofre: o motivo da última falha e as contagens por tipo (fonte fora nunca para; erro do item para na 5ª).
CREATE TABLE event_publication (
    id                     TEXT PRIMARY KEY,
    listener_id            TEXT NOT NULL,
    event_type             TEXT NOT NULL,
    serialized_event       TEXT NOT NULL,
    publication_date       TEXT NOT NULL,
    completion_date        TEXT,
    status                 TEXT NOT NULL,
    completion_attempts    INTEGER NOT NULL DEFAULT 0,
    last_resubmission_date TEXT,
    last_error             TEXT,
    source_failures        INTEGER NOT NULL DEFAULT 0,
    item_failures          INTEGER NOT NULL DEFAULT 0,
    next_retry_at          TEXT
);

CREATE INDEX event_publication_completion_date_idx ON event_publication (completion_date);
CREATE INDEX event_publication_status_idx ON event_publication (status);

-- As tarefas que rodam uma vez só, na primeira subida depois da atualização (a publicação do que já estava pendente)
CREATE TABLE one_time_task (
    name    TEXT PRIMARY KEY,
    done_at TEXT NOT NULL
);
