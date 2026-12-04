package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.gratchev.mizoine.mail.MailUnpack.Unpacked;
import com.gratchev.mizoine.mail.MailUnpackController.Refusal;

/** f17 step 4: every outcome of an unpack as its HTTP answer; the request itself in {@link MailUnpackWebTest}. */
class MailUnpackControllerTest {

	private static void refused(final Unpacked unpacked, final HttpStatus status, final String message) {
		final ResponseEntity<Object> answer = MailUnpackController.answer(unpacked);
		assertThat(answer.getStatusCode()).isEqualTo(status);
		assertThat(answer.getBody()).isEqualTo(new Refusal(message));
	}

	@Test
	void theNewFolder() {
		final ResponseEntity<Object> answer = MailUnpackController.answer(new Unpacked.Done("/notes/inbox/Hello/"));

		assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		assertThat(answer.getHeaders().getLocation()).hasToString("/notes/inbox/Hello/");
		assertThat(answer.getBody()).isEqualTo(new MailUnpackController.Unpacked("/notes/inbox/Hello/"));
	}

	@Test
	void theReasons() {
		refused(new Unpacked.NotAMail(), HttpStatus.BAD_REQUEST, "Not a mail: only .eml files are unpacked.");
		refused(new Unpacked.FolderExists("Hello"), HttpStatus.CONFLICT,
				"Hello is there already (a folder or a file of that name): nothing unpacked.");
		refused(new Unpacked.TooLarge(), HttpStatus.CONTENT_TOO_LARGE,
				"The mail is larger than any file may be: nothing unpacked.");
		refused(new Unpacked.TooMany(101), HttpStatus.CONTENT_TOO_LARGE,
				"The mail would make 101 files, more than 100: nothing unpacked.");
		refused(new Unpacked.Failed("disk full"), HttpStatus.INTERNAL_SERVER_ERROR, "Not unpacked: disk full");
	}
}
