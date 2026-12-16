-- O "Juntar?" por consulta (#574, etapa 3; ADR-0055): as sugestões de juntar, o filtro e a contagem do chip saem de
-- buscas por índice, sem comparar cada nome com todos os outros.
--
-- As chaves dos nomes vistos sem cadastro, cada uma uma vez: o índice só das linhas da resolução sem favorecido deixa a
-- consulta pular de uma chave para a seguinte (e achar um começo de nome por igualdade) sem passar pelas transações.
CREATE INDEX idx_transaction_resolution_unregistered_key ON transaction_resolution (counterparty_key)
    WHERE payee_id IS NULL;

-- O CNPJ base (os 8 primeiros dígitos) do documento completo de 14 dígitos, sem máscara (PayeeIdentifier.companyBase):
-- os favorecidos da mesma empresa se acham por igualdade.
CREATE INDEX idx_payee_identifier_company_base ON payee_identifier (substr(value, 1, 8))
    WHERE kind = 'DOCUMENT' AND length(value) = 14 AND value NOT GLOB '*[^0-9]*';
