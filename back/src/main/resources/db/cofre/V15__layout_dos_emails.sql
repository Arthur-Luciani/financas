-- #404 (ADR-0042, etapa 6): a assinatura do layout do email de cada pedido achado e o registro dos emails vistos de
-- remetentes com tradutor. Só a assinatura (um hash da forma do HTML) e o Message-ID; nunca o corpo. `was_read` = 1 se o
-- tradutor leu o pedido, 0 se reconheceu o remetente e não leu (aviso de envio, layout novo). Layout novo (assinatura
-- nunca vista para a loja) e email não lido deixam um esqueleto mascarado na pasta de dados.
ALTER TABLE order_search ADD COLUMN layout TEXT;

CREATE TABLE order_email (
    message_id TEXT PRIMARY KEY,
    store      TEXT NOT NULL,
    signature  TEXT NOT NULL,
    was_read   INTEGER NOT NULL CHECK (was_read IN (0, 1)),
    seen_at    TEXT NOT NULL
);

CREATE INDEX order_email_layout ON order_email (store, signature);
