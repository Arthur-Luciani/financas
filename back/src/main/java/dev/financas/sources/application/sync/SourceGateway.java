package dev.financas.sources.application.sync;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import dev.financas.sources.domain.connection.SourceItem;
import dev.financas.sources.domain.snapshot.SourceAccount;
import dev.financas.sources.domain.snapshot.SourceTransaction;

/**
 * Port da fonte (o Pluggy): lê o que ela tem, já traduzido para o vocabulário do Livro, junto com o
 * dado bruto. Nunca escreve nada na fonte.
 *
 * <p>Todos os métodos lançam {@link SourceException} se a fonte não responde ou recusa.
 */
public interface SourceGateway {

	/** A credencial da fonte está configurada (sem dizer qual é)? */
	boolean configured();

	/** Onde o usuário põe a credencial, para a mensagem de quando ela falta ("o arquivo X"). */
	String credentialsLocation();

	/** O fuso em que a fonte data as coisas: o dia do retrato sai dele. */
	ZoneId zone();

	/** O início do histórico que o usuário escolheu (a primeira sincronização não lê antes); nulo = o que a fonte libera. */
	LocalDate historyStart();

	SourceItem item(String itemId);

	List<Fetched<SourceAccount>> accounts(String itemId);

	/** As transações da conta com data a partir de {@code from}, inclusive as datadas no futuro. */
	List<Fetched<SourceTransaction>> transactions(String accountExternalId, LocalDate from);

	/**
	 * Um dado como chegou da fonte e a tradução dele.
	 *
	 * @param payload    o JSON como chegou
	 * @param translated nulo se não vira nada no Livro (valor zero, ou algo que o Cofre não entende): o registro
	 *                   fica guardado mesmo assim
	 */
	record Fetched<T>(String externalId, String providerId, String payload, T translated) {
	}
}
