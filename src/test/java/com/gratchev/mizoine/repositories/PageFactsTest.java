package com.gratchev.mizoine.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import com.gratchev.mizoine.facts.Facts;

/** f28 step 6 (D9): what a folder page shows of its {@code meta.yaml}: each fact, a map link, a line for its card. */
class PageFactsTest {

	private static PageFacts of(final Object... keysAndValues) {
		final Map<String, Object> values = new LinkedHashMap<>();
		for (int i = 0; i < keysAndValues.length; i += 2) {
			values.put((String) keysAndValues[i], keysAndValues[i + 1]);
		}
		return PageFacts.of(new Facts(values));
	}

	@Test
	void eachFactInTheOrderWritten() {
		assertThat(of("camera", "Google Pixel 9", "width", 64, "keywords", List.of("tax", "2026")).list()).containsExactly(
				new PageFacts.Fact("camera", "Google Pixel 9", null, null),
				new PageFacts.Fact("width", "64", null, null),
				new PageFacts.Fact("keywords", "tax, 2026", null, null));
	}

	@Test
	void aPositionHasItsMapAndTheMapsAppOfThePhone() {
		assertThat(of("position", List.of(54.1234, 12.0567)).list()).containsExactly(new PageFacts.Fact("position",
				"54.1234, 12.0567", "https://www.openstreetmap.org/?mlat=54.1234&mlon=12.0567#map=17/54.1234/12.0567",
				"geo:54.1234,12.0567"));
	}

	@Test
	void aPositionWrittenByHandAsTextCounts() {
		assertThat(of("position", "-33.8568, 151.2153").list().getFirst().map())
				.isEqualTo("https://www.openstreetmap.org/?mlat=-33.8568&mlon=151.2153#map=17/-33.8568/151.2153");
	}

	@Test
	void whatIsNoPositionOnEarthHasNoMap() {
		for (final Object wrong : List.of(List.of(91, 0), List.of(0, 181), List.of(-91, 0), List.of(0, -181), List.of(1),
				List.of("a", "b"), List.of("north", 12.0), List.of(54.1, "east"), "somewhere", List.of(1, 2, 3), "1, 2, 3")) {
			final PageFacts.Fact fact = of("position", wrong).list().getFirst();
			assertThat(fact.map()).as(String.valueOf(wrong)).isNull();
			assertThat(fact.geo()).as(String.valueOf(wrong)).isNull();
		}
	}

	@Test
	void thePolesAndTheDateLineArePlacesToo() {
		assertThat(of("position", List.of(90, 180)).list().getFirst().geo()).isEqualTo("geo:90,180");
		assertThat(of("position", List.of(-90, -180)).list().getFirst().geo()).isEqualTo("geo:-90,-180");
	}

	@Test
	void theCardTellsTheDayAndWhoWroteIt() {
		assertThat(of("type", "message/rfc822", "from", "bob@example.com", "date", "2026-12-02T11:00:00+01:00").line())
				.isEqualTo("2026-12-02 · bob@example.com");
		assertThat(of("taken", "2026-07-14T15:32:01+02:00", "camera", "Pixel").line()).isEqualTo("2026-07-14");
		assertThat(of("created", "2026-03-01T10:00:00Z", "author", "Carol").line()).isEqualTo("2026-03-01 · Carol");
		assertThat(of("author", "Carol").line()).isEqualTo("Carol");
		// a date written by hand some other way is shown as written
		assertThat(of("date", "spring 2025").line()).isEqualTo("spring 2025");
		assertThat(of("camera", "Pixel").line()).isNull();
	}
}
