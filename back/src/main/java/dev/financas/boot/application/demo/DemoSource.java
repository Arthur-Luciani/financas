package dev.financas.boot.application.demo;

import dev.financas.boot.domain.demo.DemoLife;

/** A fonte da demonstração como o semeador a vê: a vida fictícia e o aviso de que o primeiro retrato já foi lido. */
public interface DemoSource {

	/** A única conexão da fonte da demonstração. */
	String ITEM_ID = "demo";

	/** A vida que a fonte entrega. */
	DemoLife life();

	/** O próximo "Sincronizar agora" lê o segundo retrato: o dia de hoje e os pendentes efetivados. */
	void advance();
}
