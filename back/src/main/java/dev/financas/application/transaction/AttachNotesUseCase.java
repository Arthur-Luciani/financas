package dev.financas.application.transaction;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import dev.financas.application.history.ChangeCause;
import dev.financas.application.history.ChangeRecorder;
import dev.financas.domain.transaction.QuickNote;
import dev.financas.domain.transaction.Transaction;

/**
 * Caso de uso: associar as anotacoes rapidas coladas pelo usuario ("390 aula de bateria")
 * as transacoes do mes, pelo valor (e pela data, se a linha tiver).
 *
 * <ul>
 * <li>Uma candidata so: a anotacao vai para ela.</li>
 * <li>Mais de uma (ex.: duas de R$ 28,00): nada e gravado; o usuario escolhe entre as
 * candidatas ({@code ambiguous}).</li>
 * <li>Nenhuma: volta em {@code unmatched}, para o usuario conferir.</li>
 * </ul>
 *
 * Saidas tem preferencia: se o valor casa com saidas e entradas, so as saidas contam.
 * Colar as mesmas anotacoes de novo nao muda nada (a transacao que ja tem aquele texto
 * conta como associada).
 */
@Component
public class AttachNotesUseCase {

	private final TransactionRepository transactionRepository;
	private final ChangeRecorder recorder;

	public AttachNotesUseCase(TransactionRepository transactionRepository,
			ChangeRecorder recorder) {
		this.transactionRepository = transactionRepository;
		this.recorder = recorder;
	}

	public record Attached(QuickNote note, Transaction transaction) {
	}

	public record Ambiguous(QuickNote note, List<Transaction> candidates) {
	}

	public record Result(List<Attached> attached, List<Ambiguous> ambiguous, List<QuickNote> unmatched,
			List<String> invalidLines) {
	}

	@Transactional
	public Result execute(YearMonth period, String text) {
		return recorder.within(ChangeCause.NOTES, () -> executeRecorded(period, text));
	}

	private Result executeRecorded(YearMonth period, String text) {
		recorder.describe("Anotações coladas em " + period);
		QuickNote.Parsed parsed = QuickNote.parseAll(text, period);
		List<Transaction> month = new ArrayList<>(transactionRepository.findByPeriod(period));

		List<Attached> attached = new ArrayList<>();
		List<Ambiguous> ambiguous = new ArrayList<>();
		List<QuickNote> unmatched = new ArrayList<>();
		Set<Long> taken = new HashSet<>();

		for (QuickNote note : parsed.notes()) {
			List<Transaction> candidates = candidates(month, note, taken);
			if (candidates.size() > 1) {
				// ja associada numa colagem anterior? entao nao e ambigua
				List<Transaction> same = candidates.stream().filter(t -> note.text().equals(t.note())).toList();
				if (same.size() == 1) {
					candidates = same;
				}
			}
			if (candidates.isEmpty()) {
				unmatched.add(note);
			}
			else if (candidates.size() > 1) {
				ambiguous.add(new Ambiguous(note, candidates));
			}
			else {
				Transaction target = candidates.getFirst();
				Transaction saved = note.text().equals(target.note()) ? target
						: transactionRepository.save(target.withNote(note.text()));
				taken.add(saved.id());
				attached.add(new Attached(note, saved));
			}
		}
		return new Result(attached, ambiguous, unmatched, parsed.invalidLines());
	}

	private static List<Transaction> candidates(List<Transaction> month, QuickNote note, Set<Long> taken) {
		List<Transaction> byValue = month.stream()
			.filter(t -> !taken.contains(t.id()))
			.filter(t -> t.amount().abs().compareTo(note.amount()) == 0)
			.filter(t -> note.date() == null || note.date().equals(t.date()) || note.date().equals(t.purchaseDate()))
			.toList();
		List<Transaction> outflows = byValue.stream().filter(t -> t.amount().signum() < 0).toList();
		return outflows.isEmpty() ? byValue : outflows;
	}
}
