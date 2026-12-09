package dev.financas.classification.application.payee;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.classification.application.Also;
import dev.financas.classification.application.Reclassifier;
import dev.financas.classification.application.tally.CounterpartyTally;
import dev.financas.classification.application.tally.TallyRepository;
import dev.financas.classification.application.company.CompanyNames;
import dev.financas.classification.domain.classifier.Candidates;
import dev.financas.classification.domain.classifier.Classifier;
import dev.financas.classification.domain.payee.Payee;
import dev.financas.classification.domain.payee.PayeeIdentifier;
import dev.financas.classification.domain.payee.PayeeNameSource;
import dev.financas.classification.domain.payee.PayeeNames;
import dev.financas.history.application.ChangeRecorder;
import dev.financas.history.application.Recorded;
import dev.financas.history.domain.ChangeCause;
import dev.financas.ledger.domain.transaction.ReportedCounterparty;

/**
 * Padronizar nomes (#145): grava como apelido o nome que o banco manda todo em maiúsculas, escrito como
 * o Cofre mostra ({@code DisplayNames}), nos favorecidos que ainda não têm apelido (e só quando o apelido cabe no limite). Quem já tem apelido
 * nunca é lido nem escrito. A prévia mostra o que vai mudar; a alteração vai para o histórico e se desfaz.
 */
@Component
public class StandardizePayeeNamesUseCase {

	private final PayeeRepository payees;

	private final TallyRepository tallies;

	private final Reclassifier reclassifier;

	private final ChangeRecorder recorder;

	private final CompanyNames companyNames;

	public StandardizePayeeNamesUseCase(PayeeRepository payees, TallyRepository tallies,
			Reclassifier reclassifier, ChangeRecorder recorder,
			CompanyNames companyNames) {
		this.companyNames = companyNames;
		this.payees = payees;
		this.tallies = tallies;
		this.reclassifier = reclassifier;
		this.recorder = recorder;
	}

	/**
	 * Uma proposta de padronização do nome de um favorecido.
	 *
	 * @param from o nome como o banco manda
	 * @param to   o apelido que será gravado
	 */
	public record Proposal(long payeeId, String from, String to) {
	}

	/** O que a alteração gravaria agora; vazia se não há o que padronizar. */
	@Transactional(readOnly = true)
	public List<Proposal> preview() {
		return candidates().stream().map(c -> new Proposal(c.payee().id(), c.from(), c.to())).toList();
	}

	/** Grava os apelidos numa alteração só; sem proposta, não abre alteração ({@code changeSetId} nulo). */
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
				// só o apelido muda: os identificadores, e com eles as transações e as regras do favorecido, ficam, e
				// não há o que conferir (a conferência relia o agrupamento das contrapartes a cada um, #565 etapa 7)
				payees.save(c.payee().withNickname(c.to()));
			}
			return candidates.size();
		});
	}

	/** Quantos favorecidos por lote. */
	private static final int BATCH = 500;

	private record Candidate(Payee payee, String from, String to) {
	}

	private List<Candidate> candidates() {
		List<CounterpartyTally> all = tallies.byCounterparty();
		Classifier classifier = reclassifier.classifierFor(List.of(), Also.NOTHING,
				all.stream().map(CounterpartyTally::counterparty).filter(Objects::nonNull).distinct().toList());
		List<Candidate> result = new ArrayList<>();
		// o cadastro em lotes por id (ADR-0052, item 6): nenhuma leitura da tabela inteira de uma vez
		long after = 0;
		while (true) {
			List<Payee> batch = payees.findAfter(after, BATCH);
			if (batch.isEmpty()) {
				break;
			}
			after = batch.getLast().id();
			// o lote incompleto é o último: nada de uma leitura a mais só para vê-la vazia (#565, etapa 7)
			boolean last = batch.size() < BATCH;
			Map<String, String> companies = companyNames.byCnpj(Candidates.cnpjs(batch, List.of()));
			for (Payee payee : batch) {
				if (payee.nickname() != null) {
					continue;
				}
				// quem já mostra o nome da empresa não ganha apelido por aqui: o apelido o esconderia (ADR-0046)
				if (PayeeNames.of(payee, null, companies)
					.filter(shown -> shown.source() == PayeeNameSource.COMPANY)
					.isPresent()) {
					continue;
				}
				String from = reportedNameOf(payee, classifier, all);
				String to = EditPayeesUseCase.standardized(from);
				if (to != null) {
					result.add(new Candidate(payee, from, to));
				}
			}
			if (last) {
				break;
			}
		}
		return result;
	}

	/**
	 * O nome como a fonte informou, com os acentos: o da primeira transação do favorecido (pelos grupos da
	 * contraparte, na ordem da primeira de cada um); sem transação, o nome do identificador (a chave).
	 */
	private static String reportedNameOf(Payee payee, Classifier classifier, List<CounterpartyTally> all) {
		Optional<String> reported = all.stream()
			.map(CounterpartyTally::counterparty)
			.filter(Objects::nonNull)
			.filter(counterparty -> classifier.payeeOf(counterparty).filter(p -> Objects.equals(p.id(), payee.id())).isPresent())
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
