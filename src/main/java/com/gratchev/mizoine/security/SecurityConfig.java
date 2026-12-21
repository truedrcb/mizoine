package com.gratchev.mizoine.security;

import static org.springframework.security.config.Customizer.withDefaults;

import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.rememberme.TokenBasedRememberMeServices;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.savedrequest.HttpSessionRequestCache;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.web.servlet.ViewResolver;

import com.gratchev.mizoine.MediaTypes;
import com.gratchev.mizoine.MizoineProperties;
import com.gratchev.mizoine.WebConfig;
import com.gratchev.mizoine.mcp.McpPaths;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletRequest;

/**
 * Everything requires login, except the login page. Browsers get a login form,
 * other clients HTTP Basic. Users come from {@link com.gratchev.mizoine.users.UsersConfig}.
 * Spring Security defaults stay on (CSRF, nosniff, X-Frame-Options DENY, no-cache); CSP and referrer policy are added.
 * Failed logins are limited per client address ({@link LoginAttemptLimiter}, {@code mizoine.login-limit.*}).
 */
@Configuration
public class SecurityConfig {

	private static final Logger LOG = LoggerFactory.getLogger(SecurityConfig.class);
	/** D98: how long "Remember me" keeps a login. */
	static final Duration REMEMBER_LOGIN = Duration.ofDays(30);

	/** Step 76: the upload links' addresses (D86, D88). */
	private static final String UPLOAD_LINKS = "/.upload/**";
	/** f18 step 2 (D2): HTML in, Markdown out; reads and writes nothing. */
	public static final String HTML_TO_MARKDOWN = "/.markdown";

	/**
	 * The policy of Mizoine's pages: only own resources, no plugins, no framing; forms post only to Mizoine itself.
	 * Browsers apply {@code form-action} also to the redirects after a form; the login form for a chat app's Connect
	 * therefore ends on Mizoine's own page ({@link LoginSuccessHandler}), not in a redirect to the app (step 35).
	 */
	public static final String CONTENT_SECURITY_POLICY = "default-src 'self'; object-src 'none'; base-uri 'self'; "
			+ "form-action 'self'; frame-ancestors 'none'";
	/** For repository files (step 28, D10): the same, and never scripts, even in an uploaded HTML or SVG file. */
	public static final String FILE_CONTENT_SECURITY_POLICY = CONTENT_SECURITY_POLICY + "; sandbox";

	@Bean
	SecurityFilterChain securityFilterChain(final HttpSecurity http, final LoginAttemptLimiter limiter,
			final MizoineProperties properties, final ObjectProvider<JwtDecoder> oauthTokens,
			final UserDetailsService users, @Qualifier("thymeleafViewResolver") final ViewResolver views) {
		// step 34: with OAuth, /mcp also takes Mizoine's own Bearer tokens, and a 401 there leads chat apps to OAuth.
		// Decided by the configuration, not by whether some JwtDecoder bean exists.
		if (properties.oauthEnabled()) {
			final JwtDecoder tokens = oauthTokens.getObject();
			http
				.oauth2ResourceServer(server -> server.jwt(jwt -> jwt.decoder(tokens))
						.authenticationEntryPoint(new McpOAuthEntryPoint(properties))
						// RFC 9728 at /.well-known/oauth-protected-resource[/mcp], answered by Spring Security without
						// login; with the configured address, as behind a proxy the request's host may be wrong
						.protectedResourceMetadata(metadata -> metadata.protectedResourceMetadataCustomizer(builder -> builder
								.resource(OAuthConfig.resource(properties))
								.authorizationServer(OAuthConfig.publicUrl(properties))
								.resourceName("Mizoine")
								// tokens are not bound to client certificates
								.claims(claims -> claims.remove("tls_client_certificate_bound_access_tokens")))))
				.exceptionHandling(exceptions -> exceptions.defaultAuthenticationEntryPointFor(
						new McpOAuthEntryPoint(properties), request -> McpPaths.ENDPOINT.equals(request.getServletPath())));
		}
		return http
				.addFilterBefore(new LoginLimitFilter(limiter, views), UsernamePasswordAuthenticationFilter.class)
				.addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)
				.authorizeHttpRequests(requests -> requests
						// rendering an error (e.g. 400 for a rejected URL) needs no login: otherwise the error turns
						// into a login redirect. Error pages show no internals (step 8). A direct GET /error still needs login.
						.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
						// browsers ask for the icon on every page, also on the login page
						.requestMatchers(HttpMethod.GET, WebConfig.FAVICON_PATH).permitAll()
						// public files of the user interface (logos, later scripts and styles)
						.requestMatchers(HttpMethod.GET, WebConfig.UI_PATTERN).permitAll()
						// f24: the login page, whatever its query (?error, ?logout, or one of a bookmark)
						.requestMatchers(HttpMethod.GET, LoginPageController.PATH).permitAll()
						// step 76 (D86): an upload link is the permission itself, for its own folder only
						.requestMatchers(UPLOAD_LINKS).permitAll()
						.anyRequest().authenticated())
				.requestCache(cache -> cache.requestCache(requestCache()))
				// D27: the token also as cookie XSRF-TOKEN, readable by the static pages under /ui/, which send it back
				// in the X-XSRF-TOKEN header (Spring Security's setup for single-page applications)
				.csrf(csrf -> csrf.spa().csrfTokenRepository(csrfCookie())
						// step 76: an upload through a link needs no CSRF token: a session allows nothing there, and a page
						// elsewhere would need the link's token, which is the permission
						.ignoringRequestMatchers(SecurityConfig::isApiClientWrite,
								PathPatternRequestMatcher.withDefaults().matcher(UPLOAD_LINKS),
								// f18 D5: a conversion changes nothing and its answer cannot be read cross-site, so a
								// forged request gains nothing; API clients (Basic, curl) can use it without a token
								PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, HTML_TO_MARKDOWN)))
				.formLogin(form -> form.loginPage(LoginPageController.PATH).permitAll()
						.successHandler(new LoginSuccessHandler(requestCache())))
				// step 79: "Remember me" on the login page (D98, D99); never enough for an OAuth Connect (D100, OAuthConfig)
				.rememberMe(remember -> remember.rememberMeServices(rememberMe(properties, users)))
				.httpBasic(withDefaults())
				.logout(logout -> logout.permitAll())
				.headers(headers -> headers
						.contentSecurityPolicy(csp -> csp.policyDirectives(CONTENT_SECURITY_POLICY))
						.referrerPolicy(referrer -> referrer.policy(ReferrerPolicy.SAME_ORIGIN)))
				.build();
	}


	/**
	 * D11: PUT or DELETE with an {@code Authorization} header (agents, curl) needs no CSRF token: such clients have
	 * none, and cross-site forms cannot send these methods (no CORS either). POST is not exempt: browsers also send
	 * a cached Basic login on cross-site form posts. The browser UI, logged in by session cookie, sends the token.
	 */
	static boolean isApiClientWrite(final HttpServletRequest request) {
		final String method = request.getMethod();
		final boolean fileWrite = HttpMethod.PUT.matches(method) || HttpMethod.DELETE.matches(method);
		return fileWrite && request.getHeader(HttpHeaders.AUTHORIZATION) != null || isJsonPost(request) || isMove(request);
	}

	/**
	 * A move (step 41) is a POST with a {@code Destination} header, which a cross-site form cannot send (custom
	 * headers need CORS, which Mizoine does not allow). A POST without it stays CSRF-protected.
	 */
	private static boolean isMove(final HttpServletRequest request) {
		return HttpMethod.POST.matches(request.getMethod()) && request.getHeader("Destination") != null;
	}

	/**
	 * A POST with {@code Content-Type: application/json}: the MCP endpoint (step 33) and the Git actions (steps
	 * 46–48). A cross-site form can POST, but cannot send JSON (that needs CORS, which Mizoine does not allow), so a
	 * JSON POST needs no token, with or without credentials: a chat app connects to /mcp without them first and needs
	 * the 401 that leads it to the OAuth login (step 34), not a 403 from CSRF. A form POST stays CSRF-protected.
	 */
	private static boolean isJsonPost(final HttpServletRequest request) {
		// JSON itself, with or without parameters; not a wildcard JSON fits into, and not a type that cannot be read
		return HttpMethod.POST.matches(request.getMethod()) && MediaTypes.is(MediaType.APPLICATION_JSON, request.getContentType());
	}

	/** D27: readable by the pages' JavaScript; {@code SameSite=Lax} like the session cookie; Secure behind HTTPS. */
	private static CookieCsrfTokenRepository csrfCookie() {
		final CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
		repository.setCookieCustomizer(cookie -> cookie.sameSite("Lax"));
		return repository;
	}

	/**
	 * Remembers the page asked for before login. Without the {@code continue} parameter that Spring Security
	 * adds by default (to look into the session only then): clean URLs after login. Every page needs a login,
	 * so the session is loaded anyway.
	 */
	/**
	 * Step 79: signed cookies, no token store (BACKLOG principle 1). The signature covers the user's password hash, so
	 * a changed password or a removed user ends a remembered login; Log out clears the cookie.
	 */
	static TokenBasedRememberMeServices rememberMe(final MizoineProperties properties, final UserDetailsService users) {
		final String key = Optional.ofNullable(properties.rememberMeKey()).filter(given -> !given.isBlank())
				.orElseGet(() -> {
					LOG.info("No mizoine.remember-me-key set: \"Remember me\" lasts until the next restart");
					final byte[] random = new byte[32];
					new SecureRandom().nextBytes(random);
					return HexFormat.of().formatHex(random);
				});
		final TokenBasedRememberMeServices services = new TokenBasedRememberMeServices(key, users,
				TokenBasedRememberMeServices.RememberMeTokenAlgorithm.SHA256);
		services.setTokenValiditySeconds((int) REMEMBER_LOGIN.toSeconds());
		// as the session and the CSRF cookie (Secure follows the request, as theirs)
		services.setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax"));
		return services;
	}

	private static HttpSessionRequestCache requestCache() {
		final HttpSessionRequestCache requestCache = new HttpSessionRequestCache();
		requestCache.setMatchingRequestParameterName(null);
		// a script's request (the editor's load or save) is no page to return to after login (Spring's default too)
		requestCache.setRequestMatcher(request -> !"XMLHttpRequest".equals(request.getHeader("X-Requested-With")));
		return requestCache;
	}


	@Bean
	LoginAttemptLimiter loginAttemptLimiter(final MizoineProperties properties) {
		final MizoineProperties.LoginLimit limit = properties.loginLimit();
		return new LoginAttemptLimiter(Clock.systemUTC(), limit.maxFailures(), limit.window());
	}

	@Bean
	LoginAttemptEvents loginAttemptEvents(final LoginAttemptLimiter limiter) {
		return new LoginAttemptEvents(limiter);
	}
}
