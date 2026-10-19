package dev.financas.boot.application.update;

import java.time.Instant;
import java.util.Optional;

import dev.financas.boot.domain.update.ReleaseSelection.Offer;
import dev.financas.boot.domain.update.UpdateProgress;

/**
 * O que o app sabe da atualização: a versão no ar, a versão nova (com as notas), se deu para
 * consultar as releases e quando, em que pé está uma atualização pedida, onde fica o token e a pasta
 * dos dados.
 *
 * @param checkedAt quando as releases foram consultadas (com sucesso ou não); vazio se nunca
 * @param dataDir   a pasta dos dados do Cofre que está rodando (banco, token, credenciais do Pluggy)
 */
public record UpdateStatus(String current, Optional<Offer> offer, Check check, Optional<Instant> checkedAt,
		UpdateProgress progress, String tokenLocation, String dataDir) {

	/** Como foi a consulta às releases. */
	public enum Check {
		/** Consultou (com ou sem versão nova). */
		OK,
		/** O catálogo não respondeu (fora do ar, lento ou com resposta estranha). */
		UNAVAILABLE,
		/** Sem o arquivo do token: não consulta. */
		NO_TOKEN,
		/** O token foi recusado (vencido, revogado ou sem acesso ao repositório). */
		TOKEN_REJECTED,
		/** Atualizar pelo app está desligado (o desenvolvimento; o serviço instalado liga). */
		DISABLED
	}
}
