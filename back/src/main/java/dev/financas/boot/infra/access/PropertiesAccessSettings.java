package dev.financas.boot.infra.access;

import java.util.Optional;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.access.AccessSettings;

/** O endereço do tailnet pelas propriedades do Cofre (o serviço não lê o {@code install.json}). */
@Component
@EnableConfigurationProperties(AccessProperties.class)
class PropertiesAccessSettings implements AccessSettings {

	private final AccessProperties properties;

	PropertiesAccessSettings(AccessProperties properties) {
		this.properties = properties;
	}

	@Override
	public Optional<String> tailnetUrl() {
		return Optional.ofNullable(properties.tailnetUrl());
	}
}
