package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/** f15 step 107: the documented example stays a valid mail accounts file, with made-up accounts only. */
@ExtendWith(OutputCaptureExtension.class)
class MailAccountsExampleFileTest {

	@Test
	void theExampleIsValid(final CapturedOutput output) {
		final List<MailAccount> accounts = new MailAccounts(Path.of("mail-accounts.example"), List::of).of("alice");

		assertThat(accounts).extracting(MailAccount::name).containsExactly("gmail", "work");
		assertThat(accounts.getFirst().host()).isEqualTo("imap.gmail.com");
		assertThat(output.getOut()).doesNotContain("WARN");
	}
}
