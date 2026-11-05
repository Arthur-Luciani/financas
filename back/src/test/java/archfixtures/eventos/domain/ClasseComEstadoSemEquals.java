package archfixtures.eventos.domain;

/** Viola a regra 7: classe de primeiro nível do domínio com estado e sem equals/hashCode. */
public class ClasseComEstadoSemEquals {

	private final String valor;

	public ClasseComEstadoSemEquals(String valor) {
		this.valor = valor;
	}

	public String valor() {
		return valor;
	}

}
