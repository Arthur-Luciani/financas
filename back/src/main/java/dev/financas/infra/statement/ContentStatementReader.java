package dev.financas.infra.statement;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import dev.financas.application.statement.StatementReader;
import dev.financas.application.statement.UnreadableStatementException;
import dev.financas.domain.statement.ParsedStatement;

/**
 * Implementacao do port {@link StatementReader}: descobre o que e o arquivo pelo
 * conteudo, nunca pelo nome/extensao.
 *
 * <ol>
 * <li>PDF (cabecalho {@code %PDF-}): extrai o texto com PDFBox e pergunta a cada
 * {@link StatementFormat} se o reconhece.</li>
 * <li>OFX (cabecalho {@code OFXHEADER} ou tag {@code <OFX>}): reconhecido, mas ainda nao
 * suportado - mensagem clara em vez de "PDF invalido".</li>
 * <li>Qualquer outra coisa, ou PDF que nenhum formato reconhece: "formato nao
 * reconhecido", listando os formatos suportados.</li>
 * </ol>
 *
 * O texto do PDF sai na ordem do conteudo ({@code sortByPosition=false}, o padrao): nessa
 * ordem, cada movimentacao aparece com a descricao antes da linha de documento + valor,
 * que e o que o parser do Santander espera.
 */
@Component
class ContentStatementReader implements StatementReader {

	private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.US_ASCII);

	private final List<StatementFormat> formats;

	ContentStatementReader(List<StatementFormat> formats) {
		this.formats = List.copyOf(formats);
	}

	@Override
	public ParsedStatement read(byte[] file) {
		if (startsWith(file, PDF_MAGIC)) {
			String text = extractText(file);
			return formats.stream()
				.filter(f -> f.recognizes(text))
				.findFirst()
				.orElseThrow(() -> unrecognized("É um PDF, mas não é um extrato que eu conheça."))
				.parse(text);
		}
		if (looksLikeOfx(file)) {
			throw new UnreadableStatementException(
					"É um arquivo OFX. Ainda não leio OFX; por enquanto, use o " + supported() + ".");
		}
		throw unrecognized("Não é um PDF de extrato.");
	}

	static String extractText(byte[] file) {
		try (PDDocument document = Loader.loadPDF(file)) {
			return new PDFTextStripper().getText(document);
		}
		catch (IOException e) {
			throw new UnreadableStatementException("O arquivo parece um PDF, mas está corrompido ou protegido.", e);
		}
	}

	private UnreadableStatementException unrecognized(String what) {
		return new UnreadableStatementException(what + " Formatos suportados: " + supported() + ".");
	}

	private String supported() {
		return formats.stream().map(StatementFormat::description).collect(Collectors.joining(", "));
	}

	private static boolean startsWith(byte[] file, byte[] prefix) {
		// alguns geradores colocam bytes antes do cabecalho; o padrao PDF tolera ate 1024
		int limit = Math.min(file.length, 1024);
		for (int i = 0; i + prefix.length <= limit; i++) {
			if (Arrays.equals(file, i, i + prefix.length, prefix, 0, prefix.length)) {
				return true;
			}
		}
		return false;
	}

	private static boolean looksLikeOfx(byte[] file) {
		String head = new String(file, 0, Math.min(file.length, 2048), StandardCharsets.ISO_8859_1);
		return head.contains("OFXHEADER") || head.toUpperCase().contains("<OFX>");
	}
}
