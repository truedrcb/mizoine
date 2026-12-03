package com.gratchev.mizoine.mail;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gratchev.mizoine.config.YamlFiles;
import com.gratchev.mizoine.mail.MailAccount.Security;

import tools.jackson.databind.JsonNode;

/**
 * f15 step 107 (D143, D144, D146): reads a user's mail accounts file. Unknown fields are warned and ignored, as in the
 * users file; anything else wrong refuses the whole file with a message that names the account and the field, never
 * the password.
 */
class MailAccountsParser {

	private static final Logger log = LoggerFactory.getLogger(MailAccountsParser.class);

	private static final String ACCOUNTS = "accounts";
	private static final String NAME = "name";
	private static final String HOST = "host";
	private static final String PORT = "port";
	private static final String SECURITY = "security";
	private static final String LOGIN = "login";
	private static final String PASSWORD = "password";
	private static final String MAILBOX = "mailbox";
	private static final Set<String> FIELDS = Set.of(NAME, HOST, PORT, SECURITY, LOGIN, PASSWORD, MAILBOX);
	private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}_-]{1,40}");
	private static final int LAST_PORT = 65_535;
	private static final String DEFAULT_MAILBOX = "INBOX";

	List<MailAccount> parse(final Path file) {
		return list(YamlFiles.readTree(file, "Mail accounts file", MailAccountsException::new), file)
				.map(list -> accounts(list, file)).orElse(List.of());
	}

	/** The list of accounts; none in an empty file. */
	private static Optional<JsonNode> list(final JsonNode root, final Path file) {
		if (root == null || root.isMissingNode() || root.isNull()) {
			return Optional.empty();
		}
		if (!root.isObject()) {
			throw new MailAccountsException("Mail accounts file " + file + " must hold '" + ACCOUNTS + "', a list");
		}
		root.propertyNames().stream().filter(name -> !ACCOUNTS.equals(name))
				.forEach(name -> log.warn("Ignoring unknown field '{}' in mail accounts file {}", name, file));
		final JsonNode list = root.get(ACCOUNTS);
		if (list == null || list.isNull()) {
			return Optional.empty();
		}
		if (!list.isArray()) {
			throw new MailAccountsException("'" + ACCOUNTS + "' in mail accounts file " + file + " must be a list");
		}
		return Optional.of(list);
	}

	private static List<MailAccount> accounts(final JsonNode list, final Path file) {
		final List<MailAccount> accounts = new ArrayList<>();
		final Set<String> names = new HashSet<>();
		int index = 0;
		for (final JsonNode node : list) {
			index++;
			final MailAccount account = account(node, index, file);
			if (!names.add(account.name())) {
				throw new MailAccountsException("Mail accounts file " + file + " names the account '" + account.name()
						+ "' twice");
			}
			accounts.add(account);
		}
		return List.copyOf(accounts);
	}

	private static MailAccount account(final JsonNode node, final int index, final Path file) {
		if (!node.isObject()) {
			throw new MailAccountsException("Account #" + index + " in mail accounts file " + file + " must be a mapping");
		}
		final String name = required(node, NAME, "Account #" + index, file);
		final String which = "Account '" + name + "'";
		if (!WORD.matcher(name).matches()) {
			throw new MailAccountsException(which + " in mail accounts file " + file + ": '" + NAME
					+ "' must be one word of letters, digits, '-' or '_'");
		}
		node.propertyNames().stream().filter(field -> !FIELDS.contains(field)).forEach(field -> log
				.warn("Ignoring unknown field '{}' of account '{}' in mail accounts file {}", field, name, file));
		final Security security = security(node, which, file);
		return new MailAccount(name, required(node, HOST, which, file), port(node, security, which, file), security,
				required(node, LOGIN, which, file), new MailPassword(required(node, PASSWORD, which, file)),
				optional(node, MAILBOX).orElse(DEFAULT_MAILBOX));
	}

	private static Security security(final JsonNode node, final String which, final Path file) {
		final String security = optional(node, SECURITY).orElse("tls");
		return switch (security) {
			case "tls" -> Security.TLS;
			case "starttls" -> Security.STARTTLS;
			default -> throw new MailAccountsException(which + " in mail accounts file " + file + ": '" + SECURITY
					+ "' must be tls or starttls (never a plain connection)");
		};
	}

	private static int port(final JsonNode node, final Security security, final String which, final Path file) {
		final JsonNode port = node.get(PORT);
		if (port == null || port.isNull()) {
			return security.defaultPort();
		}
		if (!port.isInt() || port.asInt() < 1 || port.asInt() > LAST_PORT) {
			throw new MailAccountsException(which + " in mail accounts file " + file + ": '" + PORT
					+ "' must be a number from 1 to " + LAST_PORT);
		}
		return port.asInt();
	}

	private static String required(final JsonNode node, final String field, final String which, final Path file) {
		return optional(node, field).orElseThrow(() -> new MailAccountsException(which + " in mail accounts file "
				+ file + " has no '" + field + "'"));
	}

	private static Optional<String> optional(final JsonNode node, final String field) {
		final JsonNode value = node.get(field);
		return value == null || value.isContainer() ? Optional.empty()
				: Optional.of(value.asString()).filter(text -> !text.isEmpty());
	}

}
