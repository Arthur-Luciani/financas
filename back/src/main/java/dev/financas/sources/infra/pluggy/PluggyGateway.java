package dev.financas.sources.infra.pluggy;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import tools.jackson.databind.JsonNode;

import dev.financas.sources.application.sync.SourceException;
import dev.financas.sources.application.sync.SourceGateway;
import dev.financas.sources.domain.connection.SourceItem;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.domain.snapshot.SourceTransaction;

/** A fonte Pluggy: o cliente HTTP mais o tradutor, com o JSON de cada coisa para o registro de origem. */
public class PluggyGateway implements SourceGateway {

	private static final Logger log = LoggerFactory.getLogger(PluggyGateway.class);

	private final PluggyClient client;

	private final PluggyTranslator translator;

	private final PluggySettings settings;

	public PluggyGateway(PluggyClient client, PluggyTranslator translator, PluggySettings settings) {
		this.client = client;
		this.translator = translator;
		this.settings = settings;
	}

	@Override
	public boolean configured() {
		return settings.credentials().isPresent();
	}

	@Override
	public String credentialsLocation() {
		return settings.credentialsFile().toString();
	}

	@Override
	public LocalDate historyStart() {
		return settings.since().orElse(null);
	}

	@Override
	public ZoneId zone() {
		return PluggyTranslator.ZONE;
	}

	@Override
	public SourceItem item(String itemId) {
		JsonNode item = client.item(itemId);
		return translated(item, translator::item);
	}

	@Override
	public List<Fetched<SourceAccount>> accounts(String itemId) {
		return client.accounts(itemId)
			.stream()
			.map(node -> new Fetched<>(text(node, "id"), null, node.toString(), translated(node, translator::account)))
			.toList();
	}

	@Override
	public List<Fetched<SourceTransaction>> transactions(String accountExternalId, LocalDate from) {
		return client.transactions(accountExternalId, from)
			.stream()
			.map(node -> new Fetched<>(text(node, "id"), text(node, "providerId"), node.toString(),
					translatedOrNull(node, translator::transaction)))
			.toList();
	}

	/**
	 * Uma transação que o Cofre não entende (valor com mais de duas casas, sem data) não para as
	 * outras: fica sem tradução (o registro de origem é guardado) e vai para o log.
	 */
	static <T> T translatedOrNull(JsonNode node, Function<JsonNode, T> translation) {
		try {
			return translation.apply(node);
		}
		catch (RuntimeException e) {
			log.warn("Transação do Pluggy ignorada ({}): {}", text(node, "id"), e.getMessage());
			return null;
		}
	}

	/** O que o tradutor não entende é erro da fonte, não da entrada do usuário. */
	private static <T> T translated(JsonNode node, Function<JsonNode, T> translation) {
		try {
			return translation.apply(node);
		}
		catch (RuntimeException e) {
			throw new SourceException("O Pluggy mandou algo que o Cofre não entende (" + text(node, "id") + "): "
					+ e.getMessage(), e);
		}
	}

	private static String text(JsonNode node, String field) {
		JsonNode value = node.path(field);
		return value.isString() ? value.asString() : null;
	}
}
