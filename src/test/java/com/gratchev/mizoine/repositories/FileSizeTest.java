package com.gratchev.mizoine.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Step 36e: the size in the listing as people read it. */
class FileSizeTest {

	@ParameterizedTest
	@CsvSource({"0, 0 B", "1023, 1023 B", "1024, 1 KB", "1536, 2 KB", "1048575, 1024 KB", "1048576, 1.0 MB",
		"5767168, 5.5 MB"})
	void sizes(final long bytes, final String shown) {
		assertThat(RepositoryController.size(bytes)).isEqualTo(shown);
	}
}
