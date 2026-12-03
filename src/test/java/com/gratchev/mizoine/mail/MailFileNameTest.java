package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.gratchev.mizoine.repositories.RepositoryFiles;

/**
 * f15 step 110 (D149): an imported mail's file name, {@code YYYY-MM-DD HHMM subject.eml}, from its date in the
 * server's time zone and its subject made a plain name.
 */
class MailFileNameTest {

	private static final Instant MONDAY = Instant.parse("2026-11-30T09:15:42Z");

	private static String name(final String subject) {
		return MailFileName.of(MONDAY, subject, ZoneOffset.UTC);
	}

	@Test
	void theDateThenTheSubject() {
		assertThat(name("Holiday photos")).isEqualTo("2026-11-30 0915 Holiday photos.eml");
	}

	@Test
	void theDateIsInTheServersTimeZone() {
		assertThat(MailFileName.of(MONDAY, "Holiday", ZoneId.of("Europe/Berlin"))).isEqualTo("2026-11-30 1015 Holiday.eml");
	}

	@Test
	void separatorsPercentAndControlCharactersBecomeSpacesAndSpacesAreCollapsed() {
		assertThat(name("Re:  a/b\\c 100%\tdone\u0007\r\n now")).isEqualTo("2026-11-30 0915 Re a b c 100 done now.eml");
		// a right-to-left override would show "photo\u202Egpj.exe" as "photoexe.jpg"
		assertThat(name("photo\u202Egpj.exe\u00A0x")).isEqualTo("2026-11-30 0915 photo gpj.exe x.eml");
	}

	@Test
	void charactersWindowsForbidsInNamesBecomeSpacesToo() {
		// so a clone of the repository on Windows holds the file
		assertThat(name("Re: \"Why?\" <a*b> | c")).isEqualTo("2026-11-30 0915 Re Why a b c.eml");
	}

	@Test
	void aLongSubjectIsCutToEightyCharacters() {
		assertThat(name("x".repeat(100))).isEqualTo("2026-11-30 0915 " + "x".repeat(80) + ".eml");
	}

	@Test
	void theCutNeverSplitsACharacterNorEndsWithASpace() {
		assertThat(name("a".repeat(79) + "😀 and more")).isEqualTo("2026-11-30 0915 " + "a".repeat(79) + "😀.eml");
		assertThat(name("a".repeat(79) + " b")).isEqualTo("2026-11-30 0915 " + "a".repeat(79) + ".eml");
	}

	@Test
	void withoutASubjectItSaysSo() {
		assertThat(name("")).isEqualTo("2026-11-30 0915 (no subject).eml");
		assertThat(name(" / % ")).isEqualTo("2026-11-30 0915 (no subject).eml");
	}

	@Test
	void theNameIsAlwaysAPlainFileName() {
		assertThat(name("../../etc/passwd")).isEqualTo("2026-11-30 0915 .. .. etc passwd.eml");
		assertThat(RepositoryFiles.isFileName(name("../../etc/passwd"))).isTrue();
		assertThat(RepositoryFiles.isFileName(name(".hidden"))).isTrue();
	}
}
