package dev.financas.classification.domain.order;

import java.time.Instant;

/**
 * O que a bandeja do Cofre contou na última consulta à API (ADR-0054). Só ela sabe se o Ollama está instalado, porque
 * o serviço não enxerga o perfil do usuário.
 *
 * @param installed se achou o programa do Ollama nos lugares que o manifesto declara
 * @param launching se ela subiu o servidor há pouco e ele ainda não respondeu
 * @param at        quando falou
 */
public record TrayReport(boolean installed, boolean launching, Instant at) {
}
