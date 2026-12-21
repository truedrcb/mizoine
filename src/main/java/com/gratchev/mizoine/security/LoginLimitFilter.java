package com.gratchev.mizoine.security;

import java.io.IOException;
import java.time.Duration;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.View;
import org.springframework.web.servlet.ViewResolver;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Rejects login attempts (HTTP Basic credentials or a login form post) from a blocked address
 * with 429 and {@code Retry-After}, before any password is checked. Other requests pass. The form's answer is the
 * login page with the time to wait (f24 D2), rendered here: a forward would send the POST through the login again.
 * Runs inside the Spring Security filter chain; not registered as a servlet filter of its own.
 */
class LoginLimitFilter extends OncePerRequestFilter {

	private static final RequestMatcher LOGIN_FORM_POST =
			PathPatternRequestMatcher.withDefaults().matcher(HttpMethod.POST, LoginPageController.PATH);
	private static final String BASIC_PREFIX = "basic ";

	private final LoginAttemptLimiter limiter;
	private final ViewResolver views;

	LoginLimitFilter(final LoginAttemptLimiter limiter, final ViewResolver views) {
		this.limiter = limiter;
		this.views = views;
	}

	@Override
	protected void doFilterInternal(final HttpServletRequest request, final HttpServletResponse response,
			final FilterChain chain) throws ServletException, IOException {
		if (isLoginAttempt(request)) {
			final Duration retryAfter = limiter.retryAfter(request.getRemoteAddr());
			if (!retryAfter.isZero()) {
				response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
				response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(seconds(retryAfter)));
				if (LOGIN_FORM_POST.matches(request)) {
					loginPage(retryAfter, request, response);
				}
				return;
			}
		}
		chain.doFilter(request, response);
	}

	private void loginPage(final Duration retryAfter, final HttpServletRequest request, final HttpServletResponse response)
			throws ServletException {
		try {
			final View page = views.resolveViewName(LoginPageController.VIEW, request.getLocale());
			page.render(Map.of("timeToWait", minutes(retryAfter)), request, response);
		} catch (final Exception e) { // what View.render declares
			throw new ServletException("The login page could not be rendered", e);
		}
	}

	private static boolean isLoginAttempt(final HttpServletRequest request) {
		final String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
		if (authorization != null && authorization.regionMatches(true, 0, BASIC_PREFIX, 0, BASIC_PREFIX.length())) {
			return true;
		}
		return LOGIN_FORM_POST.matches(request);
	}

	/** @return the time in words, rounded up to minutes: trying again after it always works */
	static String minutes(final Duration duration) {
		final long minutes = duration.plusMinutes(1).minusNanos(1).toMinutes();
		return minutes == 1 ? "1 minute" : minutes + " minutes";
	}

	/** For {@code Retry-After}, rounded up for the same reason. */
	static long seconds(final Duration duration) {
		return duration.plusSeconds(1).minusNanos(1).toSeconds();
	}
}
