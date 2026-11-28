package br.com.aquaqe.platform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** Modo sem senha do ambiente dev (ADR-17). */
@SpringBootTest(properties = { "aquaqe.auth.mode=dev-persona", "aquaqe.environment=dev", "aquaqe.events.relay.enabled=false" })
@AutoConfigureMockMvc
@Testcontainers
class DevPersonaModeTests {

	@Container
	@ServiceConnection
	static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

	@Autowired
	MockMvc mvc;

	@Autowired
	org.springframework.jdbc.core.JdbcTemplate jdbc;

	@Autowired
	br.com.aquaqe.platform.events.OutboxRelay relay;

	@Test
	void semLoginAgeComoAPersonaPadrao() throws Exception {
		mvc.perform(get("/api/v1/me"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.username").value("robot.pm"))
			.andExpect(jsonPath("$.name").value("Paula Produto"))
			// No modo sem senha, cada persona recebe o seu papel na unidade raiz (SSD 8.5).
			.andExpect(jsonPath("$.assignments[0].role").value("PRODUCT_MANAGER"))
			.andExpect(jsonPath("$.assignments[0].orgUnit.level").value("ENTERPRISE"));
	}

	@Test
	void trocaDePersonaValeParaASessao() throws Exception {
		MockHttpSession session = new MockHttpSession();
		mvc.perform(put("/api/v1/dev/persona").session(session).with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"robot.qa\"}"))
			.andExpect(status().isNoContent());

		mvc.perform(get("/api/v1/me").session(session))
			.andExpect(jsonPath("$.username").value("robot.qa"))
			.andExpect(jsonPath("$.name").value("Quezia Qualidade"));
		mvc.perform(get("/api/v1/dev/personas").session(session))
			.andExpect(jsonPath("$.current").value("robot.qa"))
			.andExpect(jsonPath("$.personas.length()").value(8));

		// A troca vai para a trilha (#109), com a persona de antes como autora; o logout também.
		mvc.perform(post("/logout").session(session).with(csrf())).andExpect(status().is3xxRedirection());
		await("session.persona_changed");
		await("session.logout");
		assertThat(jdbc.queryForObject("select (before ->> 'persona') || '>' || (after ->> 'persona') from audit.audit_event"
				+ " where action = 'session.persona_changed' order by sequence desc limit 1", String.class))
			.isEqualTo("robot.pm>robot.qa");
		assertThat(jdbc.queryForObject("select u.username from audit.audit_event a join identity.user_account u"
				+ " on u.id = a.actor_id where a.action = 'session.logout' order by a.sequence desc limit 1", String.class))
			.isEqualTo("robot.qa");
	}

	/** O repassador é acionado à mão neste teste. */
	private void await(String action) {
		relay.drain();
		if (jdbc.queryForObject("select count(*) from audit.audit_event where action = ?", Long.class, action) == 0) {
			throw new AssertionError("Sem " + action + " na trilha");
		}
	}

	@Test
	void personaDesconhecidaEhRecusada() throws Exception {
		mvc.perform(put("/api/v1/dev/persona").with(csrf())
				.contentType(MediaType.APPLICATION_JSON).content("{\"username\":\"intruso\"}"))
			.andExpect(status().isBadRequest());
	}
}
