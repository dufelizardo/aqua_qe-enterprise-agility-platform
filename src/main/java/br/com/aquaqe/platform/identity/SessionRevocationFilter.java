package br.com.aquaqe.platform.identity;

import java.io.IOException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import br.com.aquaqe.platform.shared.SecurityLog;
import br.com.aquaqe.platform.shared.SecurityLog.Outcome;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Recusa a sessão ou o token autenticado antes do marco de revogação da conta (#110; {@link SessionRevocation}): encerra
 * a sessão e responde 401 {@code SESSION_REVOKED}; o SPA volta ao estado sem sessão e a pessoa entra de novo. O momento
 * da autenticação é o {@code iat} do token (Bearer ou id token do login pelo navegador); no modo dev, o da escolha da
 * persona, guardado na sessão.
 */
final class SessionRevocationFilter extends OncePerRequestFilter {

	/** Momento da autenticação, na sessão, quando não há token com {@code iat} (modo dev). */
	static final String AUTHENTICATED_AT = "aquaqe.authenticatedAt";

	private final SessionRevocation revocation;
	private final SecurityLog security;

	SessionRevocationFilter(SessionRevocation revocation, SecurityLog security) {
		this.revocation = revocation;
		this.security = security;
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
		if (authentication == null || !authentication.isAuthenticated()
				|| authentication instanceof AnonymousAuthenticationToken) {
			chain.doFilter(request, response);
			return;
		}
		Object subject = CurrentUser.claims(authentication).get("sub");
		Instant authenticatedAt = authenticatedAt(authentication, request);
		Optional<Instant> revokedAt = subject == null || authenticatedAt == null ? Optional.empty()
				: revocation.revokedAt(subject.toString());
		// O iat tem precisão de segundos: compara no mesmo grão, para o login logo após a revogação valer.
		if (revokedAt.isPresent() && authenticatedAt.isBefore(revokedAt.get().truncatedTo(ChronoUnit.SECONDS))) {
			reject(request, response);
			return;
		}
		chain.doFilter(request, response);
	}

	private void reject(HttpServletRequest request, HttpServletResponse response) throws IOException {
		security.record("auth.session_revoked", Outcome.FAILURE, Map.of());
		HttpSession session = request.getSession(false);
		if (session != null) {
			session.invalidate();
		}
		SecurityContextHolder.clearContext();
		response.setStatus(HttpStatus.UNAUTHORIZED.value());
		response.setContentType("application/problem+json");
		response.setCharacterEncoding("UTF-8");
		response.getWriter().write("""
				{"type":"https://aqua-qe.example/problems/session-revoked","title":"Unauthorized","status":401,\
				"detail":"Sua sessão foi encerrada pelo administrador. Entre de novo.","code":"SESSION_REVOKED","errors":[]}""");
	}

	private static Instant authenticatedAt(Authentication authentication, HttpServletRequest request) {
		if (authentication instanceof JwtAuthenticationToken jwt) {
			return jwt.getToken().getIssuedAt();
		}
		if (authentication.getPrincipal() instanceof OidcUser user && user.getIdToken().getIssuedAt() != null) {
			return user.getIdToken().getIssuedAt();
		}
		HttpSession session = request.getSession(false);
		if (session == null) {
			return null; // modo dev sem sessão: a persona padrão, sem nada a revogar
		}
		if (!(session.getAttribute(AUTHENTICATED_AT) instanceof Instant at)) {
			Instant now = Instant.now();
			session.setAttribute(AUTHENTICATED_AT, now);
			return now;
		}
		return at;
	}
}
