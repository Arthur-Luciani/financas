package dev.financas.boot.web.host;

import java.util.List;
import java.util.Locale;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Os nomes que o Cofre atende ({@code cofre.web.allowed-hosts}), sem a porta. Um nome que começa
 * com ponto ({@code .ts.net}) vale para os nomes que terminam nele ({@code pc.tailnet.ts.net}).
 */
@ConfigurationProperties(prefix = "cofre.web")
record HostProperties(List<String> allowedHosts) {

	HostProperties {
		allowedHosts = allowedHosts == null ? List.of()
				: allowedHosts.stream().map(host -> host.strip().toLowerCase(Locale.ROOT)).toList();
	}

	boolean allows(String host) {
		if (host == null || host.isBlank()) {
			return false;
		}
		String name = host.toLowerCase(Locale.ROOT);
		return allowedHosts.stream()
			.anyMatch(allowed -> allowed.startsWith(".") ? name.endsWith(allowed) && name.length() > allowed.length()
					: name.equals(allowed));
	}
}
