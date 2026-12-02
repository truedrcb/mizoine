package com.gratchev.mizoine.pages;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;

/**
 * Step 96 (D128): a date on a page is one form, "2026-11-30 13:05", in the reader's time zone: the server writes the
 * instant into {@code <time datetime>} (fragments/time.html) with this UTC form as its text, readable without
 * JavaScript; the page's script ({@code ui/times.js}) makes it local.
 */
public final class Times {

	private static final DateTimeFormatter UTC = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

	private Times() {
	}

	public static String utc(final Instant instant) {
		return UTC.format(instant);
	}
}
