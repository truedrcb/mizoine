package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

/**
 * f15 step 107 (D143, D144, D146): a user's mail accounts file, {@code <accounts dir>/<username>.yaml}. Checked when
 * read; the password never appears in a message, a log or {@code toString}.
 */
@ExtendWith(OutputCaptureExtension.class)
class MailAccountsParserTest {

	private static final String SECRET = "abcd efgh ijkl mnop";

	private final Path dir;
	private final MailAccountsParser parser = new MailAccountsParser();

	MailAccountsParserTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	private Path write(final String yaml) throws IOException {
		return Files.writeString(dir.resolve("alice.yaml"), yaml);
	}

	@Test
	void readsTheAccountsWithTheirDefaults() throws IOException {
		final List<MailAccount> accounts = parser.parse(write("""
				accounts:
				  - name: gmail
				    host: imap.gmail.com
				    login: alice@gmail.com
				    password: "%s"
				  - name: work
				    host: mail.example.org
				    port: 1143
				    security: starttls
				    login: alice
				    password: other
				    mailbox: "[Gmail]/All Mail"
				""".formatted(SECRET)));

		assertThat(accounts).hasSize(2);
		final MailAccount gmail = accounts.getFirst();
		assertThat(gmail.name()).isEqualTo("gmail");
		assertThat(gmail.host()).isEqualTo("imap.gmail.com");
		assertThat(gmail.port()).isEqualTo(993);
		assertThat(gmail.security()).isEqualTo(MailAccount.Security.TLS);
		assertThat(gmail.login()).isEqualTo("alice@gmail.com");
		assertThat(gmail.password().reveal()).isEqualTo(SECRET);
		assertThat(gmail.mailbox()).isEqualTo("INBOX");
		final MailAccount work = accounts.get(1);
		assertThat(work.port()).isEqualTo(1143);
		assertThat(work.security()).isEqualTo(MailAccount.Security.STARTTLS);
		assertThat(work.mailbox()).isEqualTo("[Gmail]/All Mail");
	}

	@Test
	void starttlsHasItsOwnDefaultPort() throws IOException {
		final List<MailAccount> accounts = parser.parse(write("""
				accounts:
				  - {name: work, host: mail.example.org, security: starttls, login: alice, password: x}
				"""));

		assertThat(accounts.getFirst().port()).isEqualTo(143);
		// the first and the last port
		assertThat(parser.parse(write("accounts:\n  - {name: w, host: h, port: 1, login: a, password: x}\n")).getFirst()
				.port()).isEqualTo(1);
		assertThat(parser.parse(write("accounts:\n  - {name: w, host: h, port: 65535, login: a, password: x}\n"))
				.getFirst().port()).isEqualTo(65535);
		// an empty port is no port; an empty mailbox the default
		assertThat(parser.parse(write("accounts:\n  - {name: w, host: h, mailbox: null, login: a, password: x}\n"))
				.getFirst().mailbox()).isEqualTo("INBOX");
		assertThat(parser.parse(write("accounts:\n  - {name: w, host: h, port: null, login: a, password: x}\n")).getFirst()
				.port()).isEqualTo(993);
	}

	@Test
	void thePasswordIsNeverInToString() throws IOException {
		final MailAccount account = parser.parse(write("""
				accounts:
				  - {name: gmail, host: imap.gmail.com, login: alice, password: "%s"}
				""".formatted(SECRET))).getFirst();

		assertThat(account.toString()).doesNotContain(SECRET).contains("gmail");
		assertThat(account.password().toString()).doesNotContain(SECRET);
	}

	@Test
	void anEmptyFileOrListHasNoAccounts() throws IOException {
		assertThat(parser.parse(write(""))).isEmpty();
		assertThat(parser.parse(write("accounts:\n"))).isEmpty();
		assertThat(parser.parse(write("accounts: []\n"))).isEmpty();
		assertThat(parser.parse(write("null\n"))).isEmpty();
		assertThat(parser.parse(write("accounts: null\n"))).isEmpty();
	}

	@ParameterizedTest
	@ValueSource(strings = {"name", "host", "login", "password"})
	void eachRequiredFieldIsNamedWhenMissing(final String field) throws IOException {
		final String account = ("{name: gmail, host: imap.gmail.com, login: alice, password: \"" + SECRET + "\"}")
				.replaceFirst(field + ": [^,}]+(, )?", "").replace(", }", "}");
		final Path file = write("accounts:\n  - " + account + "\n");

		assertThatThrownBy(() -> parser.parse(file)).isInstanceOf(MailAccountsException.class)
				.hasMessageContaining("'" + field + "'").hasMessageNotContaining(SECRET);
	}

	/** D144: only over TLS, from the first byte or by STARTTLS made mandatory; never a plain connection. */
	@ParameterizedTest
	@ValueSource(strings = {"none", "plain", "ssl", "TLS "})
	void onlyTlsOrStarttls(final String security) throws IOException {
		final Path file = write("""
				accounts:
				  - {name: old, host: mail.example.org, port: 143, security: "%s", login: a, password: "%s"}
				""".formatted(security, SECRET));

		assertThatThrownBy(() -> parser.parse(file)).isInstanceOf(MailAccountsException.class)
				.hasMessageContaining("'old'").hasMessageContaining("tls or starttls").hasMessageNotContaining(SECRET);
	}

	@ParameterizedTest
	@ValueSource(strings = {"0", "65536", "-1", "\"x\""})
	void aPortIsANumberOfAPort(final String port) throws IOException {
		final Path file = write("""
				accounts:
				  - {name: gmail, host: imap.gmail.com, port: %s, login: alice, password: x}
				""".formatted(port));

		assertThatThrownBy(() -> parser.parse(file)).isInstanceOf(MailAccountsException.class)
				.hasMessageContaining("'port'");
	}

	/** The name is shown in the list and sent back to import: a short word. */
	@ParameterizedTest
	@ValueSource(strings = {"my mail", "a/b", "", "\"x:y\""})
	void anAccountsNameIsAWord(final String name) throws IOException {
		final Path file = write("""
				accounts:
				  - {name: %s, host: imap.gmail.com, login: alice, password: x}
				""".formatted(name));

		assertThatThrownBy(() -> parser.parse(file)).isInstanceOf(MailAccountsException.class)
				.hasMessageContaining("'name'");
	}

	@Test
	void eachNameOnce() throws IOException {
		final Path file = write("""
				accounts:
				  - {name: gmail, host: imap.gmail.com, login: alice, password: x}
				  - {name: gmail, host: imap.gmail.com, login: bob, password: y}
				""");

		assertThatThrownBy(() -> parser.parse(file)).isInstanceOf(MailAccountsException.class)
				.hasMessageContaining("'gmail'").hasMessageContaining("twice");
	}

	@Test
	void notAListOfAccounts() throws IOException {
		final Path file = write("accounts: gmail\n");

		assertThatThrownBy(() -> parser.parse(file)).isInstanceOf(MailAccountsException.class)
				.hasMessageContaining("'accounts'");
		final Path notMappings = write("accounts:\n  - gmail\n");
		assertThatThrownBy(() -> parser.parse(notMappings)).isInstanceOf(MailAccountsException.class)
				.hasMessageContaining("#1");
		final Path onlyAList = write("- name: gmail\n");
		assertThatThrownBy(() -> parser.parse(onlyAList)).isInstanceOf(MailAccountsException.class)
				.hasMessageContaining("must hold 'accounts', a list");
	}

	/** YAML errors would quote the line, which may hold the password: only the position is told (as the users file). */
	@Test
	void brokenYamlNeverShowsThePassword() throws IOException {
		final Path file = write("accounts:\n  - {name: gmail, password: \"" + SECRET + "\" host: x}\n");

		assertThatThrownBy(() -> parser.parse(file)).isInstanceOf(MailAccountsException.class)
				.hasMessageContaining("line").hasMessageNotContaining(SECRET);
	}

	@Test
	void unknownFieldsAreWarnedAndIgnored(final CapturedOutput output) throws IOException {
		final List<MailAccount> accounts = parser.parse(write("""
				comment: mine
				accounts:
				  - {name: gmail, host: imap.gmail.com, login: alice, password: "%s", folder: Archive}
				""".formatted(SECRET)));

		assertThat(accounts).hasSize(1);
		assertThat(output).contains("Ignoring unknown field 'comment'").contains("Ignoring unknown field 'folder'")
				.contains("'gmail'").doesNotContain(SECRET);
	}
}
