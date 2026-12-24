package com.gratchev.mizoine.files;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;

/**
 * f29 step 1 (D5): the one rule for names Mizoine makes from what others wrote (mail attachments f17 D7, migrated
 * comments and attachments f29): plain, never hidden, not too long, a taken name numbered.
 */
class FileNamesTest {

	@Test
	void aNameKeepsNoSeparatorNorWhatWindowsForbidsNorADotFirst() {
		assertThat(FileNames.plain("a/b\\c%d:e?f*g\"h<i>j|k")).isEqualTo("a b c d e f g h i j k");
		assertThat(FileNames.plain("tab\there\u202Eright")).isEqualTo("tab here right");
		assertThat(FileNames.plain("  ..hidden.txt")).isEqualTo("hidden.txt");
		assertThat(FileNames.plain(". .x")).isEqualTo("x");
		assertThat(FileNames.plain("/ % ")).isEmpty();
	}

	@Test
	void aLongNameIsCutBeforeItsEnding() {
		assertThat(FileNames.cut("x".repeat(100) + ".pdf", 80)).isEqualTo("x".repeat(76) + ".pdf");
		assertThat(FileNames.cut("short.pdf", 80)).isEqualTo("short.pdf");
		assertThat(FileNames.cut("abcdef", 5)).isEqualTo("abcde");
		// an "ending" longer than 10 characters is no ending
		assertThat(FileNames.cut("a".repeat(5) + "." + "b".repeat(20), 10)).isEqualTo("aaaaa.bbbb");
		// no space left at the cut
		assertThat(FileNames.cut("aaa bbb.txt", 8)).isEqualTo("aaa.txt");
		assertThat(FileNames.cut("a😀b😀c", 3)).isEqualTo("a😀b");
	}

	@Test
	void aTakenNameIsNumberedInAnyCase() {
		final Set<String> taken = new HashSet<>();

		assertThat(FileNames.free("a.png", taken)).isEqualTo("a.png");
		assertThat(FileNames.free("A.PNG", taken)).isEqualTo("A (2).PNG");
		assertThat(FileNames.free("a.png", taken)).isEqualTo("a (3).png");
		assertThat(FileNames.free("readme", taken)).isEqualTo("readme");
		assertThat(FileNames.free("readme", taken)).isEqualTo("readme (2)");
		// 10 characters are an ending, a dot first is none
		assertThat(FileNames.free("a.123456789", taken)).isEqualTo("a.123456789");
		assertThat(FileNames.free("a.123456789", taken)).isEqualTo("a (2).123456789");
		assertThat(FileNames.free(".x", taken)).isEqualTo(".x");
		assertThat(FileNames.free(".x", taken)).isEqualTo(".x (2)");
		assertThat(taken).contains("a.png", "a (2).png", "a (3).png", "readme", "readme (2)");
	}
}
