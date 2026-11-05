package archfixtures.eventos.domain;

import java.util.Objects;

/** Cumpre a regra 7, com uma aninhada que a regra ignora. */
public class ClasseComEquals {

	private final String valor;

	public ClasseComEquals(String valor) {
		this.valor = valor;
	}

	@Override
	public boolean equals(Object other) {
		return other instanceof ClasseComEquals that && Objects.equals(valor, that.valor);
	}

	@Override
	public int hashCode() {
		return Objects.hashCode(valor);
	}

	static final class Builder {

		private String valor;

		Builder valor(String v) {
			this.valor = v;
			return this;
		}

		String valor() {
			return valor;
		}

	}

}
