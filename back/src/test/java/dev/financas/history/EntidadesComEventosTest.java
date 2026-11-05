package dev.financas.history;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;

import dev.financas.history.domain.Raises;

/**
 * Toda entidade que dispara eventos (ADR-0045) é um record do domínio que declara {@code equals} e {@code hashCode}
 * (para ignorar a lista de eventos: o histórico compara antes e depois por {@code equals}). O comportamento de cada
 * uma é conferido no teste dela (por exemplo, {@code PayeeEventsTest}).
 */
class EntidadesComEventosTest {

	@Test
	void everyEntityThatRaisesEventsIsADomainRecordWithItsOwnEquals() {
		List<JavaClass> entities = new ClassFileImporter().withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
			.importPackages("dev.financas")
			.stream()
			.filter(type -> type.isAssignableTo(Raises.class.getName()) && !type.isInterface())
			.toList();

		assertThat(entities).extracting(JavaClass::getSimpleName).contains("Payee");
		assertThat(entities).allSatisfy(type -> {
			assertThat(type.isRecord()).as(type.getName()).isTrue();
			assertThat(type.getPackageName()).as(type.getName()).contains(".domain");
			assertThat(type.getMethods()).extracting(method -> method.getName()).contains("equals", "hashCode");
		});
	}
}
