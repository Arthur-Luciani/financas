package dev.financas.boot.application.update;

/** Port: a configuração da atualização pelo app. */
public interface UpdateSettings {

	/** Se o app consulta as releases (o serviço instalado liga; o desenvolvimento e os testes, não). */
	boolean enabled();

	/** O começo do nome do instalador nas releases ({@code Cofre-Setup-}). */
	String installerPrefix();
}
