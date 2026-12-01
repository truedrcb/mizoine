package com.gratchev.mizoine.repositories;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import com.gratchev.mizoine.files.TextFormats;

/**
 * A file read as text (D21): valid UTF-8, no NUL byte, and not larger than 2 MB. For the rendered Markdown page and for agents
 * reading files; anything else is given only as bytes (file download).
 */
public final class TextFile {

	/** 2 MB, from the list of text formats, which the editor reads too (step 69). */
	public static final long MAX_BYTES = TextFormats.STANDARD.maxBytes();

	/** Steps 84–85 (D110): how much of a file a preview reads. */
	public static final int START_BYTES = 16 * 1024;

	/**
	 * The start of a file as text.
	 *
	 * @param cut whether the file goes on after it
	 */
	public record Start(String text, boolean cut) {
	}

	private TextFile() {
	}

	/**
	 * Steps 84–85 (D110): the first {@link #START_BYTES} of a file, if they are valid UTF-8 without a NUL byte; a letter
	 * cut at the end is left out, so a large file is never read in full.
	 */
	public static Optional<Start> start(final Path file) {
		try (InputStream in = Files.newInputStream(file)) {
			final byte[] bytes = in.readNBytes(START_BYTES);
			final boolean cut = in.read() >= 0;
			final CharBuffer text = CharBuffer.allocate(bytes.length);
			// not the end of the input when cut: an incomplete letter at the end stays unread instead of an error
			if (strictUtf8().decode(ByteBuffer.wrap(bytes), text, !cut).isError()) {
				return Optional.empty();
			}
			final String start = text.flip().toString();
			return start.indexOf('\0') < 0 ? Optional.of(new Start(start, cut)) : Optional.empty();
		} catch (final IOException e) {
			// removed since it was listed
			return Optional.empty();
		}
	}

	/** @return the content, if it is valid UTF-8 without a NUL byte and not larger than {@link #MAX_BYTES} */
	public static Optional<String> read(final Path file) {
		try {
			if (Files.size(file) > MAX_BYTES) {
				return Optional.empty();
			}
			final String text = strictUtf8().decode(ByteBuffer.wrap(Files.readAllBytes(file))).toString();
			// valid UTF-8 may still be binary: text has no NUL byte (D21)
			return text.indexOf('\0') < 0 ? Optional.of(text) : Optional.empty();
		} catch (final CharacterCodingException e) {
			return Optional.empty();
		} catch (final IOException e) {
			// removed since it was resolved
			return Optional.empty();
		}
	}

	/** UTF-8 that reports every malformed byte instead of replacing it: text or not (D21). */
	private static CharsetDecoder strictUtf8() {
		return StandardCharsets.UTF_8.newDecoder()
				.onMalformedInput(CodingErrorAction.REPORT)
				.onUnmappableCharacter(CodingErrorAction.REPORT);
	}
}
