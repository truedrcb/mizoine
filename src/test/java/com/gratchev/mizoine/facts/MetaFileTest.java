package com.gratchev.mizoine.facts;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** f28 step 1 (D2, D4): a folder's {@code meta.yaml}: flat keys about the whole folder; Mizoine only adds. */
class MetaFileTest {

	private static final Facts PHOTO = Facts.builder()
			.text("original-name", "IMG_20260714_153201.jpg")
			.time("taken", OffsetDateTime.parse("2026-07-14T15:32:01+02:00"))
			.text("camera", "Pixel 9")
			.position(54.1234, 12.0567)
			.build();

	private final Path folder;

	MetaFileTest(@TempDir final Path folder) {
		this.folder = folder;
	}

	@Test
	void theFactsOfANewFileAreFlatKeysInTheirOrder() {
		assertThat(MetaFile.added(Optional.empty(), PHOTO)).isEqualTo(new MetaFile.Merge.Changed("""
				original-name: IMG_20260714_153201.jpg
				taken: 2026-07-14T15:32:01+02:00
				camera: Pixel 9
				position: [54.1234, 12.0567]
				"""));
	}

	@Test
	void whatIsWrittenReadsBackAsTheSameFacts() throws IOException {
		write(((MetaFile.Merge.Changed) MetaFile.added(Optional.empty(), PHOTO)).text());

		assertThat(MetaFile.read(folder)).isEqualTo(new MetaFile.Read.Found(PHOTO));
	}

	@Test
	void textThatLooksLikeAnotherTypeStaysText() {
		final Facts odd = Facts.builder().text("title", "yes").text("subject", "12").text("note", "a: b # c").build();

		final String text = ((MetaFile.Merge.Changed) MetaFile.added(Optional.empty(), odd)).text();

		assertThat(MetaFile.parse(text)).isEqualTo(new MetaFile.Read.Found(odd));
	}

	@Test
	void emptyValuesAreLeftOut() {
		final Facts facts = Facts.builder().text("camera", "  ").text("lens", null).time("taken", (OffsetDateTime) null).text("title", "Plan")
				.build();

		assertThat(facts.values()).containsExactly(Map.entry("title", "Plan"));
	}

	@Test
	void keysWrittenByHandStayAsTheyAreWithTheirComments() {
		final String mine = "# my holiday\ncamera: my old camera   # wrong in the photo\nprice: 12\n";

		assertThat(MetaFile.added(Optional.of(mine), PHOTO)).isEqualTo(new MetaFile.Merge.Changed(mine + """
				original-name: IMG_20260714_153201.jpg
				taken: 2026-07-14T15:32:01+02:00
				position: [54.1234, 12.0567]
				"""));
	}

	@Test
	void aFileWithoutItsLastLineBreakGetsOneBeforeTheNewKeys() {
		assertThat(MetaFile.added(Optional.of("price: 12"), Facts.builder().text("camera", "Pixel 9").build()))
				.isEqualTo(new MetaFile.Merge.Changed("price: 12\ncamera: Pixel 9\n"));
	}

	@Test
	void nothingNewChangesNothing() {
		final String all = ((MetaFile.Merge.Changed) MetaFile.added(Optional.empty(), PHOTO)).text();

		assertThat(MetaFile.added(Optional.of(all), PHOTO)).isEqualTo(new MetaFile.Merge.Unchanged());
		assertThat(MetaFile.added(Optional.empty(), Facts.builder().build())).isEqualTo(new MetaFile.Merge.Unchanged());
	}

	@Test
	void anEmptyFileHasNoKeysYet() {
		assertThat(MetaFile.added(Optional.of(""), Facts.builder().text("camera", "Pixel 9").build()))
				.isEqualTo(new MetaFile.Merge.Changed("camera: Pixel 9\n"));
		assertThat(MetaFile.parse("# only a comment\n")).isEqualTo(new MetaFile.Read.Found(Facts.builder().build()));
	}

	@Test
	void aBrokenFileIsReportedAndNeverAddedTo() {
		for (final String broken : List.of("camera: [unclosed\n", "- a list\n- not keys\n", "just text\n")) {
			assertThat(MetaFile.added(Optional.of(broken), PHOTO)).as(broken).isInstanceOf(MetaFile.Merge.Broken.class);
			assertThat(MetaFile.parse(broken)).as(broken).isInstanceOf(MetaFile.Read.Broken.class);
		}
	}

	@Test
	void valuesWrittenByHandAreReadAsWritten() throws IOException {
		write("people: [Alice, Bob]\namount: 12.5\nplace:\n  city: Rostock\n");

		assertThat(MetaFile.read(folder)).isEqualTo(new MetaFile.Read.Found(new Facts(Map.of(
				"people", List.of("Alice", "Bob"), "amount", 12.5, "place", Map.of("city", "Rostock")))));
	}

	@Test
	void aFolderWithoutTheFileHasNone() {
		assertThat(MetaFile.read(folder)).isEqualTo(new MetaFile.Read.None());
	}

	@Test
	void aFileThatIsNotTextIsBroken() throws IOException {
		Files.write(folder.resolve(MetaFile.NAME), new byte[] { (byte) 0xff, (byte) 0xfe, 'a' });

		assertThat(MetaFile.read(folder)).isInstanceOf(MetaFile.Read.Broken.class);
	}

	@Test
	void aFileUpToTheLimitIsReadOneByteMoreIsNot() throws IOException {
		final String line = "camera: Pixel 9\n";
		write(line + "#".repeat(MetaFile.MAX_BYTES - line.length() - 1) + "\n");
		assertThat(MetaFile.read(folder)).isEqualTo(new MetaFile.Read.Found(Facts.builder().text("camera", "Pixel 9").build()));

		write(line + "#".repeat(MetaFile.MAX_BYTES - line.length()) + "\n");
		assertThat(MetaFile.read(folder)).isEqualTo(new MetaFile.Read.Broken("larger than 1048576 bytes"));
	}

	@Test
	void aFileThatCannotBeReadIsBroken() throws IOException {
		write("camera: Pixel 9\n");
		final Path file = folder.resolve(MetaFile.NAME);
		Files.setPosixFilePermissions(file, java.util.Set.of());
		try {
			assertThat(MetaFile.read(folder)).isInstanceOfSatisfying(MetaFile.Read.Broken.class,
					broken -> assertThat(broken.reason()).startsWith("cannot be read: "));
		} finally {
			Files.setPosixFilePermissions(file, java.nio.file.attribute.PosixFilePermissions.fromString("rw-------"));
		}
	}

	@Test
	void aFolderInItsPlaceIsNone() throws IOException {
		Files.createDirectory(folder.resolve(MetaFile.NAME));

		assertThat(MetaFile.read(folder)).isEqualTo(new MetaFile.Read.None());
	}

	private void write(final String text) throws IOException {
		Files.writeString(folder.resolve(MetaFile.NAME), text, StandardCharsets.UTF_8);
	}
}
