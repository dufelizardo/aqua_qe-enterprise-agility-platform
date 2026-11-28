package br.com.aquaqe.platform.identity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.event.InteractiveAuthenticationSuccessEvent;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import br.com.aquaqe.platform.events.OutboxRelay;
import io.micrometer.core.instrument.MeterRegistry;

/** Eventos de sessão na trilha e eventos de segurança no log e na métrica (#109; doc/SECURITY.md, seção 6). */
@SpringBootTest(properties = "aquaqe.events.relay.enabled=false")
@AutoConfigureMockMvc
@Testcontainers
class SessionEventsIntegrationTests {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	OutboxRelay relay;

	@Autowired
	ApplicationEventPublisher publisher;

	@Autowired
	MeterRegistry meters;

	@AfterEach
	void clearContext() {
		SecurityContextHolder.clearContext();
	}

	@Test
	void loginPeloNavegadorEntraNaTrilhaComAPessoa() {
		login("sub-login", "se.login");
		relay.drain();
		UUID account = account("sub-login");
		Map<String, Object> row = last("session.login");
		assertThat(row.get("actor_id")).isEqualTo(account);
		assertThat(row.get("target_type")).isEqualTo("PERSON");
		assertThat(row.get("target_id")).isEqualTo(account);
		assertThat(String.valueOf(row.get("after"))).contains("OIDC");
	}

	@Test
	void loginDeContaAnonimizadaEhRegistradoComoRecusado() throws Exception {
		mvc.perform(get("/api/v1/me").with(user("sub-removida", "se.removida"))).andExpect(status().isOk());
		jdbc.update("update identity.user_account set subject = ? where subject = ?",
			IdentityPersonalData.anonymizedSubject("sub-removida"), "sub-removida");
		login("sub-removida", "se.removida");
		relay.drain();
		Map<String, Object> row = last("session.login_refused");
		assertThat(row.get("actor_id")).isNull();
		assertThat(String.valueOf(row.get("after"))).contains("ACCOUNT_ANONYMIZED");
	}

	@Test
	void falhaNoRetornoDoLoginEntraNaTrilhaESegueParaOErro() throws Exception {
		// Sem a requisição de autorização guardada na sessão: o retorno é recusado.
		mvc.perform(get("/login/oauth2/code/keycloak").param("code", "codigo").param("state", "estado"))
			.andExpect(status().is3xxRedirection())
			.andExpect(redirectedUrl("/login?error"));
		relay.drain();
		Map<String, Object> row = last("session.login_failed");
		assertThat(row.get("actor_id")).isNull();
		assertThat(row.get("target_type")).isEqualTo("SESSION");
		assertThat(String.valueOf(row.get("after"))).contains("authorization_request_not_found");
	}

	@Test
	void logoutEntraNaTrilhaComAPessoa() throws Exception {
		mvc.perform(get("/api/v1/me").with(user("sub-logout", "se.logout"))).andExpect(status().isOk());
		mvc.perform(post("/logout").with(csrf()).accept(MediaType.APPLICATION_JSON)
				.with(oidcLogin().idToken(token -> token.subject("sub-logout").claim("preferred_username", "se.logout"))))
			.andExpect(status().isOk());
		relay.drain();
		assertThat(last("session.logout").get("actor_id")).isEqualTo(account("sub-logout"));
	}

	@Test
	void tokenRecusadoEAcessoNegadoVaoSoParaOLogEAMetrica() throws Exception {
		double rejected = count("auth.token_rejected", "failure");
		double denied = count("access.denied", "denied");

		mvc.perform(get("/api/v1/me").header("Authorization", "Bearer nao-eh-um-jwt"))
			.andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/audit-events").with(user("sub-curioso", "se.curioso")))
			.andExpect(status().isForbidden());

		assertThat(count("auth.token_rejected", "failure")).isEqualTo(rejected + 1);
		assertThat(count("access.denied", "denied")).isEqualTo(denied + 1);
		// Recusas não vão para a trilha (são muitas): nenhum evento desses tipos na outbox.
		assertThat(jdbc.queryForObject(
				"select count(*) from events.outbox_event where type like 'auth.%' or type like 'access.%'", Long.class))
			.isZero();
	}

	// ------------------------------------------------------------------------------------------------ apoio

	/** O que o filtro de login OIDC faz ao concluir: contexto com a pessoa e o evento de login interativo. */
	private void login(String subject, String username) {
		OidcIdToken idToken = new OidcIdToken("id-token", Instant.now(), Instant.now().plusSeconds(60),
			Map.of("sub", subject, "preferred_username", username, "name", username));
		OAuth2AuthenticationToken authentication = new OAuth2AuthenticationToken(
			new DefaultOidcUser(List.of(new SimpleGrantedAuthority("OIDC_USER")), idToken), List.of(), "keycloak");
		SecurityContextHolder.getContext().setAuthentication(authentication);
		publisher.publishEvent(new InteractiveAuthenticationSuccessEvent(authentication, getClass()));
	}

	private UUID account(String subject) {
		return jdbc.queryForObject("select id from identity.user_account where subject = ?", UUID.class, subject);
	}

	private Map<String, Object> last(String action) {
		return jdbc.queryForMap("""
				select actor_id, target_type, target_id, after::text as after from audit.audit_event
				 where action = ? order by sequence desc limit 1
				""", action);
	}

	private double count(String type, String outcome) {
		var counter = meters.find("aquaqe.security.events").tag("type", type).tag("outcome", outcome).counter();
		return counter == null ? 0 : counter.count();
	}

	private static org.springframework.test.web.servlet.request.RequestPostProcessor user(String subject, String username) {
		return jwt().jwt(token -> token.subject(subject).claim("preferred_username", username).claim("name", username));
	}
}
