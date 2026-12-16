package dev.financas.classification.application.payee;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * A lista de Favorecidos lida por página (#574, etapa 2; ADR-0055): a contagem, a ordem, a busca e os filtros no SQL,
 * pela resolução gravada (a identidade de cada transação). Só os itens da página voltam; o resto do que a tela mostra
 * de cada um sai das leituras por identidade.
 */
public interface PayeeListRepository {

	/**
	 * Quem está na lista: o favorecido ({@code payeeId}) ou o nome sem cadastro (a chave normalizada,
	 * {@code CounterpartyNames.key}).
	 */
	record Identity(@Nullable Long payeeId, @Nullable String key) {

		public Identity {
			if ((payeeId == null) == (key == null)) {
				throw new IllegalArgumentException("A identidade é o favorecido ou a chave, uma só");
			}
		}

		public static Identity payee(long payeeId) {
			return new Identity(payeeId, null);
		}

		public static Identity key(String key) {
			return new Identity(null, key);
		}

		/** Como o classificador a escreve: {@code payee:3} ou {@code key:ZAMP S A}. */
		public String text() {
			return payeeId != null ? "payee:" + payeeId : "key:" + key;
		}
	}

	/**
	 * O que a página pede.
	 *
	 * @param text a busca, já em minúsculas ({@code Locale.ROOT}); vazia = sem busca
	 */
	record Query(String text, ListPayeesUseCase.Filter filter) {
	}

	/**
	 * A página.
	 *
	 * @param total      quantos há com o filtro e a busca
	 * @param offset     onde a página começa: a do {@code focus}, quando ele está na lista, senão o pedido, sem passar
	 *                   da última página
	 * @param mergeCount quantos da lista inteira têm sugestão de juntar (o chip do "Juntar?"), sem o filtro e a busca
	 */
	record Slice(List<Identity> items, int total, int offset, int mergeCount) {

		public Slice {
			items = List.copyOf(items);
		}
	}

	/**
	 * A página da lista, na ordem da tela: mais transações primeiro, depois o nome mostrado; no empate, os cadastrados
	 * (por id) antes dos nomes sem cadastro (pela primeira transação de cada um).
	 *
	 * @param focus o favorecido que a página precisa conter; nulo, a de {@code offset}
	 */
	Slice page(Query query, int limit, int offset, @Nullable Long focus);

	/**
	 * Uma sugestão de juntar (o "Juntar?", ADR-0055): {@code other} parece o mesmo que {@code self}, pelo nome cortado
	 * pelo banco ({@code CounterpartyNames.truncationOf}, num sentido ou no outro) ou pelo mesmo CNPJ base. Com os dois
	 * motivos, vale o CNPJ ({@code sameCompany}).
	 *
	 * @param signature a assinatura do par, a mesma nos dois sentidos: {@code MERGE:} e as duas identidades em ordem
	 */
	record Merge(Identity self, Identity other, boolean sameCompany, String signature) {
	}

	/**
	 * As sugestões de juntar destas identidades, sem as dispensadas ("São diferentes"): as de cada uma com os outros na
	 * ordem do cadastro (por id) e depois dos nomes sem cadastro (pela chave).
	 */
	List<Merge> merges(Collection<Identity> of);

	/**
	 * As transações destas identidades entre {@code from} e {@code to} (pela data da transação), só das identidades com
	 * ao menos {@code minManual} classificadas à mão no período: quem tem menos não pede regra (o "pede regra",
	 * ADR-0039), e a janela dele não se lê.
	 */
	List<Long> windowOf(Collection<Identity> identities, LocalDate from, LocalDate to, int minManual);
}
