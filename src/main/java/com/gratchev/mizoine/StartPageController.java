package com.gratchev.mizoine;

import java.security.Principal;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseBody;

import com.gratchev.mizoine.pages.Frame;
import com.gratchev.mizoine.pages.RepositoryBadges;
import com.gratchev.mizoine.repositories.RepositoryAccess;
import com.gratchev.mizoine.repositories.RepositoryConfig;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryRegistry;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * {@code /}: greets the user and lists the repositories they can access. HTML unless JSON is asked for (D6).
 * Unreadable repository files are not listed (permissions unknown, D7).
 */
@Controller
@Tag(name = "Start page")
class StartPageController {

	// HTML and JSON on one URL: documented once, see ApiTexts
	private static final String SUMMARY = "Start page: the user's repositories";
	private static final String DESCRIPTION = "Greets the logged-in user and lists the repositories they can access, "
			+ "sorted by name: an HTML page with links (default), or JSON when asked for. Without repositories "
			+ "the page says \"No accessible repositories configured for you.\" and the JSON list is empty.";
	private static final String OK = "The start page (HTML) or the user's repositories (JSON)";

	private final RepositoryRegistry registry;
	private final RepositoryFiles files;
	private final RepositoryBadges badges;

	StartPageController(final RepositoryRegistry registry, final RepositoryFiles files, final RepositoryBadges badges) {
		this.registry = registry;
		this.files = files;
		this.badges = badges;
	}

	/**
	 * Step 97: a repository on the start page: its description's title, Inbox (n) and Git (n), each only where the
	 * user may see it; for a repository configured wrongly none of them.
	 */
	record Card(StartPage.Repository repository, String title, Frame.InboxLink inbox, Frame.GitLink git) {
	}

	@GetMapping(value = "/", produces = MediaType.TEXT_HTML_VALUE)
	@Operation(summary = SUMMARY, description = DESCRIPTION)
	@ApiResponse(responseCode = "200", description = OK, content = {
			@Content(mediaType = MediaType.TEXT_HTML_VALUE),
			@Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = StartPage.class))})
	@ApiResponse(responseCode = "302", description = ApiTexts.LOGIN_REDIRECT, content = @Content)
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "406", description = ApiTexts.NOT_ACCEPTABLE, content = @Content)
	String startPage(final Principal principal, final Model model) {
		final StartPage page = page(principal);
		model.addAttribute("page", page);
		model.addAttribute("cards", page.repositories().stream().map(repository -> card(page.user(), repository)).toList());
		return "start";
	}

	@GetMapping(value = "/", produces = MediaType.APPLICATION_JSON_VALUE)
	@ResponseBody
	@Hidden // documented together with the HTML variant on startPage(...)
	StartPage startPageJson(final Principal principal) {
		return page(principal);
	}

	private StartPage page(final Principal principal) {
		final String user = principal.getName();
		return new StartPage(user, registry.all().stream()
				.filter(config -> RepositoryAccess.of(config, user).hasAccess())
				.map(config -> summary(config, RepositoryAccess.of(config, user)))
				.toList());
	}

	private Card card(final String user, final StartPage.Repository repository) {
		if (!repository.available()) {
			return new Card(repository, null, null, null);
		}
		final String name = repository.name();
		return new Card(repository, files.title(user, name).orElse(null), badges.inbox(user, name).orElse(null),
				files.visible(user, name).flatMap(badges::git).orElse(null));
	}

	private static StartPage.Repository summary(final RepositoryConfig config, final RepositoryAccess access) {
		final boolean available = config.problems().isEmpty();
		return new StartPage.Repository(config.name(), available,
				!available && access.isWholeRepository() ? config.problems() : null);
	}
}
