package dev.financas.domain.transaction;

/** Quem decidiu a categoria de uma transacao. */
public enum CategorySource {
	/** O sistema, por natureza: entradas, rendimento, estorno pareado com o Pix original. */
	AUTO,
	/** Uma regra aprendida com a revisao. Muda junto se a regra for corrigida. */
	RULE,
	/** O usuario, para esta transacao especificamente. Nunca e sobrescrita por regra. */
	MANUAL
}
