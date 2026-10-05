package dev.financas.domain.transaction;

/** De onde veio o nome mostrado de uma transacao. */
public enum NameSource {
	/** o usuario deu nome a esta transacao */
	MANUAL,
	/** uma regra que casou */
	RULE,
	/** o apelido do favorecido */
	NICKNAME,
	/** o que o extrato diz */
	ORIGINAL
}
