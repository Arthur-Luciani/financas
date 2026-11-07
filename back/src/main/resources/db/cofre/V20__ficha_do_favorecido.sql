-- A ficha da empresa (ADR-0046, item 5): o ramo vem do cadastro, e "São diferentes" dispensa a sugestão de juntar.
ALTER TABLE company ADD COLUMN cnae_description TEXT;

CREATE TABLE payee_merge_dismissed (
    signature TEXT PRIMARY KEY
);
