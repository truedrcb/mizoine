package com.gratchev.mizoine.mail;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import com.gratchev.mizoine.facts.Facts;
import com.gratchev.mizoine.facts.MetaFile;
import com.gratchev.mizoine.markdown.HtmlMarkdown;

import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLWriteFeature;

/**
 * f17 step 2 (D2, D4, D5, D7): the files of an unpacked mail's folder, from its parts: {@code README.md} to read,
 * {@code headers.yaml} with every header, {@code meta.yaml} with the facts worth searching (f28 step 3), {@code mail.html} where the text came from the HTML, and every other part as
 * a file of a plain name that no other file of the folder has. Pure: the repository writes them (step 3).
 */
final class MailFolder {

	static final String README = "README.md";
	static final String HEADERS = "headers.yaml";
	static final String HTML = "mail.html";
	/** f28 step 3 (D7): the facts worth searching, beside every header in {@link #HEADERS}. */
	static final String META = MetaFile.NAME;
	/** D7: a part's file name keeps at most this many characters, its extension included (before a clash's number). */
	static final int NAME_LENGTH = 80;

	private static final String EML = ".eml";
	private static final int EXTENSION_LENGTH = 10;
	private static final DateTimeFormatter MINUTE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
	private static final YAMLMapper YAML = YAMLMapper.builder().disable(YAMLWriteFeature.WRITE_DOC_START_MARKER).build();
	private static final Map<String, String> EXTENSIONS = Map.of("image/png", ".png", "image/jpeg", ".jpg",
			"image/gif", ".gif", "text/plain", ".txt", "text/html", ".html", "application/pdf", ".pdf",
			"message/rfc822", EML);

	/** A file of the folder. */
	record MailFile(String name, byte[] content) {
	}

	private MailFolder() {
	}

	/** D2: the folder is named as the mail without its {@code .eml}. */
	static String folderName(final String mail) {
		return mail.toLowerCase(Locale.ROOT).endsWith(EML) ? mail.substring(0, mail.length() - EML.length()) : mail;
	}

	/** How many files {@link #files} makes of these parts: known before any is named. */
	static int count(final MailParts parts) {
		return 3 + (fromHtml(parts) ? 1 : 0) + parts.parts().size();
	}

	/** D4, D5: no plain text, but HTML: the text is converted from it, and the HTML kept. */
	private static boolean fromHtml(final MailParts parts) {
		return parts.text().isEmpty() && parts.html().isPresent();
	}

	/**
	 * @param mail the mail's own file name, which is moved into the folder: no part takes it
	 * @param zone the time zone of the date in {@code README.md}
	 */
	static List<MailFile> files(final MailParts parts, final String mail, final ZoneId zone) {
		final List<MailFile> attachments = attachments(parts.parts(), mail);
		final Map<String, String> pictures = new HashMap<>();
		for (int i = 0; i < parts.parts().size(); i++) {
			final String file = attachments.get(i).name();
			parts.parts().get(i).contentId().ifPresent(id -> pictures.put(id, link(file)));
		}
		final boolean fromHtml = fromHtml(parts);
		final String text = parts.text().map(written -> written.replace("\r\n", "\n").stripTrailing())
				.orElseGet(() -> HtmlMarkdown.of(parts.html().orElse(""), id -> pictures.getOrDefault(id, "")).stripTrailing());

		final List<MailFile> files = new ArrayList<>();
		files.add(utf8(README, readme(parts, zone, attachments, fromHtml, text)));
		files.add(utf8(HEADERS, YAML.writeValueAsString(headers(parts.headers()))));
		files.add(utf8(META, meta(parts, mail, zone)));
		if (fromHtml) {
			files.add(utf8(HTML, parts.html().orElseThrow()));
		}
		files.addAll(attachments);
		return files;
	}

	/** A new folder's file: every fact is new. */
	private static String meta(final MailParts parts, final String mail, final ZoneId zone) {
		return MetaFile.text(Facts.builder().text(Facts.ORIGINAL_NAME, mail).all(MailFacts.of(parts, zone)).build());
	}

	private static String readme(final MailParts parts, final ZoneId zone, final List<MailFile> attachments,
			final boolean fromHtml, final String text) {
		final List<String> facts = new ArrayList<>();
		fact(facts, "From", HtmlMarkdown.escaped(parts.from()));
		fact(facts, "To", HtmlMarkdown.escaped(parts.to()));
		fact(facts, "Cc", HtmlMarkdown.escaped(parts.cc()));
		parts.date().ifPresent(date -> fact(facts, "Date", MINUTE.format(date.atZone(zone))));
		fact(facts, "Attachments", String.join(", ", attachments.stream()
				.map(file -> "[" + HtmlMarkdown.escaped(file.name()) + "](" + link(file.name()) + ")").toList()));
		fact(facts, "The HTML as sent", fromHtml ? "[" + HTML + "](" + HTML + ")" : "");
		fact(facts, "Could not be read", HtmlMarkdown.escaped(String.join(", ", parts.unreadable())));

		final String subject = parts.subject().isBlank() ? "(no subject)" : HtmlMarkdown.escaped(parts.subject());
		final List<String> blocks = new ArrayList<>(List.of("# " + subject));
		if (!facts.isEmpty()) {
			blocks.add(String.join("\n", facts));
		}
		if (!text.isEmpty()) {
			blocks.add(text);
		}
		return String.join("\n\n", blocks) + "\n";
	}

	private static void fact(final List<String> facts, final String name, final String value) {
		if (!value.isEmpty()) {
			facts.add("- **" + name + ":** " + value);
		}
	}

	/** A file's name as a link from {@code README.md} beside it. */
	private static String link(final String name) {
		return URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
	}

	/** D5: in order; a header that occurs several times as a list, under its first spelling. */
	private static Map<String, Object> headers(final List<MailHeader> headers) {
		final Map<String, String> spelling = new HashMap<>();
		final Map<String, List<String>> values = new LinkedHashMap<>();
		for (final MailHeader header : headers) {
			final String name = spelling.computeIfAbsent(header.name().toLowerCase(Locale.ROOT), key -> header.name());
			values.computeIfAbsent(name, key -> new ArrayList<>()).add(header.value());
		}
		final Map<String, Object> yaml = new LinkedHashMap<>();
		values.forEach((name, list) -> yaml.put(name, list.size() == 1 ? list.getFirst() : list));
		return yaml;
	}

	/** D7: every part as a file; no two names alike, in any case, nor like the folder's other files. */
	private static List<MailFile> attachments(final List<MailPart> parts, final String mail) {
		final Set<String> taken = new HashSet<>();
		for (final String name : List.of(README, HEADERS, META, HTML, mail)) {
			taken.add(name.toLowerCase(Locale.ROOT));
		}
		final List<MailFile> files = new ArrayList<>();
		for (int i = 0; i < parts.size(); i++) {
			final MailPart part = parts.get(i);
			files.add(new MailFile(free(name(part, i + 1), taken), part.content()));
		}
		return files;
	}

	private static String name(final MailPart part, final int number) {
		final String written = part.name().or(() -> subject(part)).map(MailFolder::plain).orElse("");
		final String extension = EXTENSIONS.getOrDefault(part.type(), ".bin");
		return written.isEmpty() ? "part-" + number + extension : cut(written);
	}

	/** A mail in the mail without a name: its subject, as {@code Subject.eml}. */
	private static Optional<String> subject(final MailPart part) {
		if (!part.type().equals("message/rfc822")) {
			return Optional.empty();
		}
		return MailReader.read(part.content()) instanceof final MailReader.Read.Mail inner
				&& !inner.parts().subject().isBlank() ? Optional.of(inner.parts().subject() + EML) : Optional.empty();
	}

	/** The rules of the mail's own file name; never hidden: no dot first. */
	private static String plain(final String name) {
		return MailFileName.plain(MailFileName.plain(name).replaceFirst("^[.\\s]+", ""));
	}

	private static String cut(final String name) {
		if (name.codePointCount(0, name.length()) <= NAME_LENGTH) {
			return name;
		}
		final String extension = extension(name);
		final String base = name.substring(0, name.length() - extension.length());
		return base.codePoints().limit(NAME_LENGTH - extension.codePointCount(0, extension.length()))
				.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().strip()
				+ extension;
	}

	/** The name's ending from its last dot, if short; else none. */
	private static String extension(final String name) {
		final int dot = name.lastIndexOf('.');
		return dot > 0 && name.length() - dot <= EXTENSION_LENGTH ? name.substring(dot) : "";
	}

	private static String free(final String name, final Set<String> taken) {
		final String extension = extension(name);
		final String base = name.substring(0, name.length() - extension.length());
		String free = name;
		for (int number = 2; !taken.add(free.toLowerCase(Locale.ROOT)); number++) {
			free = base + " (" + number + ")" + extension;
		}
		return free;
	}

	private static MailFile utf8(final String name, final String text) {
		return new MailFile(name, text.getBytes(StandardCharsets.UTF_8));
	}
}
