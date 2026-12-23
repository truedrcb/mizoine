package com.gratchev.mizoine.unpack;

import java.net.URI;
import java.security.Principal;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.gratchev.mizoine.mail.MailUnpack;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.Unpacked;

import io.swagger.v3.oas.annotations.Hidden;

/**
 * f17 step 4 (D1), f28 step 3 (D10): {@code POST …/name?unpack} unpacks a mail, a picture or a PDF into a folder beside
 * it. A plain {@code POST} on a file is its move (f02 D29), so the action is named by its query, as
 * {@code ?upload-link} (f08); described on the move ({@code FileWriteController.move}): one operation per path and
 * method.
 */
@RestController
class UnpackController {

	private final MailUnpack mails;
	private final FileUnpack others;

	UnpackController(final MailUnpack mails, final FileUnpack others) {
		this.mails = mails;
		this.others = others;
	}

	/** The new folder. */
	record NewFolder(String url) {
	}

	/** Why not. */
	record Refusal(String message) {
	}

	@PostMapping(value = "/{repository}/{*path}", params = "unpack")
	@Hidden
	ResponseEntity<Object> unpack(@PathVariable("repository") final String repository,
			@PathVariable("path") final String path, final Principal principal) {
		if (RepositoryFiles.isFolder(path)) {
			return answer(new Unpacked.NotUnpackable());
		}
		final List<String> file = RepositoryFiles.segments(path);
		return answer(MailUnpack.isMail(file.getLast()) ? mails.unpack(principal.getName(), repository, file)
				: others.unpack(principal.getName(), repository, file));
	}

	/** What an unpack did, as the answer: the new folder, or why not. */
	static ResponseEntity<Object> answer(final Unpacked unpacked) {
		return switch (unpacked) {
			case Unpacked.Done done -> ResponseEntity.created(URI.create(done.url()))
					.contentType(MediaType.APPLICATION_JSON).body(new NewFolder(done.url()));
			case Unpacked.NotUnpackable _ -> json(HttpStatus.BAD_REQUEST,
					new Refusal("Only mails (.eml), pictures and PDFs are unpacked."));
			case Unpacked.FolderExists exists -> json(HttpStatus.CONFLICT, new Refusal(exists.name()
					+ " is there already (a folder or a file of that name): nothing unpacked."));
			case Unpacked.TooLarge _ -> json(HttpStatus.CONTENT_TOO_LARGE,
					new Refusal("The file is larger than any file may be: nothing unpacked."));
			case Unpacked.TooMany many -> json(HttpStatus.CONTENT_TOO_LARGE, new Refusal("The mail would make "
					+ many.files() + " files, more than " + MailUnpack.MAX_FILES + ": nothing unpacked."));
			case Unpacked.Failed failed -> json(HttpStatus.INTERNAL_SERVER_ERROR,
					new Refusal("Not unpacked: " + failed.reason()));
		};
	}

	private static ResponseEntity<Object> json(final HttpStatus status, final Object body) {
		return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
	}
}
