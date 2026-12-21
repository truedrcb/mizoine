package com.gratchev.mizoine.mail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.stream.IntStream;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.gratchev.mizoine.ApiTexts;
import com.gratchev.mizoine.mail.MailImport.Imported;
import com.gratchev.mizoine.mail.MailImport.Requested;
import com.gratchev.mizoine.repositories.RepositoryFiles;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import tools.jackson.databind.json.JsonMapper;

/** f15 step 111 (D151): the user's mail list and the import into a repository's inbox over HTTP. No MCP tools. */
@RestController
@Tag(name = "Mail")
class MailController {

	private static final String REPOSITORY = "repository";
	static final String NOT_FOUND = "Unknown repository, a repository without an inbox or with one the user "
			+ "may not write in, or a user without mail accounts";

	/** The mails to import: at most as many as one list shows. */
	record ImportRequest(@NotNull @Size(max = MailSearch.LIMIT) List<@NotNull @Valid Chosen> mails) {
	}

	/** @param id as the list gives it */
	record Chosen(@NotBlank String account, @NotNull MailId id) {
	}

	record ImportResults(List<ImportResult> mails) {
	}

	/**
	 * @param result {@code imported}, {@code exists} (a file of that name is in the inbox already; it is kept),
	 *            {@code too-large} or {@code failed}
	 * @param name the file's name in the inbox (imported, exists)
	 * @param url the new file's address (imported)
	 * @param reason why it failed, in words (failed)
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	record ImportResult(String account, MailId id,
			@Schema(allowableValues = {"imported", "exists", "too-large", "failed"}) String result, String name, String url,
			String reason) {
	}

	private final MailSearch search;
	private final MailImport mailImport;
	private final JsonMapper json;

	MailController(final MailSearch search, final MailImport mailImport, final JsonMapper json) {
		this.search = search;
		this.mailImport = mailImport;
		this.json = json;
	}

	@GetMapping(value = "/{repository}/.mail", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "listMail", summary = "The user's mails, to import into the inbox",
			description = "The newest 50 mails of all the user's mail accounts in one list, newest first, each with its "
					+ "account, id, date, sender, subject and size; with words, only the mails that hold every word (in a "
					+ "sender, a recipient, the subject or the body). Nothing in the mailboxes changes, not even a mail's "
					+ "\"read\" mark. An account that could not be searched is listed with the reason; the others still "
					+ "answer. Asked for as application/x-ndjson, the same list comes in steps as they are done, a JSON object "
					+ "on each line, its kind in 'step': first 'started' with the accounts; then for each account, those of "
					+ "several mixed, 'opened' (mails: how many are in the mailbox), 'matched' (total: how many match), "
					+ "'read' (mails: the next up to 10, newest first) as often as needed, and at last 'done' or 'failed' "
					+ "(reason). An answer that ends before every account is done or failed broke off.")
	@ApiResponse(responseCode = "200", description = "The mails, how many matched in all, and the accounts that failed; "
			+ "or the same in steps", content = {
					@Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
							schema = @Schema(implementation = MailSearch.Listed.class)),
					@Content(mediaType = MediaType.APPLICATION_NDJSON_VALUE, schema = @Schema(type = "string"),
							examples = @ExampleObject("{\"step\":\"matched\",\"account\":\"home\",\"total\":120}"))})
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "404", description = NOT_FOUND, content = @Content)
	MailSearch.Listed list(@PathVariable(REPOSITORY) @Parameter(description = "Repository name") final String repository,
			@RequestParam(name = "q", defaultValue = "") @Parameter(description = "Words to search for; none lists the "
					+ "newest mails") final String words,
			final Principal principal) {
		return search.search(allowed(principal, repository), words);
	}

	/** f25 step 2 (D1): the request's own thread waits for the accounts, as for the list; each step is sent at once. */
	@GetMapping(value = "/{repository}/.mail", produces = MediaType.APPLICATION_NDJSON_VALUE)
	@Hidden // documented together with the list in one piece on list(...)
	void steps(@PathVariable(REPOSITORY) final String repository,
			@RequestParam(name = "q", defaultValue = "") final String words, final Principal principal,
			final HttpServletResponse response) throws IOException {
		final String user = allowed(principal, repository);
		response.setContentType(MediaType.APPLICATION_NDJSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8);
		// nginx would collect the lines and pass them on together
		response.setHeader("X-Accel-Buffering", "no");
		try {
			search.search(user, words, new MailStepWriter(response.getOutputStream(), json));
		} catch (final CancellationException e) {
			// gone before the first step: nobody to answer
		}
	}

	/** @return the user, who may list mails here (D151) */
	private String allowed(final Principal principal, final String repository) {
		final String user = principal.getName();
		if (!mailImport.available(user, repository)) {
			throw RepositoryFiles.notVisible(repository, List.of());
		}
		return user;
	}

	// "consumes" as the other JSON actions: a form of another site cannot send it (no CSRF token needed)
	@PostMapping(value = "/{repository}/.mail/import", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "importMail", summary = "Import mails into the repository's inbox",
			description = "Each mail chosen from the list is written whole, as stored on the mail server, into the "
					+ "repository's inbox as a file named after its date and subject (\"2026-11-30 0915 Holiday.eml\"), "
					+ "like any other upload there. A file of that name already in the inbox is kept and the mail skipped; "
					+ "a mail larger than the largest file that may be written is not imported. Only from the user's own "
					+ "accounts; at most 50 mails at a time. The result of each mail, in the order sent.")
	@ApiResponse(responseCode = "200", description = "What became of each mail", content = @Content(
			mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ImportResults.class)))
	@ApiResponse(responseCode = "400", description = "Not a list of mails (an account's name and a mail's id each), or "
			+ "more than 50", content = @Content)
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "404", description = NOT_FOUND + "; or an account that is not the user's",
			content = @Content)
	@ApiResponse(responseCode = "500", description = "The inbox could not be written", content = @Content)
	ResponseEntity<ImportResults> importMails(
			@PathVariable(REPOSITORY) @Parameter(description = "Repository name") final String repository,
			@Valid @RequestBody final ImportRequest request, final Principal principal) {
		final List<Requested> mails = request.mails().stream().map(mail -> new Requested(mail.account(), mail.id())).toList();
		final List<Imported> imported = mailImport.importMails(principal.getName(), repository, mails)
				.orElseThrow(() -> RepositoryFiles.notVisible(repository, List.of()));
		// JSON also without an Accept header
		return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(new ImportResults(IntStream
				.range(0, mails.size()).mapToObj(i -> result(mails.get(i), imported.get(i))).toList()));
	}

	private static ImportResult result(final Requested mail, final Imported imported) {
		return switch (imported) {
			case Imported.Done done -> new ImportResult(mail.account(), mail.id(), "imported", done.name(), done.url(), null);
			case Imported.Exists exists -> new ImportResult(mail.account(), mail.id(), "exists", exists.name(), null, null);
			case Imported.TooLarge large -> new ImportResult(mail.account(), mail.id(), "too-large", null, null, null);
			case Imported.Failed failed -> new ImportResult(mail.account(), mail.id(), "failed", null, null, failed.reason());
		};
	}
}
