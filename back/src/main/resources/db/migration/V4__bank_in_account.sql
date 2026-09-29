-- A identificacao da conta passa a incluir o banco ("santander:0938/01.027295-4"), para
-- contas de bancos diferentes com a mesma agencia/numero nunca colidirem (o import diria
-- "ja importado"). Ate aqui so existia o formato do Santander.
UPDATE statement SET account = 'santander:' || account WHERE account NOT LIKE '%:%';
