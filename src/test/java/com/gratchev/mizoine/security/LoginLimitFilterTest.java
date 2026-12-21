package com.gratchev.mizoine.security;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** f24 step 1 (D2): the time to wait as the login page says it. */
class LoginLimitFilterTest {

	/** Rounded up: trying again after the time said always works. */
	@ParameterizedTest
	@CsvSource({"PT0.001S, 1 minute", "PT1S, 1 minute", "PT60S, 1 minute", "PT60.001S, 2 minutes", "PT4M59S, 5 minutes",
			"PT5M, 5 minutes"})
	void theMinutesToWaitAreRoundedUp(final Duration left, final String words) {
		assertThat(LoginLimitFilter.minutes(left)).isEqualTo(words);
	}

	@ParameterizedTest
	@CsvSource({"PT0.001S, 1", "PT1S, 1", "PT1.000000001S, 2", "PT299.5S, 300", "PT5M, 300"})
	void theSecondsToWaitAreRoundedUpToo(final Duration left, final long seconds) {
		assertThat(LoginLimitFilter.seconds(left)).isEqualTo(seconds);
	}
}
