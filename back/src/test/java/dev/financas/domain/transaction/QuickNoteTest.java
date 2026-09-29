package dev.financas.domain.transaction;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.api.Test;

class QuickNoteTest {

	private static final YearMonth AUGUST = YearMonth.of(2026, 8);

	@Test
	void readsTheWaysPeopleWriteNotes() {
		QuickNote.Parsed parsed = QuickNote.parseAll("""
				390 aula de bateria
				576,84 pedal e baqueta

				R$ 55 - racha pizza
				18/08 1.234,50 conserto do carro
				12.5: estacionamento
				""", AUGUST);

		assertThat(parsed.invalidLines()).isEmpty();
		assertThat(parsed.notes()).extracting(QuickNote::text)
			.containsExactly("aula de bateria", "pedal e baqueta", "racha pizza", "conserto do carro", "estacionamento");
		assertThat(parsed.notes()).extracting(n -> n.amount().toPlainString())
			.containsExactly("390", "576.84", "55", "1234.50", "12.5");
		assertThat(parsed.notes().get(3).date()).isEqualTo(LocalDate.of(2026, 8, 18));
		assertThat(parsed.notes().get(0).date()).isNull();
	}

	@Test
	void keepsWhatItCouldNotUnderstand() {
		QuickNote.Parsed parsed = QuickNote.parseAll("""
				aula de bateria
				0 nada
				31/09 10 data de outro mes
				""", AUGUST);

		assertThat(parsed.notes()).isEmpty();
		assertThat(parsed.invalidLines()).containsExactly("aula de bateria", "0 nada", "31/09 10 data de outro mes");
	}
}
