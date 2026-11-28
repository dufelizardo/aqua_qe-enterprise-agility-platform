package br.com.aquaqe.platform.identity;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.SimpleUrlAuthenticationFailureHandler;
import org.springframework.security.web.authentication.logout.LogoutHandler;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import br.com.aquaqe.platform.events.DomainEvents;
import br.com.aquaqe.platform.events.EventEnvelope.Aggregate;
import br.com.aquaqe.platform.shared.ApiException;
import br.com.aquaqe.platform.shared.SecurityLog;
import br.com.aquaqe.platform.shared.SecurityLog.Outcome;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Eventos de sessão na trilha de auditoria (#109; doc/SECURITY.md, seção 6). Vão para a trilha o login pelo navegador,
 * a falha no retorno do login, o login recusado de conta anonimizada, o logout e a troca de persona do modo dev. Todos
 * vão também para o log de segurança ({@link SecurityLog}). As falhas de senha acontecem no Keycloak e ficam nos eventos
 * do realm. Cada evento é gravado numa transação própria: a sessão já está decidida quando ele é registrado.
 */
@Component
class SessionEvents {

	static final String PERSON = "PERSON";

	private final DomainEvents events;
	private final CurrentUser currentUser;
	private final SecurityLog security;
	private final TransactionTemplate separate;

	SessionEvents(DomainEvents events, CurrentUser currentUser, SecurityLog security,
			PlatformTransactionManager transactions) {
		this.events = events;
		this.currentUser = currentUser;
		this.security = security;
		this.separate = new TransactionTemplate(transactions);
		this.separate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
	}

	/** Login concluído pelo navegador (BFF, ADR-16). O token Bearer das integrações não é login: não entra aqui. */
	@EventListener
	void loggedIn(InteractiveAuthenticationSuccessEvent event) {
		if (!(event.getAuthentication() instanceof OAuth2AuthenticationToken)) {
			return;
		}
		try {
			UserAccount account = separate.execute(status -> currentUser.require());
			publish("session.login", account.id(), new Aggregate(PERSON, account.id(), null), Map.of("method", "OIDC"));
			security.record("session.login", Outcome.SUCCESS, Map.of("method", "OIDC"));
		}
		catch (ApiException refused) {
			if (refused.status() != HttpStatus.FORBIDDEN) {
				throw refused;
			}
			// Conta anonimizada (#32): o IdP autenticou, mas a plataforma recusa.
			publish("session.login_refused", null, new Aggregate("SESSION", null, null), Map.of("reason", refused.code()));
			security.record("session.login_refused", Outcome.DENIED, Map.of("reason", refused.code()));
		}
	}

	/** Falha no retorno do login (erro do IdP, estado inválido): registra e segue para a página de erro padrão. */
	AuthenticationFailureHandler loginFailureHandler() {
		AuthenticationFailureHandler fallback = new SimpleUrlAuthenticationFailureHandler("/login?error");
		return (HttpServletRequest request, HttpServletResponse response, AuthenticationException failure) -> {
			String error = failure instanceof OAuth2AuthenticationException oauth
					? oauth.getError().getErrorCode()
					: failure.getClass().getSimpleName();
			publish("session.login_failed", null, new Aggregate("SESSION", null, null), Map.of("error", error));
			security.record("session.login_failed", Outcome.FAILURE, Map.of("error", error));
			fallback.onAuthenticationFailure(request, response, failure);
		};
	}

	/** Logout: roda antes de a sessão ser limpa, ainda com o usuário da requisição. */
	LogoutHandler logoutHandler() {
		return (HttpServletRequest request, HttpServletResponse response, Authentication authentication) -> {
			if (authentication == null) {
				return;
			}
			try {
				UserAccount account = separate.execute(status -> currentUser.require());
				publish("session.logout", account.id(), new Aggregate(PERSON, account.id(), null), Map.of());
				security.record("session.logout", Outcome.SUCCESS, Map.of());
			}
			catch (ApiException ignored) {
				// Sem conta (anonimizada): não há quem registrar; o logout segue.
			}
		};
	}

	/** Troca de persona no modo dev (ADR-17): quem era e quem passa a ser. */
	void personaChanged(String from, String to) {
		UserAccount account = separate.execute(status -> currentUser.require());
		Map<String, Object> before = new LinkedHashMap<>();
		before.put("persona", from);
		separate.executeWithoutResult(status -> events.publish("session.persona_changed", account.id(), null,
			new Aggregate(PERSON, account.id(), null), Map.of(), before, Map.of("persona", to)));
		security.record("session.persona_changed", Outcome.SUCCESS, Map.of("from", String.valueOf(from), "to", to));
	}

	private void publish(String type, UUID actor, Aggregate target, Map<String, Object> details) {
		separate.executeWithoutResult(status -> events.publish(type, actor, null, target, Map.of(), null, details));
	}
}
