package com.gratchev.mizoine.repositories;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import com.gratchev.mizoine.facts.Facts;

/**
 * f28 step 6 (D9): what a folder page shows of its {@code meta.yaml}: each fact as written, a map for a position, and
 * a line for the folder's card in its parent's list.
 *
 * @param list the facts in the order written
 * @param line the day and who wrote it, for the card; null where there is neither
 */
public record PageFacts(List<Fact> list, String line) {

	/** The keys of a day, in the order they are looked for: a mail's, a picture's, a PDF's. */
	private static final List<String> DAYS = List.of("date", "taken", "created");
	/** The keys of who wrote it: a mail's sender, a PDF's author. */
	private static final List<String> WHO = List.of("from", "author");
	/** An ISO 8601 time, of which the card shows the day. */
	private static final Pattern ISO_TIME = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})T.*");
	private static final Pattern NUMBER = Pattern.compile("-?\\d{1,3}(\\.\\d+)?");

	/**
	 * One fact.
	 *
	 * @param value as words: a list's items one after the other
	 * @param map for a position: its place on OpenStreetMap; else null
	 * @param geo for a position: the {@code geo:} address that opens a phone's maps app; else null
	 */
	public record Fact(String key, String value, String map, String geo) {
	}

	static PageFacts of(final Facts facts) {
		final List<Fact> list = new ArrayList<>();
		facts.values().forEach((key, value) -> list.add(fact(key, value)));
		final String day = first(facts, DAYS).map(PageFacts::day).orElse(null);
		final String who = first(facts, WHO).orElse(null);
		final List<String> line = Stream.of(day, who).filter(part -> part != null).toList();
		return new PageFacts(List.copyOf(list), line.isEmpty() ? null : String.join(" · ", line));
	}

	private static Fact fact(final String key, final Object value) {
		final String words = value instanceof final List<?> items
				? String.join(", ", items.stream().map(String::valueOf).toList()) : String.valueOf(value);
		if (!"position".equals(key)) {
			return new Fact(key, words, null, null);
		}
		return position(words).map(place -> new Fact(key, words,
				"https://www.openstreetmap.org/?mlat=" + place[0] + "&mlon=" + place[1] + "#map=17/" + place[0] + "/"
						+ place[1],
				"geo:" + place[0] + "," + place[1])).orElse(new Fact(key, words, null, null));
	}

	/** Latitude and longitude as written, if they are two numbers of a place on earth. */
	private static Optional<String[]> position(final String words) {
		final String[] parts = words.split(",\\s*");
		if (parts.length != 2 || !NUMBER.matcher(parts[0]).matches() || !NUMBER.matcher(parts[1]).matches()) {
			return Optional.empty();
		}
		return Math.abs(Double.parseDouble(parts[0])) <= 90 && Math.abs(Double.parseDouble(parts[1])) <= 180
				? Optional.of(parts) : Optional.empty();
	}

	private static Optional<String> first(final Facts facts, final List<String> keys) {
		return keys.stream().filter(facts.values()::containsKey).findFirst()
				.map(key -> String.valueOf(facts.values().get(key)));
	}

	/** The day of an ISO 8601 time; anything else as written. */
	private static String day(final String time) {
		final var matcher = ISO_TIME.matcher(time);
		return matcher.matches() ? matcher.group(1) : time;
	}
}
