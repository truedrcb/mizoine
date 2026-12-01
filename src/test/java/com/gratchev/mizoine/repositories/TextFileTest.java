package com.gratchev.mizoine.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** D21: a file as text only if it is valid UTF-8, has no NUL byte and is not larger than 2 MB (Markdown page, agents' read_file, search). */
class TextFileTest {

	private final Path dir;

	TextFileTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	@Test
	void utf8TextIsRead() throws IOException {
		final Path file = Files.writeString(dir.resolve("ru.md"), "мой дом");

		assertThat(TextFile.read(file)).hasValue("мой дом");
	}

	@Test
	void notUtf8IsNotText() throws IOException {
		final Path file = Files.write(dir.resolve("latin1.md"), "Gr\u00fc\u00dfe".getBytes(StandardCharsets.ISO_8859_1));

		assertThat(TextFile.read(file)).isEmpty();
	}

	@Test
	void aNulByteIsNotText() throws IOException {
		// valid UTF-8, but binary: e.g. a file format with text inside
		final Path file = Files.writeString(dir.resolve("data.bin"), "header\u0000body");
		final Path first = Files.writeString(dir.resolve("first.bin"), "\u0000body");

		assertThat(TextFile.read(file)).isEmpty();
		assertThat(TextFile.read(first)).isEmpty();
	}

	@Test
	void upToTheLimitIsTextLargerIsNot() throws IOException {
		final Path limit = Files.writeString(dir.resolve("limit.md"), "x".repeat((int) TextFile.MAX_BYTES));
		final Path larger = Files.writeString(dir.resolve("larger.md"), "x".repeat((int) TextFile.MAX_BYTES + 1));

		assertThat(TextFile.read(limit)).isPresent();
		assertThat(TextFile.read(larger)).isEmpty();
		assertThat(TextFile.MAX_BYTES).isEqualTo(2 * 1024 * 1024);
	}

	// steps 84–85 (D110): previews read only the start of a file

	@Test
	void theStartOfASmallFileIsAllOfIt() throws IOException {
		final Path file = Files.writeString(dir.resolve("small.md"), "# Plan\n\nÜber");

		assertThat(TextFile.start(file)).contains(new TextFile.Start("# Plan\n\nÜber", false));
	}

	@Test
	void theStartOfALargeFileIsItsFirst16KbCutBeforeAnIncompleteLetter() throws IOException {
		final String head = "x".repeat(TextFile.START_BYTES - 1);
		// "ü" is two bytes: the first is the last byte read, the second is not
		final Path file = Files.writeString(dir.resolve("large.md"), head + "ü" + "y".repeat(100));

		assertThat(TextFile.start(file)).contains(new TextFile.Start(head, true));
		assertThat(TextFile.START_BYTES).isEqualTo(16 * 1024);
	}

	@Test
	void theStartIsTextOnlyAsAWholeFileIs() throws IOException {
		final Path latin1 = Files.write(dir.resolve("latin1.md"), "Über".getBytes(StandardCharsets.ISO_8859_1));
		final Path nul = Files.write(dir.resolve("nul.md"), new byte[] {'a', 0, 'b'});
		final Path nulFirst = Files.write(dir.resolve("nul-first.md"), new byte[] {0, 'b'});

		assertThat(TextFile.start(latin1)).isEmpty();
		assertThat(TextFile.start(nul)).isEmpty();
		assertThat(TextFile.start(nulFirst)).isEmpty();
		assertThat(TextFile.start(dir.resolve("gone.md"))).isEmpty();
	}

	@Test
	void anyByteAfterTheStartMeansCut() throws IOException {
		final byte[] bytes = new byte[TextFile.START_BYTES + 1];
		Arrays.fill(bytes, 0, TextFile.START_BYTES, (byte) 'x');
		// the one byte after the start is a NUL: not read as text, but the file goes on
		final Path file = Files.write(dir.resolve("one-more.md"), bytes);

		assertThat(TextFile.start(file)).hasValueSatisfying(start -> assertThat(start.cut()).isTrue());
	}
}
