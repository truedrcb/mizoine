package com.gratchev.mizoine.mail;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import tools.jackson.databind.json.JsonMapper;

/** f15 step 111: a mail's id as text, in the list and in what the browser sends back to import it. */
class MailIdTest {

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@Test
	void theMailboxsValidityThenTheMailsUid() {
		assertThat(new MailId(1_764_000_000L, 42).text()).isEqualTo("1764000000-42");
		assertThat(MailId.parse("1764000000-42")).isEqualTo(new MailId(1_764_000_000L, 42));
	}

	@Test
	void inJsonItIsText() {
		assertThat(JSON.writeValueAsString(new MailId(7, 9))).isEqualTo("\"7-9\"");
		assertThat(JSON.readValue("\"7-9\"", MailId.class)).isEqualTo(new MailId(7, 9));
	}

	@ParameterizedTest
	@ValueSource(strings = {"", "7", "7-", "-9", "7-9-1", "a-9", "7--9", "+7-9", " 7-9", "99999999999999999999-1"})
	void anythingElseIsRefused(final String text) {
		assertThatThrownBy(() -> MailId.parse(text)).isInstanceOf(IllegalArgumentException.class)
				.hasMessage("not a mail id");
	}
}
