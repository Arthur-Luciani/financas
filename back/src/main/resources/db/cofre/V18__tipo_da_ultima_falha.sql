-- #421, etapa 4 (ADR-0045): a tela "Em segundo plano" diz se a publicação espera a fonte voltar ou falhou por causa do
-- próprio item; a tabela só guardava as contagens. 'SOURCE' (fonte fora) ou 'ITEM' (erro do item); nulo sem falha.
ALTER TABLE event_publication ADD COLUMN last_failure TEXT;
