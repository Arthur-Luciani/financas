package dev.financas.boot.support.sensors;

import java.io.IOException;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import javax.sql.DataSource;

import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Liga os sensores do banco num contexto de teste (ADR-0052, item 2): o {@code DataSource} observado
 * ({@link JdbcObserver}), uma {@link WorkUnit} por requisição HTTP (o filtro de maior precedência) e uma por execução
 * nos executores dos eventos (ADR-0045). O {@code FlowTest} a importa e recolhe as unidades depois de cada teste.
 */
@TestConfiguration(proxyBeanMethods = false)
public class SensorsConfig {

	/** O prefixo dos executores dos eventos ({@code eventos-cnpj}, {@code eventos-pedidos}). */
	static final String EVENT_EXECUTORS = "eventos-";

	/** As requisições cuja unidade ainda não foi entregue: a resposta pode chegar ao cliente antes do fim do filtro. */
	private static final AtomicInteger REQUESTS_IN_FLIGHT = new AtomicInteger();

	/**
	 * Espera as requisições em andamento entregarem a unidade (até {@code limit}): o cliente do teste pode receber a
	 * resposta antes de o filtro terminar.
	 */
	public static void awaitRequests(Duration limit) {
		long deadline = System.nanoTime() + limit.toNanos();
		while (REQUESTS_IN_FLIGHT.get() > 0 && System.nanoTime() < deadline) {
			try {
				Thread.sleep(1);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	@Bean
	static BeanPostProcessor sensorsObserveTheDatabase() {
		return new BeanPostProcessor() {
			@Override
			public Object postProcessBeforeInitialization(Object bean, String beanName) {
				// antes do afterPropertiesSet: o executor só lê o decorador ao iniciar
				if (bean instanceof ThreadPoolTaskExecutor executor && beanName.startsWith(EVENT_EXECUTORS)) {
					executor.setTaskDecorator(unitPerExecution(beanName));
				}
				return bean;
			}

			@Override
			public Object postProcessAfterInitialization(Object bean, String beanName) {
				return bean instanceof DataSource dataSource ? JdbcObserver.wrap(dataSource) : bean;
			}
		};
	}

	@Bean
	FilterRegistrationBean<OncePerRequestFilter> sensorsUnitPerRequest() {
		FilterRegistrationBean<OncePerRequestFilter> registration = new FilterRegistrationBean<>(new UnitPerRequest());
		registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
		return registration;
	}

	static TaskDecorator unitPerExecution(String executor) {
		return task -> () -> {
			WorkUnit unit = WorkUnit.open(executor);
			try {
				task.run();
			}
			finally {
				unit.close();
				WorkUnit.finished(unit);
			}
		};
	}

	/** A unidade da requisição, com o nome do método e do padrão da rota ({@code GET /api/transactions/{id}}). */
	static final class UnitPerRequest extends OncePerRequestFilter {

		@Override
		protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
				throws ServletException, IOException {
			REQUESTS_IN_FLIGHT.incrementAndGet();
			WorkUnit unit = WorkUnit.open(request.getMethod() + " " + request.getRequestURI());
			try {
				chain.doFilter(request, response);
			}
			finally {
				unit.close();
				Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
				if (pattern != null) {
					unit.rename(request.getMethod() + " " + pattern);
				}
				WorkUnit.finished(unit);
				REQUESTS_IN_FLIGHT.decrementAndGet();
			}
		}

	}

}
