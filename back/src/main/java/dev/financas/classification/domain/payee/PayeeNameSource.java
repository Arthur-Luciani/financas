package dev.financas.classification.domain.payee;

/** De onde vem o nome mostrado do favorecido (ADR-0046, item 2). Gravado no banco pelo nome. */
public enum PayeeNameSource {
	/** O apelido dado pela pessoa. */
	NICKNAME,
	/** O nome da empresa no cadastro de CNPJ: o fantasia, senão a razão social. */
	COMPANY,
	/** O que a fonte informou: o nome da contraparte ou, sem ele, a descrição do lançamento. */
	REPORTED
}
