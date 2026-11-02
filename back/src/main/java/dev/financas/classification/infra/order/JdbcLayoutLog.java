package dev.financas.classification.infra.order;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

import dev.financas.classification.application.order.LayoutLog;
import dev.financas.classification.application.order.MailMessage;

/**
 * O registro dos layouts na tabela {@code order_email} e os esqueletos em {@code <pasta do banco>/amostras-email/<loja>/
 * <assinatura>.html} (ADR-0042). Os esqueletos nunca vão para o repositório: ficam na máquina, e virar fixture é passo
 * à mão (docs/operacao.md). Só o layout novo ou o email não lido é guardado, e arquivo existente não é sobrescrito.
 */
@Component
public class JdbcLayoutLog implements LayoutLog {

	private static final Logger log = LoggerFactory.getLogger(JdbcLayoutLog.class);

	static final String FOLDER = "amostras-email";

	private final JdbcClient jdbc;

	private final List<OrderTranslator> translators;

	private final Path samples;

	private final Clock clock;

	public JdbcLayoutLog(JdbcClient jdbc, List<OrderTranslator> translators,
			@Value("${cofre.data.db-path}") String dbPath, Clock clock) {
		this.jdbc = jdbc;
		this.translators = translators;
		Path parent = Path.of(dbPath).toAbsolutePath().getParent();
		this.samples = parent.resolve(FOLDER);
		this.clock = clock;
	}

	@Override
	public void seen(MailMessage message, String translatorName, String layout, boolean read) {
		OrderTranslator translator = translators.stream().filter(t -> t.name().equals(translatorName)).findFirst().orElse(null);
		if (translator == null || message.messageId().isBlank()) {
			return;
		}
		boolean known = jdbc.sql("SELECT COUNT(*) FROM order_email WHERE message_id = :id")
			.param("id", message.messageId())
			.query(Integer.class)
			.single() > 0;
		if (known) {
			return;
		}
		String store = translator.store();
		boolean newLayout = jdbc.sql("SELECT COUNT(*) FROM order_email WHERE store = :store AND signature = :signature")
			.param("store", store)
			.param("signature", layout)
			.query(Integer.class)
			.single() == 0;
		if ((newLayout || !read) && !writeSample(message, translator, layout)) {
			return;
		}
		jdbc.sql("INSERT INTO order_email (message_id, store, signature, was_read, seen_at) VALUES (:id, :store, :signature, :read, :at)")
			.param("id", message.messageId())
			.param("store", store)
			.param("signature", layout)
			.param("read", read ? 1 : 0)
			.param("at", clock.instant().toString())
			.update();
	}

	/** Grava o esqueleto, se o arquivo ainda não existe. Falso se não deu (o email é visto de novo no próximo evento). */
	private boolean writeSample(MailMessage message, OrderTranslator translator, String layout) {
		Path file = samples.resolve(folderName(translator.store())).resolve(layout + ".html");
		if (Files.exists(file)) {
			return true;
		}
		try {
			Files.createDirectories(file.getParent());
			Files.writeString(file, LayoutSkeleton.of(message.html(), translator.labels()), StandardCharsets.UTF_8);
			return true;
		}
		catch (IOException | RuntimeException e) {
			log.warn("O esqueleto do email de {} não foi gravado: {}", translator.store(), e.getMessage());
			return false;
		}
	}

	private static String folderName(String store) {
		return store.replaceAll("[^\\p{L}\\p{N} .-]", "_");
	}

	@Override
	public List<NewLayout> newLayouts(LocalDate from, LocalDate to) {
		record Row(String store, String signature, Instant at) {
		}
		List<Row> rows = jdbc.sql("SELECT store, signature, MIN(seen_at) AS first FROM order_email GROUP BY store, signature")
			.query((rs, i) -> new Row(rs.getString("store"), rs.getString("signature"), Instant.parse(rs.getString("first"))))
			.list();
		List<NewLayout> out = new ArrayList<>();
		for (Row row : rows) {
			if (within(row.at(), from, to)) {
				out.add(new NewLayout(row.store(), row.signature(), row.at()));
			}
		}
		out.sort(java.util.Comparator.comparing(NewLayout::at).thenComparing(NewLayout::store));
		return out;
	}

	@Override
	public Map<String, Integer> unreadByStore(LocalDate from, LocalDate to) {
		record Row(String store, Instant at) {
		}
		List<Row> rows = jdbc.sql("SELECT store, seen_at FROM order_email WHERE was_read = 0")
			.query((rs, i) -> new Row(rs.getString("store"), Instant.parse(rs.getString("seen_at"))))
			.list();
		Map<String, Integer> out = new TreeMap<>();
		for (Row row : rows) {
			if (within(row.at(), from, to)) {
				out.merge(row.store(), 1, Integer::sum);
			}
		}
		return out;
	}

	private boolean within(Instant at, LocalDate from, LocalDate to) {
		LocalDate day = at.atZone(clock.getZone()).toLocalDate();
		return !day.isBefore(from) && !day.isAfter(to);
	}
}
