-- Anotacao do usuario na transacao ("aula de bateria"): o extrato nao traz a mensagem do
-- Pix, entao o usuario anota durante o mes e cola no import; o app associa pelo valor.
ALTER TABLE bank_transaction ADD COLUMN note TEXT;
