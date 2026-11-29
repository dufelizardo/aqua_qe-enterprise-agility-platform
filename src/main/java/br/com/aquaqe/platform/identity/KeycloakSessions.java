package br.com.aquaqe.platform.identity;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Encerra sessões no Keycloak (#110; doc/SECURITY.md, lacuna S-04) pela API de administração do realm, com a conta de
 * serviço do próprio cliente da aplicação ({@code client_credentials}, papel {@code realm-management/manage-users}). Sem
 * isso, quem teve a sessão revogada entra de novo sem digitar a senha. Nunca lança: devolve o resultado para a trilha.
 */
@Component
class KeycloakSessions {

	/** Resultado no IdP: encerrado, falhou (a revogação na aplicação vale do mesmo jeito) ou não se aplica. */
	enum IdpResult {
		REVOKED, FAILED, NOT_APPLICABLE
	}

	private static final Duration TIMEOUT = Duration.ofSeconds(5);

	private static final Logger LOG = LoggerFactory.getLogger(KeycloakSessions.class);

	private final AuthProperties auth;
	private final String clientSecret;
	private final RestClient http;

	KeycloakSessions(AuthProperties auth,
			@Value("${spring.security.oauth2.client.registration.keycloak.client-secret:}") String clientSecret) {
		this.auth = auth;
		this.clientSecret = clientSecret;
		JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
			HttpClient.newBuilder().connectTimeout(TIMEOUT).build());
		factory.setReadTimeout(TIMEOUT);
		this.http = RestClient.builder().requestFactory(factory).build();
	}

	/** Encerra as sessões da pessoa no realm. O {@code sub} do Keycloak é o id do usuário no realm. */
	IdpResult logoutUser(String subject) {
		if (!applies() || subject == null || subject.startsWith("dev:")) {
			return IdpResult.NOT_APPLICABLE;
		}
		return call("/users/{id}/logout", subject);
	}

	/** Encerra todas as sessões do realm. */
	IdpResult logoutAll() {
		return applies() ? call("/logout-all") : IdpResult.NOT_APPLICABLE;
	}

	private boolean applies() {
		return auth.mode() == AuthProperties.AuthMode.OIDC && auth.idpRevocation();
	}

	private IdpResult call(String path, Object... variables) {
		try {
			String token = token();
			http.post().uri(auth.internalUrl() + "/admin/realms/{realm}" + path, prepend(auth.realm(), variables))
				.header("Authorization", "Bearer " + token)
				.retrieve().toBodilessEntity();
			return IdpResult.REVOKED;
		} catch (RestClientException | IllegalStateException e) {
			LOG.warn("Falha ao encerrar sessões no Keycloak ({}): {}", path, e.getMessage());
			return IdpResult.FAILED;
		}
	}

	private static Object[] prepend(Object first, Object... rest) {
		Object[] all = new Object[rest.length + 1];
		all[0] = first;
		System.arraycopy(rest, 0, all, 1, rest.length);
		return all;
	}

	private String token() {
		MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
		form.add("grant_type", "client_credentials");
		form.add("client_id", auth.clientId());
		form.add("client_secret", clientSecret);
		// Desde o Keycloak 26.x, a API de administração exige a audiência dela no token, que vem deste escopo.
		form.add("scope", "kc-admin-api");
		Map<?, ?> body = http.post().uri(auth.realmInternalUrl() + "/protocol/openid-connect/token")
			.contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
			.retrieve().body(Map.class);
		Object token = body == null ? null : body.get("access_token");
		if (token == null) {
			throw new IllegalStateException("resposta do token sem access_token");
		}
		return token.toString();
	}
}
