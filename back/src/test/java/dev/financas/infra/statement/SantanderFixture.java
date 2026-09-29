package dev.financas.infra.statement;

/**
 * Texto de um extrato ficticio no mesmo formato do "Extrato Consolidado Inteligente" do
 * Santander (na ordem em que o PDFBox extrai), com os casos que o parser precisa cobrir:
 * descricao em duas linhas, tudo numa linha so, data da compra na continuacao, quebra de
 * pagina no meio da movimentacao e varias linhas no mesmo dia com saldo so na ultima.
 *
 * Dados inventados - o extrato real do usuario nunca vai para o repositorio.
 */
public final class SantanderFixture {

	private SantanderFixture() {
	}

	public static final String AUGUST_2026 = """
			EXTRATO CONSOLIDADO INTELIGENTE
			agosto/2026
			Extrato_PF_A4_Inteligente - 27/11/2024
			BALP_XX_TESTE.PIM -
			Pagina: 1/3
			Resumo - agosto/2026
			Nome
			FULANO DE TAL
			Agência
			1234
			Conta Corrente
			01.000000-1
			(=) Saldo de Conta Corrente em 31/07 1.000,00
			Conta Corrente
			Movimentação
			Data Descrição Nº Documento Movimento (R$) Saldo (R$)
			SALDO EM 31/07 1.000,00
			03/08 DEBITO VISA ELECTRON BRASIL
			02/08 MERCADO EXEMPLO
			123456 50,00- 950,00
			05/08 PIX ENVIADO Pessoa Exemplo - 100,00-
			REMUNERACAO APLICACAO AUTOMATICA - 0,10 850,10
			EXTRATO CONSOLIDADO INTELIGENTE
			agosto/2026
			Extrato_PF_A4_Inteligente - 27/11/2024
			BALP_XX_TESTE.PIM -
			Pagina: 2/3
			Data Descrição Nº Documento Movimento (R$) Saldo (R$)
			06/08 TED CONTA SALARIO
			FULANO DE TAL
			- 2.000,00 2.850,10
			10/08 PIX ENVIADO OPEN FINANCE
			LOJA EXEMPLO LTDA
			- 30,00-
			PIX DEVOLVIDO LOJA EXEMPLO LTDA - 30,00 2.850,10
			SALDO EM 31/08 2.850,10
			Saldos por Período
			03 950,00 0,00 0,00 0,00 0,00 0,00 950,00
			""";
}
