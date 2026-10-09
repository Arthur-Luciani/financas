package dev.financas.classification.domain;

import java.util.List;

import dev.financas.ledger.domain.Contas;
import dev.financas.ledger.domain.Transacoes;
import dev.financas.ledger.domain.account.Account;
import dev.financas.ledger.domain.account.SystemAccount;

/**
 * Um plano de contas pronto para os testes da Classificação: as contas suas, algumas categorias e
 * as contas de sistema que o classificador procura. "A classificar" é a mesma dos
 * {@link Transacoes}, para as pendentes criadas lá.
 */
public final class Plano {

	public final Account corrente = Contas.umaCorrente();

	public final Account poupanca = Contas.umaPoupanca();

	public final Account cartao = Contas.umCartao();

	public final Account esporte = Contas.umaCategoria("Esporte");

	public final Account pessoas = Contas.umaCategoria("Pessoas");

	public final Account restaurantes = Contas.umaCategoria("Restaurantes");

	public final Account transporte = Contas.umaCategoria("Transporte");

	public final Account hobbies = Contas.umaCategoria("Hobbies");

	public final Account aClassificar = Transacoes.A_CLASSIFICAR;

	public final Account saldoInicial = Contas.saldoInicial();

	public final Account proprias = Contas.propriasNaoAcompanhadas();

	public final Account receitas = Contas.persistida(Account.system(SystemAccount.INCOME));

	public final Account rendimentos = Contas.persistida(Account.system(SystemAccount.YIELD));

	public List<Account> contas() {
		return List.of(corrente, poupanca, cartao, esporte, pessoas, restaurantes, transporte, hobbies, aClassificar,
				saldoInicial, proprias, receitas, rendimentos);
	}
}
