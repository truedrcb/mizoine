package com.gratchev.mizoine.files;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The one rule for names Mizoine makes from what others wrote: a mail's file and its attachments (f15 D149, f17 D7),
 * migrated comments and attachments (f29 D5). Moved here from the mail import (f29 step 1).
 */
public final class FileNames {

	/** An ending longer than this is no ending: it is cut like the rest. */
	private static final int EXTENSION_LENGTH = 10;

	/**
	 * Separators, {@code %} (D3), control and format characters (such as a right-to-left override), spaces, and the
	 * characters Windows forbids in names (so a clone of the repository there holds the file).
	 */
	private static final Pattern NOT_PLAIN = Pattern.compile("[/\\\\%:?*\"<>|\\p{Cc}\\p{Cf}\\p{Z}]+");

	private FileNames() {
	}

	/** A text in a name: each run of the characters a name keeps not is one space; stripped. */
	public static String words(final String text) {
		return NOT_PLAIN.matcher(text).replaceAll(" ").strip();
	}

	/** A text as a whole name: {@link #words}, and never hidden (no dot first). */
	public static String plain(final String name) {
		return words(words(name).replaceFirst("^[.\\s]+", ""));
	}

	/** At most {@code length} characters, cut before the ending; no space left at the cut. */
	public static String cut(final String name, final int length) {
		if (name.codePointCount(0, name.length()) <= length) {
			return name;
		}
		final String extension = extension(name);
		final String base = name.substring(0, name.length() - extension.length());
		return base.codePoints().limit(length - extension.codePointCount(0, extension.length()))
				.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString().strip()
				+ extension;
	}

	/** The name, or with {@code (2)}, {@code (3)} … before its ending: one not taken yet, in any case; then taken. */
	public static String free(final String name, final Set<String> taken) {
		final String extension = extension(name);
		final String base = name.substring(0, name.length() - extension.length());
		String free = name;
		for (int number = 2; !taken.add(free.toLowerCase(Locale.ROOT)); number++) {
			free = base + " (" + number + ")" + extension;
		}
		return free;
	}

	/** The name's ending from its last dot, if short; else none. */
	private static String extension(final String name) {
		final int dot = name.lastIndexOf('.');
		return dot > 0 && name.length() - dot <= EXTENSION_LENGTH ? name.substring(dot) : "";
	}
}
