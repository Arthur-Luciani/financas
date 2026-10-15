package dev.financas.boot.infra.update;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;

import dev.financas.boot.application.update.UpdateSettings;

@Component
@EnableConfigurationProperties(UpdateProperties.class)
class PropertiesUpdateSettings implements UpdateSettings {

	private final UpdateProperties properties;

	PropertiesUpdateSettings(UpdateProperties properties) {
		this.properties = properties;
	}

	@Override
	public boolean enabled() {
		return properties.enabled();
	}

	@Override
	public String installerPrefix() {
		return properties.installerPrefix();
	}
}
