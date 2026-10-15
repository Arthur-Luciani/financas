package dev.financas.boot.infra.access;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * {@code cofre.acesso.tailnet-url}: o endereço do Cofre no tailnet, passado pelo motor de instalação
 * na linha de comando do serviço (vazio sem o Tailscale e no desenvolvimento).
 */
@ConfigurationProperties(prefix = "cofre.acesso")
record AccessProperties(String tailnetUrl) {
}
