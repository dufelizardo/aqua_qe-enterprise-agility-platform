package br.com.aquaqe.platform.access;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.aquaqe.platform.events.DomainEvents;
import br.com.aquaqe.platform.events.EventEnvelope.Aggregate;
import br.com.aquaqe.platform.identity.CurrentUser;
import br.com.aquaqe.platform.identity.SessionRevocation;
import br.com.aquaqe.platform.identity.SessionRevocation.Result;
import br.com.aquaqe.platform.organization.OrgUnits;
import br.com.aquaqe.platform.shared.ApiException;

/**
 * Resposta a incidentes (#110; doc/SECURITY.md, lacuna S-04; CSF RS.MI-01): encerrar as sessões de uma pessoa ou de
 * todas, na aplicação e no Keycloak. Só o administrador da plataforma na unidade raiz. As duas ações vão para a trilha.
 */
@RestController
class SessionAdminController {

	private final SessionRevocation revocation;
	private final CurrentUser currentUser;
	private final Authorization authorization;
	private final OrgUnits orgUnits;
	private final DomainEvents events;

	SessionAdminController(SessionRevocation revocation, CurrentUser currentUser, Authorization authorization,
			OrgUnits orgUnits, DomainEvents events) {
		this.revocation = revocation;
		this.currentUser = currentUser;
		this.authorization = authorization;
		this.orgUnits = orgUnits;
		this.events = events;
	}

	@PostMapping("/api/v1/admin/people/{id}/sessions/revoke")
	@Transactional
	Map<String, Object> revoke(@PathVariable UUID id) {
		UUID admin = requireAdmin();
		Result result = revocation.revoke(id, admin);
		events.publish("session.revoked", admin, orgUnits.rootId(), new Aggregate("PERSON", id, null),
			Map.of("idp", result.idp()), null, Map.of("revokedAt", result.revokedAt().toString(), "idp", result.idp()));
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("personId", id);
		body.put("revokedAt", result.revokedAt());
		body.put("idp", result.idp());
		return body;
	}

	@PostMapping("/api/v1/admin/sessions/revoke")
	@Transactional
	Map<String, Object> revokeAll() {
		UUID admin = requireAdmin();
		Result result = revocation.revokeAll(admin);
		events.publish("session.revoked_all", admin, orgUnits.rootId(), new Aggregate("SESSION", null, null),
			Map.of("idp", result.idp()), null, Map.of("revokedAt", result.revokedAt().toString(), "idp", result.idp()));
		Map<String, Object> body = new LinkedHashMap<>();
		body.put("scope", "ALL");
		body.put("revokedAt", result.revokedAt());
		body.put("idp", result.idp());
		return body;
	}

	private UUID requireAdmin() {
		UUID user = currentUser.require().id();
		if (!authorization.can(user, Permission.MANAGE_SESSIONS, orgUnits.rootId())) {
			throw ApiException.forbidden();
		}
		return user;
	}
}
