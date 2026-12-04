package com.gratchev.mizoine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

/** One check of a request's {@code Content-Type}, for the CSRF rules and the conversion of HTML (f18). */
class MediaTypesTest {

	@Test
	void theTypeWithOrWithoutParameters() {
		assertThat(MediaTypes.is(MediaType.TEXT_HTML, "text/html")).isTrue();
		assertThat(MediaTypes.is(MediaType.TEXT_HTML, "Text/HTML; charset=UTF-8")).isTrue();
		assertThat(MediaTypes.is(MediaType.APPLICATION_JSON, "application/json;charset=UTF-8")).isTrue();
	}

	@Test
	void notAnotherTypeAWildcardNoneOrNonsense() {
		assertThat(MediaTypes.is(MediaType.TEXT_HTML, "text/plain")).isFalse();
		assertThat(MediaTypes.is(MediaType.TEXT_HTML, "text/*")).isFalse();
		assertThat(MediaTypes.is(MediaType.TEXT_HTML, "*/*")).isFalse();
		assertThat(MediaTypes.is(MediaType.TEXT_HTML, null)).isFalse();
		assertThat(MediaTypes.is(MediaType.TEXT_HTML, "html")).isFalse();
		assertThat(MediaTypes.is(MediaType.TEXT_HTML, "")).isFalse();
	}
}
