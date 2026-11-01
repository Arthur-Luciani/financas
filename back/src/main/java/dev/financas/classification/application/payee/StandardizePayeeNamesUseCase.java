package dev.financas.classification.application.payee;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.DisplayNames;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.application.transaction.TransactionRepository;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;
import dev.financas.ledger.domain.transaction.Transaction;

/**
 * Padronizar nomes (#145): grava como apelido o nome que o banco manda todo em maiúsculas, escrito como
 * o Cofre mostra ({@code DisplayNames}), nos favorecidos que ainda não têm apelido (e só quando o apelido cabe no limite). Quem já tem apelido
 * nunca é lido nem escrito. A prévia mostra o que vai mudar; o lote vai para o histórico e se desfaz.
 */
@Component
public class StandardizePayeeNamesUseCase {

	private final PayeeRepository payees;

	private final TransactionRepository transactions;

	private final Reclassifier reclassifier;

	private final EditPayeesUseCase editPayees;

	private final ChangeRecorder recorder;

	private final CompanyNames companyNames;

	public StandardizePayeeNamesUseCase(PayeeRepository payees, TransactionRepository transactions,
			Reclassifier reclassifier, EditPayeesUseCase editPayees, ChangeRecorder recorder,
			CompanyNames companyNames) {
		this.payees = payees;
		this.transactions = transactions;
		this.reclassifier = reclassifier;
		this.editPayees = editPayees;
		this.recorder = recorder;
		this.companyNames = companyNames;
	}

	/**
	 * Uma proposta de padronização do nome de um favorecido.
	 *
	 * @param from o nome como o banco manda
	 * @param to   o apelido que será gravado
	 * @param fromRegistry {@code to} é o nome do CNPJ no cadastro de empresas (ADR-0041), não o nome do banco reescrito
	 */
	public record Proposal(long payeeId, String from, String to, boolean fromRegistry) {
	}

	/** O que o lote gravaria agora; vazio se não há o que padronizar. */
	@Transactional(readOnly = true)
	public List<Proposal> preview() {
		return candidates().stream().map(c -> new Proposal(c.payee().id(), c.from(), c.to(), c.fromRegistry())).toList();
	}

	/** Grava os apelidos num lote só; sem proposta, não abre lote ({@code batchId} nulo). */
	@Transactional
	public Recorded<Integer> apply() {
		return recorder.recorded(ChangeCause.PAYEES, () -> {
			List<Candidate> candidates = candidates();
			if (candidates.isEmpty()) {
				return 0;
			}
			recorder.describe("Padronizar nomes: " + candidates.size()
					+ (candidates.size() == 1 ? " favorecido" : " favorecidos"));
			for (Candidate c : candidates) {
				editPayees.save(c.payee().withNickname(c.to()));
			}
			return candidates.size();
		});
	}

	private record Candidate(Payee payee, String from, String to, boolean fromRegistry) {
	}

	private List<Candidate> candidates() {
		Classifier classifier = reclassifier.classifier();
		List<Transaction> all = transactions.findAll();
		CompanyNames.Names names = companyNames.load();
		List<Candidate> result = new ArrayList<>();
		for (Payee payee : payees.findAll()) {
			if (payee.nickname() != null) {
				continue;
			}
			String from = reportedNameOf(payee, classifier, all);
			// o nome do CNPJ, se difere do nome mostrado e cabe; senão a regra de hoje (ADR-0041, item 3)
			String registry = names.of(payee).orElse(null);
			String shown = from != null ? DisplayNames.of(from.strip()) : payee.label();
			if (registry != null && !registry.equals(shown) && registry.length() <= Payee.MAX_NICKNAME_LENGTH) {
				result.add(new Candidate(payee, from != null ? from : shown, registry, true));
				continue;
			}
			String to = EditPayeesUseCase.standardized(from);
			if (to != null) {
				result.add(new Candidate(payee, from, to, false));
			}
		}
		return result;
	}

	/**
	 * O nome como a fonte informou, com os acentos: o da primeira transação do favorecido; sem
	 * transação, o nome do identificador (a chave).
	 */
	private static String reportedNameOf(Payee payee, Classifier classifier, List<Transaction> all) {
		Optional<String> reported = all.stream()
			.filter(tx -> !tx.facts().isEmpty())
			.filter(tx -> classifier.payeeOf(tx).filter(p -> Objects.equals(p.id(), payee.id())).isPresent())
			.map(tx -> tx.facts().getFirst().counterparty())
			.filter(Objects::nonNull)
			.map(ReportedCounterparty::name)
			.filter(name -> name != null && !name.isBlank())
			.map(String::strip)
			.findFirst();
		return reported.orElseGet(() -> payee.identifiers()
			.stream()
			.filter(identifier -> identifier.kind() == PayeeIdentifier.Kind.NAME)
			.map(PayeeIdentifier::value)
			.findFirst()
			.orElse(null));
	}
}
