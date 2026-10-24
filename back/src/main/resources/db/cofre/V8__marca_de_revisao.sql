-- #262 (ADR-0033, item 4): a marca de revisão. Cada transação que sai da fila por uma decisão da revisão
-- aponta para a transação escolhida (a escolhida aponta para si mesma): é o que agrupa as que saíram
-- juntas. `remembered` diz se a decisão foi "Sempre para" o favorecido (0 ou 1). Rastreada pelo histórico;
-- o desfazer da decisão a apaga, e a transação que volta a ficar pendente a perde. As revisadas antes desta
-- migração ficam sem marca.
-- Sem chave estrangeira: juntar apaga uma transação fora do que a Classificação rastreia, e o desfazer da
-- junção a recria com o mesmo id (os ids não se repetem, AUTOINCREMENT); a marca dela fica parada enquanto
-- isso e volta a valer junto com ela.
CREATE TABLE review_mark (
    transaction_id INTEGER PRIMARY KEY,
    decided_with   INTEGER NOT NULL,
    remembered     INTEGER NOT NULL
);

CREATE INDEX review_mark_decided_with ON review_mark (decided_with);
