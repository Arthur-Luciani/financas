package dev.financas.ledger.domain.account;

/**
 * O que um lançamento guarda da sua conta: só o que nunca muda nela (id, classe, tipo e código de
 * sistema). Com isso a transação decide soma, pendência e natureza sem consultar o cadastro; nome,
 * arquivamento e encerramento ficam na {@link Account}.
 *
 * @param system o código, se for uma conta de sistema; nulo nas demais
 */
public record AccountRef(long id, AccountClass klass, AccountType type, SystemAccount system) {

	public AccountRef {
		if (klass == null || type == null) {
			throw new IllegalArgumentException("A conta precisa de classe e tipo");
		}
	}

	public boolean isSystem(SystemAccount code) {
		return system == code;
	}

	/** Conta acompanhada: aceita lançamento de fato. */
	public boolean isTracked() {
		return system == null && type.isTracked();
	}
}
