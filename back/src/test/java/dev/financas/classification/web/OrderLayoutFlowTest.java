package dev.financas.classification.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import tools.jackson.databind.JsonNode;

import dev.financas.classification.application.order.OrderSearchRepository;
import dev.financas.classification.application.order.SearchOrdersUseCase;

/** Os layouts da busca de pedidos (ADR-0042, etapa 6): a assinatura, o esqueleto mascarado e a cobertura. */
@Import(OrderSearchFlowTest.FakeConfig.class)
class OrderLayoutFlowTest extends ClassificationFlowTest {

	@Autowired
	SearchOrdersUseCase search;

	@Autowired
	OrderSearchRepository results;

	private long expense(long checking, long category, String amount, String date, String payee) {
		long id = pix(checking, amount, date, payee).get("id").asLong();
		review(id, Map.of("scope", "ONLY_THIS", "accountId", category)).ok();
		return id;
	}

	private List<Path> samples() throws IOException {
		Path folder = databaseFile().getParent().resolve("amostras-email").resolve("Mercado Livre");
		if (!Files.isDirectory(folder)) {
			return List.of();
		}
		try (var files = Files.list(folder)) {
			return files.sorted().toList();
		}
	}

	@Test
	void aMercadoLivreEmailThatIsNotAPurchaseLeavesAMaskedSkeletonOnceAndTheCoverageListsIt() throws Exception {
		long checking = checking("Conta Layout");
		long shopping = category("Compras Layout");
		long first = expense(checking, shopping, "-42.90", "2026-09-30", "Loja Layout Um");

		search.round();

		List<Path> files = samples();
		assertThat(files).hasSize(2);
		for (Path file : files) {
			assertThat(file.getFileName().toString()).matches("[0-9a-f]{16}\\.html");
			assertThat(Files.readString(file)).doesNotContain("Fone de ouvido", "href=", "<!--");
		}
		var found = results.found().stream().filter(f -> f.transactionId() == first).findFirst().orElseThrow();
		assertThat(found.read().layout()).matches("[0-9a-f]{16}");
		assertThat(files.stream().map(f -> f.getFileName().toString())).contains(found.read().layout() + ".html");

		expense(checking, shopping, "-42.90", "2026-09-29", "Loja Layout Dois");
		search.round();

		assertThat(samples()).isEqualTo(files);
		JsonNode coverage = api().get("/api/orders/coverage?from=2000-01-01&to=2100-01-01").ok();
		assertThat(coverage.get("unreadByTranslator").get("Mercado Livre").asInt()).isEqualTo(1);
		List<String> listed = new ArrayList<>();
		coverage.get("newLayouts").forEach(l -> listed.add(l.get("store").stringValue() + "/" + l.get("signature").stringValue() + ".html"));
		assertThat(listed).containsExactlyInAnyOrderElementsOf(files.stream().map(f -> "Mercado Livre/" + f.getFileName()).toList());
	}
}
