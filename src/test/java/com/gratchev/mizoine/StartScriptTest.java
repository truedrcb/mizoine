package com.gratchev.mizoine;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** docs/mizoine.sh, with a stand-in for Java that prints its arguments. */
class StartScriptTest {

	private final Path dir;

	StartScriptTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	/** f29: the tools jar beside it is no server, though its name sorts last. */
	@Test
	void startsTheNewestServerJar() throws Exception {
		Files.copy(Path.of("docs/mizoine.sh"), dir.resolve("mizoine.sh"));
		for (final String jar : new String[] {"mizoine-1.0.0.jar", "mizoine-1.0.10.jar", "mizoine-1.0.9.jar", "mizoine-tools-1.0.10.jar"}) {
			Files.writeString(dir.resolve(jar), "");
		}
		final Path java = Files.writeString(dir.resolve("java.sh"), "#!/usr/bin/env bash\necho \"$@\"\necho Started MizoineApplication\nsleep 3\n");
		assertThat(java.toFile().setExecutable(true)).isTrue();

		final ProcessBuilder script = new ProcessBuilder("bash", "mizoine.sh").directory(dir.toFile()).redirectErrorStream(true);
		script.environment().put("JAVA", java.toString());
		script.environment().remove("JAR");
		final Process process = script.start();
		final String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		assertThat(process.waitFor()).as(output).isZero();
		assertThat(dir.resolve("mizoine.log")).content().startsWith("-jar mizoine-1.0.10.jar ");
	}
}
