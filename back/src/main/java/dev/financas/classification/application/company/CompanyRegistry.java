package dev.financas.classification.application.company;

import dev.financas.classification.domain.company.Company;

/** O cadastro público de empresas (port): consulta um CNPJ. A implementação de verdade é a BrasilAPI (ADR-0041). */
public interface CompanyRegistry {

	Lookup lookup(String cnpj);

	/** As três respostas: achou, o CNPJ não existe, ou não deu para saber agora (rede, limite, erro do servidor). */
	sealed interface Lookup {

		record Found(Company company) implements Lookup {
		}

		record NotFound() implements Lookup {
		}

		record Unavailable(String reason) implements Lookup {
		}
	}
}
