package dev.financas.classification.application.suggestion;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * Port das leituras das sugestões (#558, etapa 4; ADR-0052, item 6): só as transações que a regra de cada sugestão
 * olha, com o mesmo resultado de ler todas. A conta e o que só o domínio sabe (o favorecido de cada contraparte, se o
 * par vale) ficam fora: o banco entrega um superconjunto, e o domínio decide.
 */
public interface SuggestionCandidateRepository {

	/**
	 * Onde procurar: as transações classificadas à mão ({@code manualOnly}), as de um período ({@code from} e
	 * {@code to}, os dois ou nenhum), ou as duas coisas.
	 */
	record Scope(boolean manualOnly, LocalDate from, LocalDate to) {

		public Scope {
			if ((from == null) != (to == null)) {
				throw new IllegalArgumentException("O período precisa do começo e do fim");
			}
		}

		/** As classificadas à mão, de qualquer época. */
		public static Scope manual() {
			return new Scope(true, null, null);
		}

		/** Todas as do período. */
		public static Scope between(LocalDate from, LocalDate to) {
			return new Scope(false, from, to);
		}

		/** Só as classificadas à mão, dentro deste escopo. */
		public Scope onlyManual() {
			return new Scope(true, from, to);
		}

		public boolean hasPeriod() {
			return from != null;
		}
	}

	/** As contrapartes informadas distintas nos lançamentos de fato das transações do escopo: um agregado. */
	List<ReportedCounterparty> counterparties(Scope scope);

	/**
	 * As transações do escopo com um lançamento de fato de uma contraparte com um destes nomes, como foram informados
	 * (e as sem nome, se {@code withoutName}).
	 */
	List<Long> withCounterpartyNames(Scope scope, Collection<String> names, boolean withoutName);

	/**
	 * As transações dos grupos de mesmo valor absoluto do fato que têm um par possível: dois fatos de transações
	 * diferentes que somam zero, a até {@code days} dias um do outro. O grupo vem inteiro, de qualquer época.
	 */
	List<Long> joinCandidates(int days);
}
