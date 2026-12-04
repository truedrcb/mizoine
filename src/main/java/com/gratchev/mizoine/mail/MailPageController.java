package com.gratchev.mizoine.mail;

import java.security.Principal;
import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import com.gratchev.mizoine.ApiTexts;
import com.gratchev.mizoine.repositories.Inbox;
import com.gratchev.mizoine.repositories.RepositoryFiles;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * f20 step 1 (D1, D3): the mail import on a page of its own, beside the mail list's JSON ({@link MailController}),
 * in place of f15's dialog over the inbox page. Its script ({@code ui/mail/page.js}) searches and imports.
 */
@Controller
@Tag(name = "Mail")
class MailPageController {

	private final MailImport mailImport;
	private final Inbox inbox;

	MailPageController(final MailImport mailImport, final Inbox inbox) {
		this.mailImport = mailImport;
		this.inbox = inbox;
	}

	@GetMapping(value = "/{repository}/.mail/", produces = MediaType.TEXT_HTML_VALUE)
	@Operation(operationId = "mailPage", summary = "The page to import mails into the inbox",
			description = "A page with a search over all the user's mail accounts, the list of mails to choose from, "
					+ "Import, and the way back to the inbox. When every chosen mail was imported, it goes back to the "
					+ "inbox at once.")
	@ApiResponse(responseCode = "200", description = "The page", content = @Content(mediaType = MediaType.TEXT_HTML_VALUE))
	@ApiResponse(responseCode = "302", description = ApiTexts.LOGIN_REDIRECT, content = @Content)
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "404", description = MailController.NOT_FOUND, content = @Content)
	String page(@PathVariable("repository") @Parameter(description = "Repository name") final String repository,
			final Principal principal, final Model model) {
		final String user = principal.getName();
		// D151: only for a user with mail accounts who may write in the inbox
		final Inbox.Found found = inbox.find(user, repository).filter(any -> mailImport.available(user, repository))
				.orElseThrow(() -> RepositoryFiles.notVisible(repository, List.of()));
		model.addAttribute("repository", repository);
		model.addAttribute("list", RepositoryFiles.url(repository, List.of(".mail"), false));
		model.addAttribute("inbox", found.url());
		return "mail";
	}
}
