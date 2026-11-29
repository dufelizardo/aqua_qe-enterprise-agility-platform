package br.com.aquaqe.platform.identity;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.aquaqe.platform.shared.ApiException;
import br.com.aquaqe.platform.shared.SecurityLog;
import br.com.aquaqe.platform.shared.SecurityLog.Outcome;

/**
 * Revogação de sessões (#110; doc/SECURITY.md, lacuna S-04; CSF RS.MI-01). Grava um marco de revogação, da conta ou de
 * todas: a sessão do navegador e o token Bearer autenticados antes dele são recusados na próxima requisição
 * ({@link SessionRevocationFilter}), em qualquer réplica e depois de reiniciar. Encerra também as sessões no Keycloak.
 * Quem chama verifica a permissão e registra a ação na trilha.
 */
@Service
public class SessionRevocation {

	/** Marco que vale para todas as contas. */
	static final String ALL = "*";

	/** Quando a revogação passou a valer e o resultado no IdP ({@code REVOKED}, {@code FAILED}, {@code NOT_APPLICABLE}). */
	public record Result(Instant revokedAt, String idp) {
	}

	private final JdbcClient jdbc;
	private final KeycloakSessions keycloak;
	private final SecurityLog security;

	SessionRevocation(JdbcClient jdbc, KeycloakSessions keycloak, SecurityLog security) {
		this.jdbc = jdbc;
		this.keycloak = keycloak;
		this.security = security;
	}

	/** Revoga as sessões de uma pessoa. @throws ApiException 404 se a conta não existe */
	@Transactional
	public Result revoke(UUID accountId, UUID by) {
		String subject = jdbc.sql("select subject from identity.user_account where id = :id").param("id", accountId)
			.query(String.class).optional().orElseThrow(ApiException::notFound);
		Instant at = mark(subject, by);
		String idp = keycloak.logoutUser(subject).name();
		security.record("session.revoked", Outcome.SUCCESS, java.util.Map.of("person", accountId, "idp", idp));
		return new Result(at, idp);
	}

	/** Revoga as sessões de todos, inclusive a de quem pediu. */
	@Transactional
	public Result revokeAll(UUID by) {
		Instant at = mark(ALL, by);
		String idp = keycloak.logoutAll().name();
		security.record("session.revoked_all", Outcome.SUCCESS, java.util.Map.of("idp", idp));
		return new Result(at, idp);
	}

	/** O marco mais recente que vale para a conta: o dela ou o de todas. */
	Optional<Instant> revokedAt(String subject) {
		return jdbc.sql("select max(revoked_at) from identity.session_revocation where scope in (:scopes)")
			.param("scopes", List.of(ALL, subject))
			.query((rs, n) -> rs.getObject(1, OffsetDateTime.class))
			.optional().map(OffsetDateTime::toInstant);
	}

	private Instant mark(String scope, UUID by) {
		Instant at = Instant.now();
		jdbc.sql("""
				insert into identity.session_revocation (scope, revoked_at, revoked_by) values (:scope, :at, :by)
				on conflict (scope) do update set revoked_at = excluded.revoked_at, revoked_by = excluded.revoked_by
				""")
			.param("scope", scope).param("at", java.sql.Timestamp.from(at)).param("by", by).update();
		return at;
	}
}
