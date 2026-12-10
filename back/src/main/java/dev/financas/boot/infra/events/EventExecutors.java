package dev.financas.boot.infra.events;

import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;

/**
 * Os executores do trabalho em segundo plano (ADR-0045): uma thread por trabalho, com nome, daemon, e o listener de
 * evento escolhe o dele em {@code @Async("eventos-cnpj")}. Liga o {@code @Async} e o agendador do Spring (o despertador
 * {@link EventRetry} agenda nele; o reenvio só põe a publicação na fila do executor do trabalho).
 *
 * A exceção que o listener deixa escapar vai para o {@link EventRetry}, que a classifica.
 */
@Configuration
@EnableAsync
@EnableScheduling
class EventExecutors implements AsyncConfigurer {

	private static final Logger log = LoggerFactory.getLogger(EventExecutors.class);

	/** O executor da consulta de CNPJ. */
	static final String CNPJ = "eventos-cnpj";

	/** O executor da busca e da leitura dos pedidos do email. */
	static final String PEDIDOS = "eventos-pedidos";

	private final ObjectProvider<EventRetry> retry;

	private final EventWorkGate gate;

	EventExecutors(ObjectProvider<EventRetry> retry, EventWorkGate gate) {
		this.retry = retry;
		this.gate = gate;
	}

	@Bean(name = CNPJ)
	ThreadPoolTaskExecutor cnpjExecutor() {
		return single(CNPJ, gate);
	}

	@Bean(name = PEDIDOS)
	ThreadPoolTaskExecutor pedidosExecutor() {
		return single(PEDIDOS, gate);
	}

	@Override
	public Executor getAsyncExecutor() {
		return null;
	}

	@Override
	public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
		return (error, method, params) -> {
			EventRetry r = retry.getIfAvailable();
			if (r == null) {
				log.warn("Listener {} falhou: {}", method.getName(), error.toString(), error);
			}
			else {
				r.listenerFailed(error);
			}
		};
	}

	private static ThreadPoolTaskExecutor single(String name, EventWorkGate gate) {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(1);
		executor.setMaxPoolSize(1);
		executor.setThreadNamePrefix(name + "-");
		executor.setDaemon(true);
		executor.setTaskDecorator(gate::guard);
		executor.setWaitForTasksToCompleteOnShutdown(false);
		return executor;
	}
}
