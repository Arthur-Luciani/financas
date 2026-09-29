package dev.financas.infra.statement;

import java.io.IOException;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import dev.financas.application.statement.StatementReader;
import dev.financas.application.statement.UnreadableStatementException;
import dev.financas.domain.statement.ParsedStatement;

/**
 * Implementacao do port {@link StatementReader} para o PDF mensal do Santander: extrai o
 * texto com PDFBox e entrega a {@link SantanderStatementParser}.
 *
 * O texto sai na ordem do conteudo do PDF ({@code sortByPosition=false}, o padrao). Nessa
 * ordem, cada movimentacao aparece com a descricao antes da linha de documento + valor,
 * que e o que o parser espera; ordenando por posicao, o valor ficaria na mesma linha da
 * primeira parte da descricao e a continuacao viria depois.
 */
@Component
class PdfStatementReader implements StatementReader {

	private final SantanderStatementParser parser = new SantanderStatementParser();

	@Override
	public ParsedStatement read(byte[] file) {
		return parser.parse(extractText(file));
	}

	static String extractText(byte[] file) {
		try (PDDocument document = Loader.loadPDF(file)) {
			return new PDFTextStripper().getText(document);
		}
		catch (IOException e) {
			throw new UnreadableStatementException("O arquivo não é um PDF válido", e);
		}
	}
}
