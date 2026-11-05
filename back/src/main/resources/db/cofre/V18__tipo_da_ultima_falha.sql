-- #421, etapa 4 (ADR-0045): a tela "Em segundo plano" diz se a publicação espera a fonte voltar ou falhou por causa do
-- próprio item; a tabela só guardava as contagens. 'SOURCE' (fonte fora) ou 'ITEM' (erro do item); nulo sem falha.
ALTER TABLE event_publication ADD COLUMN last_failure TEXT;

-- As que já falharam antes da atualização: a fonte, se ela falhou mais ou o mesmo que o item; senão o item.
UPDATE event_publication
SET last_failure = CASE WHEN source_failures > 0 AND source_failures >= item_failures THEN 'SOURCE' ELSE 'ITEM' END
WHERE completion_date IS NULL AND (source_failures > 0 OR item_failures > 0);
