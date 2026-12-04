package com.gratchev.mizoine.mail;

import java.net.URI;
import java.security.Principal;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.gratchev.mizoine.repositories.RepositoryFiles;

import io.swagger.v3.oas.annotations.Hidden;

/**
 * f17 step 4 (D1): {@code POST …/name.eml?unpack} unpacks a mail into a folder beside it (step 3). A plain {@code POST}
 * on a file is its move (f02 D29), so the action is named by its query, as {@code ?upload-link} (f08); described on
 * the move ({@code FileWriteController.move}): one operation per path and method.
 */
@RestController
class MailUnpackController {

	private final MailUnpack unpack;

	MailUnpackController(final MailUnpack unpack) {
		this.unpack = unpack;
	}

	/** The new folder. */
	record Unpacked(String url) {
	}

	/** Why not. */
	record Refusal(String message) {
	}

	@PostMapping(value = "/{repository}/{*path}", params = "unpack")
	@Hidden
	ResponseEntity<Object> unpack(@PathVariable("repository") final String repository,
			@PathVariable("path") final String path, final Principal principal) {
		if (RepositoryFiles.isFolder(path)) {
			return answer(new MailUnpack.Unpacked.NotAMail());
		}
		return answer(unpack.unpack(principal.getName(), repository, RepositoryFiles.segments(path)));
	}

	/** What an unpack did, as the answer: the new folder, or why not. */
	static ResponseEntity<Object> answer(final MailUnpack.Unpacked unpacked) {
		return switch (unpacked) {
			case MailUnpack.Unpacked.Done done -> ResponseEntity.created(URI.create(done.url()))
					.contentType(MediaType.APPLICATION_JSON).body(new Unpacked(done.url()));
			case MailUnpack.Unpacked.NotAMail notAMail -> json(HttpStatus.BAD_REQUEST,
					new Refusal("Not a mail: only .eml files are unpacked."));
			case MailUnpack.Unpacked.FolderExists exists -> json(HttpStatus.CONFLICT,
					new Refusal(exists.name()
					+ " is there already (a folder or a file of that name): nothing unpacked."));
			case MailUnpack.Unpacked.TooLarge large -> json(HttpStatus.CONTENT_TOO_LARGE,
					new Refusal("The mail is larger than any file may be: nothing unpacked."));
			case MailUnpack.Unpacked.TooMany many -> json(HttpStatus.CONTENT_TOO_LARGE, new Refusal("The mail would make "
					+ many.files() + " files, more than " + MailUnpack.MAX_FILES + ": nothing unpacked."));
			case MailUnpack.Unpacked.Failed failed -> json(HttpStatus.INTERNAL_SERVER_ERROR,
					new Refusal("Not unpacked: " + failed.reason()));
		};
	}

	private static ResponseEntity<Object> json(final HttpStatus status, final Object body) {
		return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
	}
}
