package com.gratchev.mizoine.security;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * f24 step 1 (D1): the login page of Mizoine's own, instead of the one Spring Security generates. The form's POST is
 * Spring Security's; after too many attempts {@link LoginLimitFilter} answers it with the same page.
 */
@Controller
@Tag(name = "Login", description = "The login form for browsers; other clients use HTTP Basic")
class LoginPageController {

	/** The template of the page. */
	static final String VIEW = "login";
	static final String PATH = "/login";

	@GetMapping(PATH)
	@Operation(operationId = "loginPage", summary = "The login page",
			description = "A form with user name, password and \"Remember me\", posted to the same address. The page says "
					+ "what happened before: ?error after a wrong user name or password, ?logout after logging out. After "
					+ "too many failed logins the form's POST answers 429 with Retry-After and this page. No login needed.")
	@ApiResponse(responseCode = "200", description = "The page", content = @Content(mediaType = MediaType.TEXT_HTML_VALUE))
	String page() {
		return VIEW;
	}
}
