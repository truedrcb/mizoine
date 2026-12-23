package com.gratchev.mizoine.facts;

import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoField;
import java.time.temporal.Temporal;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * f28 (D2): facts about a folder as a whole, flat keys in their order. Mizoine writes text, numbers and a position (two
 * numbers); a file written by hand may hold any YAML value under a key.
 *
 * @param values by key, in order; never {@code null} values
 */
public record Facts(Map<String, Object> values) {

	/** The name a file had before Mizoine renamed or moved it, e.g. into the folder it was unpacked into. */
	public static final String ORIGINAL_NAME = "original-name";

	public Facts {
		values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
	}

	public static Builder builder() {
		return new Builder();
	}

	/** Facts as read from a file: an empty value is no fact (D2). */
	public static final class Builder {

		private final Map<String, Object> values = new LinkedHashMap<>();

		private Builder() {
		}

		/** Left out when missing or blank; kept as written otherwise, trimmed. */
		public Builder text(final String key, final String value) {
			if (value != null && !value.isBlank()) {
				values.put(key, value.strip());
			}
			return this;
		}

		public Builder number(final String key, final Number value) {
			if (value != null) {
				values.put(key, value);
			}
			return this;
		}

		/** ISO 8601 with its offset, to the second. */
		public Builder time(final String key, final OffsetDateTime value) {
			return time(key, value, DateTimeFormatter.ISO_OFFSET_DATE_TIME);
		}

		/** ISO 8601 without an offset, to the second: where the source knows none (a camera's clock). */
		public Builder time(final String key, final LocalDateTime value) {
			return time(key, value, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
		}

		private Builder time(final String key, final Temporal value, final DateTimeFormatter format) {
			return value == null ? this : text(key, format.format(value.with(ChronoField.NANO_OF_SECOND, 0)));
		}

		/** D2: {@code position: [latitude, longitude]}, in degrees. */
		public Builder position(final double latitude, final double longitude) {
			values.put("position", List.of(latitude, longitude));
			return this;
		}

		/** The facts not named yet, after these. */
		public Builder all(final Facts facts) {
			facts.values().forEach(values::putIfAbsent);
			return this;
		}

		public Facts build() {
			return new Facts(values);
		}
	}
}
