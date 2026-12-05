-- O CNPJ que ganha nome (#558, etapa 5) refaz a resolução só das transações dele: as do favorecido com o documento,
-- pela resolução gravada (o índice da V22), e as cuja contraparte informa o documento, por este índice. O documento
-- vem só com dígitos do Pluggy e com a máscara de costume no lançar à mão: a expressão tira os separadores dela, e o
-- domínio confere o resto. Índice parcial: só os lançamentos de fato com documento.
CREATE INDEX idx_entry_fact_document
    ON entry (replace(replace(replace(replace(counterparty_document, '.', ''), '/', ''), '-', ''), ' ', ''))
    WHERE role = 'FACT' AND counterparty_document IS NOT NULL;
