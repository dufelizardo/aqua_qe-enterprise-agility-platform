package br.com.aquaqe.platform.shared;

import java.util.Map;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Registro dos eventos de segurança (#109; doc/SECURITY.md, seção 6; RNF-SC07). Todo evento vai para o logger
 * {@code aquaqe.security} e conta na métrica {@code aquaqe.security.events} (tags {@code type} e {@code outcome}); os
 * eventos de sessão vão também para a trilha de auditoria, pelo módulo {@code identity}. Nunca registra senha nem token.
 */
@Component
public class SecurityLog {

	/** Resultado do evento: deu certo, falhou (credencial ou retorno do IdP) ou foi recusado (sem permissão). */
	public enum Outcome {
		SUCCESS, FAILURE, DENIED
	}

	private static final Logger LOG = LoggerFactory.getLogger("aquaqe.security");

	private final MeterRegistry meters;

	SecurityLog(MeterRegistry meters) {
		this.meters = meters;
	}

	/** Registra o evento com quem fez, de onde e a correlação da requisição corrente. */
	public void record(String type, Outcome outcome, Map<String, ?> details) {
		Counter.builder("aquaqe.security.events")
			.description("Eventos de segurança por tipo e resultado (#109)")
			.tag("type", type)
			.tag("outcome", outcome.name().toLowerCase(java.util.Locale.ROOT))
			.register(meters)
			.increment();
		HttpServletRequest request = currentRequest();
		String detail = details == null ? "" : details.entrySet().stream()
			.map(entry -> entry.getKey() + "=" + entry.getValue()).collect(Collectors.joining(" "));
		String message = "security_event type={} outcome={} user={} ip={} path={} correlationId={} {}";
		Object[] args = { type, outcome, user(), request == null ? null : request.getRemoteAddr(),
			request == null ? null : request.getRequestURI(), Correlation.current().orElse(null), detail };
		if (outcome == Outcome.SUCCESS) {
			LOG.info(message, args);
		}
		else {
			LOG.warn(message, args);
		}
	}

	private static String user() {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		return authentication == null || !authentication.isAuthenticated() ? null : authentication.getName();
	}

	private static HttpServletRequest currentRequest() {
		return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
				? attributes.getRequest()
				: null;
	}
}
