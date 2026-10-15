package dev.financas.boot.application.access;

import java.util.Optional;

/** Port: o endereço do Cofre no tailnet, que o serviço recebe do motor de instalação. */
public interface AccessSettings {

	/** O endereço como foi configurado ({@code https://<pc>.<tailnet>.ts.net:7320}), vazio sem o Tailscale. */
	Optional<String> tailnetUrl();
}
