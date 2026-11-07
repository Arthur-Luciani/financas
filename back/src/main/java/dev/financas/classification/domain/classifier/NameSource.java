package dev.financas.classification.domain.classifier;

/** De onde vem o nome da transação (ADR-0008, item 3). Gravado no banco pelo nome. */
public enum NameSource {
	/** O nome dado à mão, só para esta transação. */
	MANUAL,
	/** O nome da primeira regra que casa e dá nome. */
	RULE,
	/** O nome do favorecido: o apelido ou o nome do CNPJ. */
	NICKNAME,
	/** O que a fonte informou: o nome da contraparte ou, sem ele, a descrição. */
	REPORTED
}
