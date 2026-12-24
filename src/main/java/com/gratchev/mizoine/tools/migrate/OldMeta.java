package com.gratchev.mizoine.tools.migrate;

import java.time.DateTimeException;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAccessor;
import java.time.temporal.TemporalQueries;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.gratchev.mizoine.facts.Facts;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * f29: a {@code meta.json} of the old Mizoine, of a project, an issue, a comment or an attachment.
 *
 * @param created the local time as written; {@code offset} only where the file names one
 * @param fileName an attachment's file in its folder
 * @param originalName its name before the upload
 * @param rest everything else, flat, so that nothing is lost: text, or a number
 */
record OldMeta(Optional<String> title, Optional<String> creator, Optional<LocalDateTime> created,
		Optional<ZoneOffset> offset, Optional<String> fileName, Optional<String> originalName,
		Optional<String> contentType, Map<String, Object> rest) {

	static final OldMeta NONE = new OldMeta(Optional.empty(), Optional.empty(), Optional.empty(), Optional.empty(),
			Optional.empty(), Optional.empty(), Optional.empty(), Map.of());

	private static final JsonMapper JSON = JsonMapper.builder().build();
	private static final String CREATED = "creationDate";
	private static final String UPLOAD = "upload";
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm:ss[XX]");

	/** @throws IllegalArgumentException if the text is no JSON object */
	static OldMeta parse(final String json) {
		final JsonNode node = read(json);
		final Optional<TemporalAccessor> date = text(node, CREATED).flatMap(OldMeta::date);
		final Set<String> known = date.isPresent() ? Set.of("title", "creator", "fileName", UPLOAD, CREATED)
				: Set.of("title", "creator", "fileName", UPLOAD);
		final Map<String, Object> rest = new LinkedHashMap<>();
		node.properties().stream().filter(property -> !known.contains(property.getKey()))
				.forEach(property -> flatten("", property.getKey(), property.getValue(), rest));
		final JsonNode upload = node.path(UPLOAD);
		return new OldMeta(text(node, "title"), text(node, "creator"), date.map(LocalDateTime::from),
				date.flatMap(OldMeta::offset), text(node, "fileName"),
				text(upload, "originalFileName"), text(upload, "contentType"), Collections.unmodifiableMap(rest));
	}

	private static JsonNode read(final String json) {
		try {
			final JsonNode node = JSON.readTree(json);
			if (node.isObject()) {
				return node;
			}
		} catch (final JacksonException e) {
			throw new IllegalArgumentException("not JSON: " + e.getOriginalMessage(), e);
		}
		throw new IllegalArgumentException("not a JSON object");
	}

	private static Optional<String> text(final JsonNode node, final String key) {
		return Optional.of(node.path(key)).filter(JsonNode::isValueNode).filter(value -> !value.isNull())
				.map(OldMeta::line).filter(text -> !text.isEmpty());
	}

	/** One line: a title is a heading or a value in {@code meta.yaml}. */
	private static String line(final JsonNode value) {
		return value.asString().replaceAll("\\s+", " ").strip();
	}

	private static Optional<TemporalAccessor> date(final String written) {
		try {
			return Optional.of(DATE.parse(written));
		} catch (final DateTimeException _) {
			return Optional.empty();
		}
	}

	private static Optional<ZoneOffset> offset(final TemporalAccessor date) {
		return Optional.ofNullable(date.query(TemporalQueries.offset()));
	}

	/** A nested key by its own name, or by its path when that name is taken. */
	private static void flatten(final String path, final String key, final JsonNode value, final Map<String, Object> rest) {
		if (value.isObject()) {
			value.properties().forEach(property -> flatten(path + key + ".", property.getKey(), property.getValue(), rest));
			return;
		}
		final Object plain = value.isNumber() ? value.numberValue() : value.isArray() ? list(value) : line(value);
		if (!plain.equals("")) {
			rest.put(rest.containsKey(key) ? path + key : key, plain);
		}
	}

	private static String list(final JsonNode array) {
		return array.valueStream().map(item -> item.isValueNode() ? line(item) : item.toString())
				.collect(Collectors.joining(", "));
	}

	/** The same, but written at this local time. */
	OldMeta createdAt(final LocalDateTime time) {
		return new OldMeta(title, creator, Optional.of(time), Optional.empty(), fileName, originalName, contentType, rest);
	}

	/** D6: a project's or issue's facts for its folder's {@code meta.yaml}. */
	Facts facts() {
		final Facts.Builder facts = Facts.builder().text("title", title.orElse(null)).text("author", creator.orElse(null));
		created.ifPresent(time -> offset.ifPresentOrElse(zone -> facts.time("created", time.atOffset(zone)),
				() -> facts.time("created", time)));
		return facts.all(new Facts(rest)).build();
	}

	/** What it says, in one line. */
	String known() {
		final Map<String, Object> known = new LinkedHashMap<>();
		title.ifPresent(text -> known.put("title", text));
		creator.ifPresent(text -> known.put("creator", text));
		created.ifPresent(time -> known.put("created", time));
		known.putAll(rest);
		return known.entrySet().stream().map(entry -> entry.getKey() + " " + entry.getValue()).collect(Collectors.joining(", "));
	}

	/** Whether the title only repeats the attachment's name. */
	boolean isNamedAsItsFile() {
		return title.isEmpty() || Stream.of(title, title.map("file "::concat))
				.anyMatch(name -> name.equals(fileName) || name.equals(originalName));
	}
}
