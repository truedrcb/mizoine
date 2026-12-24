package com.gratchev.mizoine.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

/** f29 step 3: the tools jar's commands (D9, D10). That they do their work, {@code ToolsJarIT} checks on the jar. */
class ToolsTest {

	private final ByteArrayOutputStream err = new ByteArrayOutputStream();

	@Test
	void withoutACommandItNamesThem() {
		assertThat(run()).isEqualTo(2);
		assertThat(messages()).isEqualTo("""
				Usage: java -jar mizoine-tools.jar <command>
				  hash-password                    a password's hash for users.yaml
				  migrate-0.1 <folder> [--apply]   a repository of Mizoine 0.1 to plain folders and files; without --apply, only the report
				""");
	}

	@Test
	void anUnknownCommandIsNamed() {
		assertThat(run("migrate")).isEqualTo(2);
		assertThat(messages()).startsWith("Unknown command: migrate\nUsage: ");
	}

	@Test
	void theMigrationGetsItsArguments() {
		assertThat(run("migrate-0.1", "/no/such/folder")).isEqualTo(2);
	}

	private int run(final String... arguments) {
		return Tools.run(arguments, new PrintStream(err, true, StandardCharsets.UTF_8));
	}

	private String messages() {
		return err.toString(StandardCharsets.UTF_8);
	}
}
