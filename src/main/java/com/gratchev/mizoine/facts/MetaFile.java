package com.gratchev.mizoine.facts;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.dataformat.yaml.YAMLMapper;
import tools.jackson.dataformat.yaml.YAMLWriteFeature;

/**
 * f28 step 1 (D1, D2, D4): a folder's {@code meta.yaml}, facts about the folder as a whole in flat keys. Mizoine only
 * adds keys that are missing, as lines at the end: what a person or agent wrote stays as it is, comments too. A file
 * that does not read as keys and values is never added to. Pure, but for {@link #read(Path)}.
 */
public final class MetaFile {

	/** D1: the file's name, a plain file listed like any other. */
	public static final String NAME = "meta.yaml";
	/** Larger is no facts file, but a mistake: not read. */
	public static final int MAX_BYTES = 1 << 20;

	private static final YAMLMapper YAML = YAMLMapper.builder().disable(YAMLWriteFeature.WRITE_DOC_START_MARKER)
			.enable(YAMLWriteFeature.MINIMIZE_QUOTES).enable(YAMLWriteFeature.ALWAYS_QUOTE_NUMBERS_AS_STRINGS).build();
	private static final TypeReference<LinkedHashMap<String, Object>> MAP = new TypeReference<>() {
	};

	/** What a folder's file holds. */
	public sealed interface Read {

		/** No such file. */
		record None() implements Read {
		}

		record Found(Facts facts) implements Read {
		}

		/** Not keys and values, not UTF-8, or too large: left as it is. */
		record Broken(String reason) implements Read {
		}
	}

	/** What adding facts to a file's text gives. */
	public sealed interface Merge {

		/** Every key there already, or nothing to add. */
		record Unchanged() implements Merge {
		}

		/** @param text the whole new text of the file */
		record Changed(String text) implements Merge {
		}

		/** The file does not read as keys and values: nothing added (D4). */
		record Broken(String reason) implements Merge {
		}
	}

	private MetaFile() {
	}

	/** @param folder the real path of the folder */
	public static Read read(final Path folder) {
		final Path file = folder.resolve(NAME);
		if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
			return new Read.None();
		}
		try {
			if (Files.size(file) > MAX_BYTES) {
				return new Read.Broken("larger than " + MAX_BYTES + " bytes");
			}
			return parse(StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
					.onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(Files.readAllBytes(file))).toString());
		} catch (final CharacterCodingException e) {
			return new Read.Broken("not UTF-8 text");
		} catch (final IOException e) {
			return new Read.Broken("cannot be read: " + e.getMessage());
		}
	}

	/** The facts in a file's text; no keys at all (empty, only comments) are no facts. */
	public static Read parse(final String text) {
		try {
			final JsonNode node = YAML.readTree(text);
			if (node == null || node.isMissingNode() || node.isNull()) {
				return new Read.Found(Facts.builder().build());
			}
			if (!node.isObject()) {
				return new Read.Broken("not keys and values");
			}
			return new Read.Found(new Facts(YAML.convertValue(node, MAP)));
		} catch (final JacksonException e) {
			return new Read.Broken(e.getOriginalMessage());
		}
	}

	/** The text of a new file with these facts. */
	public static String text(final Facts facts) {
		return added(Optional.empty(), facts) instanceof final Merge.Changed changed ? changed.text() : "";
	}

	/**
	 * D4: the keys of {@code facts} the file does not have yet, added at its end.
	 *
	 * @param current the file's text; empty for no file
	 */
	public static Merge added(final Optional<String> current, final Facts facts) {
		final Map<String, Object> there;
		switch (parse(current.orElse(""))) {
			case Read.Found found -> there = found.facts().values();
			case Read.Broken broken -> {
				return new Merge.Broken(broken.reason());
			}
			case Read.None _ -> throw new IllegalStateException("parsed text is never no file");
		}
		final List<String> lines = new ArrayList<>();
		facts.values().forEach((key, value) -> {
			if (!there.containsKey(key)) {
				lines.add(key + ": " + scalar(value));
			}
		});
		if (lines.isEmpty()) {
			return new Merge.Unchanged();
		}
		final String text = current.orElse("");
		final String start = text.isEmpty() || text.endsWith("\n") ? text : text + "\n";
		return new Merge.Changed(start + String.join("\n", lines) + "\n");
	}

	/** One value on one line: a list of numbers in brackets (D2), text quoted only where YAML would read it otherwise. */
	private static String scalar(final Object value) {
		if (value instanceof final List<?> list) {
			return list.stream().map(String::valueOf).collect(Collectors.joining(", ", "[", "]"));
		}
		if (value instanceof Number) {
			return value.toString();
		}
		return YAML.writeValueAsString(value).strip();
	}
}
