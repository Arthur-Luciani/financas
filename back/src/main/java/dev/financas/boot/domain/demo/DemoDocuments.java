package dev.financas.boot.domain.demo;

import java.util.Random;

/**
 * CPF e CNPJ da demonstração (ADR-0024, item 3): saem de uma chave, sempre iguais para a mesma chave, e o
 * último dígito verificador é errado de propósito, para nenhum coincidir com o documento de alguém de verdade.
 */
final class DemoDocuments {

	private static final int[] CNPJ_WEIGHTS_1 = { 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2 };

	private static final int[] CNPJ_WEIGHTS_2 = { 6, 5, 4, 3, 2, 9, 8, 7, 6, 5, 4, 3, 2 };

	private DemoDocuments() {
	}

	/** {@code 123.456.789-00}, com o segundo dígito verificador trocado. */
	static String cpf(String key) {
		Random random = new Random(key.hashCode());
		int[] digits = new int[11];
		for (int i = 0; i < 9; i++) {
			digits[i] = random.nextInt(10);
		}
		digits[9] = cpfDigit(digits, 9, 10);
		digits[10] = (cpfDigit(digits, 10, 11) + 1) % 10;
		return "%d%d%d.%d%d%d.%d%d%d-%d%d".formatted(box(digits));
	}

	/** {@code 12.345.678/0001-00}, com o segundo dígito verificador trocado. */
	static String cnpj(String key) {
		return cnpj(key, 1);
	}

	/** O CNPJ da filial {@code branch} da empresa de {@code key}: o mesmo CNPJ base (8 dígitos), outra filial. */
	static String cnpj(String key, int branch) {
		Random random = new Random(key.hashCode());
		int[] digits = new int[14];
		for (int i = 0; i < 8; i++) {
			digits[i] = random.nextInt(10);
		}
		digits[8] = 0;
		digits[9] = 0;
		digits[10] = branch / 10 % 10;
		digits[11] = branch % 10;
		digits[12] = cnpjDigit(digits, CNPJ_WEIGHTS_1);
		digits[13] = (cnpjDigit(digits, CNPJ_WEIGHTS_2) + 1) % 10;
		return "%d%d.%d%d%d.%d%d%d/%d%d%d%d-%d%d".formatted(box(digits));
	}

	private static int cpfDigit(int[] digits, int length, int firstWeight) {
		int sum = 0;
		for (int i = 0; i < length; i++) {
			sum += digits[i] * (firstWeight - i);
		}
		int rest = sum * 10 % 11;
		return rest == 10 ? 0 : rest;
	}

	private static int cnpjDigit(int[] digits, int[] weights) {
		int sum = 0;
		for (int i = 0; i < weights.length; i++) {
			sum += digits[i] * weights[i];
		}
		int rest = sum % 11;
		return rest < 2 ? 0 : 11 - rest;
	}

	private static Object[] box(int[] digits) {
		Object[] boxed = new Object[digits.length];
		for (int i = 0; i < digits.length; i++) {
			boxed[i] = digits[i];
		}
		return boxed;
	}
}
