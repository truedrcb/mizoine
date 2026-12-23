package com.gratchev.mizoine.unpack;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import com.gratchev.mizoine.repositories.Unpacked;
import com.gratchev.mizoine.unpack.UnpackController.Refusal;

/** f17 step 4, f28 step 3: every outcome of an unpack as its HTTP answer; the request itself in {@link UnpackWebTest}. */
class UnpackControllerTest {

	private static void refused(final Unpacked unpacked, final HttpStatus status, final String message) {
		final ResponseEntity<Object> answer = UnpackController.answer(unpacked);
		assertThat(answer.getStatusCode()).isEqualTo(status);
		assertThat(answer.getBody()).isEqualTo(new Refusal(message));
	}

	@Test
	void theNewFolder() {
		final ResponseEntity<Object> answer = UnpackController.answer(new Unpacked.Done("/notes/inbox/Hello/"));

		assertThat(answer.getStatusCode()).isEqualTo(HttpStatus.CREATED);
		assertThat(answer.getHeaders().getLocation()).hasToString("/notes/inbox/Hello/");
		assertThat(answer.getBody()).isEqualTo(new UnpackController.NewFolder("/notes/inbox/Hello/"));
	}

	@Test
	void theReasons() {
		refused(new Unpacked.NotUnpackable(), HttpStatus.BAD_REQUEST, "Only mails (.eml), pictures and PDFs are unpacked.");
		refused(new Unpacked.FolderExists("Hello"), HttpStatus.CONFLICT,
				"Hello is there already (a folder or a file of that name): nothing unpacked.");
		refused(new Unpacked.TooLarge(), HttpStatus.CONTENT_TOO_LARGE,
				"The file is larger than any file may be: nothing unpacked.");
		refused(new Unpacked.TooMany(101), HttpStatus.CONTENT_TOO_LARGE,
				"The mail would make 101 files, more than 100: nothing unpacked.");
		refused(new Unpacked.Failed("disk full"), HttpStatus.INTERNAL_SERVER_ERROR, "Not unpacked: disk full");
	}
}
