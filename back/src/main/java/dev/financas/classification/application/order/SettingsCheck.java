package dev.financas.classification.application.order;

/** O resultado de um teste de conexão da configuração: deu certo ou não, com a mensagem em português. */
public record SettingsCheck(boolean ok, String message) {

	public static SettingsCheck ok(String message) {
		return new SettingsCheck(true, message);
	}

	public static SettingsCheck failed(String message) {
		return new SettingsCheck(false, message);
	}
}
