package br.com.aquaqe.platform.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.oidcLogin;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.jayway.jsonpath.JsonPath;

import br.com.aquaqe.platform.events.OutboxRelay;

/**
 * Resposta a incidentes (#110; doc/SECURITY.md, lacuna S-04): revogar as sessões de uma pessoa ou de todas e exportar a
 * trilha de um período com a verificação da cadeia. Sem Keycloak no teste: o resultado no IdP é {@code NOT_APPLICABLE}.
 */
@SpringBootTest(properties = { "aquaqe.access.admin-username=ir.admin", "aquaqe.events.relay.enabled=false",
	"aquaqe.auth.idp-revocation=false" })
@AutoConfigureMockMvc
@Testcontainers
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class IncidentResponseIntegrationTests {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

	@Autowired
	MockMvc mvc;

	@Autowired
	JdbcTemplate jdbc;

	@Autowired
	OutboxRelay relay;

	@Test
	void revogarAsSessoesDeUmaPessoa() throws Exception {
		Instant before = Instant.now().minus(1, ChronoUnit.MINUTES);
		mvc.perform(get("/api/v1/me").with(user("ir.admin", before))).andExpect(status().isOk());
		String ana = JsonPath.read(mvc.perform(get("/api/v1/me").with(user("ir.ana", before)))
			.andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.id");

		mvc.perform(post("/api/v1/admin/people/{id}/sessions/revoke", ana).with(user("ir.admin", before)).with(csrf()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.personId").value(ana))
			.andExpect(jsonPath("$.idp").value("NOT_APPLICABLE"));

		// Token e sessão do navegador de antes da revogação: recusados. Outra pessoa: segue.
		mvc.perform(get("/api/v1/me").with(user("ir.ana", before)))
			.andExpect(status().isUnauthorized())
			.andExpect(jsonPath("$.code").value("SESSION_REVOKED"));
		mvc.perform(get("/api/v1/me").with(browser("ir.ana", before))).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/me").with(user("ir.admin", before))).andExpect(status().isOk());
		// Entrou de novo depois da revogação: vale.
		mvc.perform(get("/api/v1/me").with(user("ir.ana", Instant.now().plusSeconds(1)))).andExpect(status().isOk());

		relay.drain();
		Map<String, Object> row = jdbc.queryForMap("""
				select actor_id, target_type, target_id, after::text as after from audit.audit_event
				 where action = 'session.revoked' order by sequence desc limit 1
				""");
		assertThat(row.get("actor_id")).isEqualTo(account("ir.admin"));
		assertThat(row.get("target_type")).isEqualTo("PERSON");
		assertThat(row.get("target_id")).isEqualTo(UUID.fromString(ana));
		assertThat(String.valueOf(row.get("after"))).contains("NOT_APPLICABLE");
	}

	/** Por último: o marco de todas recusa os tokens "de antes" dos outros testes. */
	@Test
	@Order(Integer.MAX_VALUE)
	void revogarTodasAsSessoesInclusiveADoAdministrador() throws Exception {
		Instant before = Instant.now().minus(1, ChronoUnit.MINUTES);
		mvc.perform(get("/api/v1/me").with(user("ir.admin", before))).andExpect(status().isOk());
		mvc.perform(get("/api/v1/me").with(user("ir.leo", before))).andExpect(status().isOk());

		mvc.perform(post("/api/v1/admin/sessions/revoke").with(user("ir.admin", before)).with(csrf()))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.scope").value("ALL"));

		mvc.perform(get("/api/v1/me").with(user("ir.leo", before))).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/me").with(user("ir.admin", before))).andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/me").with(user("ir.admin", Instant.now().plusSeconds(1)))).andExpect(status().isOk());
		relay.drain();
		assertThat(jdbc.queryForObject("select count(*) from audit.audit_event where action = 'session.revoked_all'",
			Long.class)).isEqualTo(1);
	}

	@Test
	void soOAdministradorRevogaEExporta() throws Exception {
		String self = JsonPath.read(mvc.perform(get("/api/v1/me").with(user("ir.curioso", null)))
			.andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(post("/api/v1/admin/people/{id}/sessions/revoke", self).with(user("ir.curioso", null)).with(csrf()))
			.andExpect(status().isForbidden());
		mvc.perform(post("/api/v1/admin/sessions/revoke").with(user("ir.curioso", null)).with(csrf()))
			.andExpect(status().isForbidden());
		mvc.perform(get("/api/v1/audit-events/export").param("from", "2026-01-01T00:00:00Z")
				.param("to", "2027-01-01T00:00:00Z").with(user("ir.curioso", null)))
			.andExpect(status().isForbidden());
		mvc.perform(post("/api/v1/admin/people/{id}/sessions/revoke", UUID.randomUUID()).with(user("ir.admin", null))
				.with(csrf()))
			.andExpect(status().isNotFound());
	}

	@Test
	void exportarATrilhaDeUmPeriodoComAVerificacao() throws Exception {
		Instant from = Instant.now().minusSeconds(1);
		// Gera registros na trilha: criação das contas e uma revogação.
		String bia = JsonPath.read(mvc.perform(get("/api/v1/me").with(user("ir.bia", null)))
			.andReturn().getResponse().getContentAsString(), "$.id");
		mvc.perform(post("/api/v1/admin/people/{id}/sessions/revoke", bia).with(user("ir.admin", null)).with(csrf()))
			.andExpect(status().isOk());
		relay.drain();
		Instant to = Instant.now().plusSeconds(1);

		String body = mvc.perform(get("/api/v1/audit-events/export").param("from", from.toString())
				.param("to", to.toString()).with(user("ir.admin", null)))
			.andExpect(status().isOk())
			.andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.startsWith("attachment;")))
			.andExpect(jsonPath("$.verification.segment.valid").value(true))
			.andExpect(jsonPath("$.verification.trail.valid").value(true))
			.andReturn().getResponse().getContentAsString();
		List<Integer> sequences = JsonPath.read(body, "$.items[*].sequence");
		List<String> hashes = JsonPath.read(body, "$.items[*].hash");
		List<String> prevs = JsonPath.read(body, "$.items[*].prevHash");
		assertThat(sequences).isNotEmpty();
		assertThat((Integer) JsonPath.read(body, "$.count")).isEqualTo(sequences.size());
		// Trecho contíguo e encadeado: cada registro aponta para o hash do anterior.
		for (int i = 1; i < sequences.size(); i++) {
			assertThat(sequences.get(i)).isEqualTo(sequences.get(i - 1) + 1);
			assertThat(prevs.get(i)).isEqualTo(hashes.get(i - 1));
		}
		List<String> actions = JsonPath.read(body, "$.items[*].action");
		assertThat(actions).contains("session.revoked");

		relay.drain();
		Map<String, Object> exported = jdbc.queryForMap("""
				select actor_id, after::text as after from audit.audit_event
				 where action = 'audit.exported' order by sequence desc limit 1
				""");
		assertThat(exported.get("actor_id")).isEqualTo(account("ir.admin"));
		assertThat(String.valueOf(exported.get("after"))).contains("\"count\": " + sequences.size());
	}

	@Test
	void exportacaoPedePeriodoValido() throws Exception {
		mvc.perform(get("/api/v1/audit-events/export").param("to", "2027-01-01T00:00:00Z").with(user("ir.admin", null)))
			.andExpect(status().isBadRequest());
		mvc.perform(get("/api/v1/audit-events/export").param("from", "2027-01-01T00:00:00Z")
				.param("to", "2026-01-01T00:00:00Z").with(user("ir.admin", null)))
			.andExpect(status().isBadRequest());
		// Período sem registros: exporta vazio, válido.
		mvc.perform(get("/api/v1/audit-events/export").param("from", "2000-01-01T00:00:00Z")
				.param("to", "2000-01-02T00:00:00Z").with(user("ir.admin", null)))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.count").value(0))
			.andExpect(jsonPath("$.verification.segment.valid").value(true));
	}

	private UUID account(String username) {
		return jdbc.queryForObject("select id from identity.user_account where subject = ?", UUID.class,
			"sub-" + username);
	}

	/** Token Bearer com o {@code iat} informado (nulo: sem {@code iat}, como os outros testes). */
	private static RequestPostProcessor user(String username, Instant issuedAt) {
		return jwt().jwt(token -> {
			token.subject("sub-" + username).claim("preferred_username", username).claim("name", username);
			if (issuedAt != null) {
				token.issuedAt(issuedAt);
			}
		});
	}

	/** Sessão do navegador (login OIDC) com o id token emitido no momento informado. */
	private static RequestPostProcessor browser(String username, Instant issuedAt) {
		return oidcLogin().idToken(token -> token.subject("sub-" + username).claim("preferred_username", username)
			.issuedAt(issuedAt).expiresAt(issuedAt.plusSeconds(3600)));
	}
}
