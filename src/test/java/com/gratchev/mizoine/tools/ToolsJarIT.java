package com.gratchev.mizoine.tools;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarFile;
import java.util.zip.ZipEntry;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.git.TestGit;
import com.gratchev.mizoine.users.PasswordHashing;

/** f29 step 3 (D9, D10): the finished jars, started as a user starts them. */
class ToolsJarIT {

	private static final Path TOOLS = Path.of(System.getProperty("tools.jar"));
	private static final Path SERVER = Path.of(System.getProperty("server.jar"));

	private final Path dir;

	ToolsJarIT(@TempDir final Path dir) {
		this.dir = dir;
	}

	private record Run(int exitCode, String output) {
	}

	@Test
	void bothJarsHashAPassword() throws Exception {
		for (final Path jar : List.of(TOOLS, SERVER)) {
			final Run run = run(jar, "a password\n", "hash-password");
			assertThat(run.exitCode()).as(run.output()).isZero();
			assertThat(PasswordHashing.encoder().matches("a password", run.output().strip())).isTrue();
		}
	}

	@Test
	void theToolsJarMigratesWithGit() throws Exception {
		final Path old = dir.resolve("old");
		final Path issue = Files.createDirectories(old.resolve("projects/P/issues/1"));
		Files.writeString(issue.resolve("description.md"), "text");
		Files.writeString(issue.resolve("meta.json"), "{\"title\": \"One: two\", \"creator\": \"artem\"}");
		Files.createDirectories(issue.resolve("status"));
		Files.writeString(issue.resolve("status/open"), "");
		final TestGit git = new TestGit(dir.resolve("home"));
		git.git(old, "init", "-q");
		git.git(old, "add", ".");
		git.git(old, "commit", "-q", "-m", "Old");

		final Run run = run(TOOLS, "", "migrate-0.1", old.toString(), "--apply");
		assertThat(run.exitCode()).as(run.output()).isZero();
		assertThat(old.resolve("P/P-1 One two/README.md")).hasContent("# One: two\n\ntext");
		assertThat(old.resolve("P/P-1 One two/.tags")).hasContent("status:open");
		assertThat(old.resolve("P/P-1 One two/meta.yaml")).hasContent("title: \"One: two\"\nauthor: artem");
		assertThat(git.git(old, "status", "--porcelain")).contains("projects/P/issues/1/description.md -> ");
	}

	@Test
	void withoutACommandTheToolsJarNamesThem() throws Exception {
		final Run run = run(TOOLS, "");
		assertThat(run.exitCode()).isEqualTo(2);
		assertThat(run.output()).startsWith("Usage: ");
	}

	@Test
	void theToolsJarHoldsNoServer() throws IOException {
		try (JarFile jar = new JarFile(TOOLS.toFile())) {
			assertThat(jar.stream().map(ZipEntry::getName).filter(name -> name.endsWith(".class")))
					.noneMatch(name -> name.contains("springframework/boot") || name.contains("springframework/web")
							|| name.contains("lucene") || name.startsWith("BOOT-INF") || name.endsWith("Controller.class"));
		}
		assertThat(Files.size(TOOLS)).isLessThan(5_000_000);
	}

	private Run run(final Path jar, final String input, final String... arguments) throws IOException, InterruptedException {
		final List<String> command = new ArrayList<>(List.of(
				System.getProperty("java.home") + File.separator + "bin" + File.separator + "java", "-jar", jar.toString()));
		command.addAll(List.of(arguments));
		final ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
		// the build's own settings, which Java would report in the output
		builder.environment().remove("JAVA_TOOL_OPTIONS");
		final Process process = builder.start();
		try (var stdin = process.getOutputStream()) {
			stdin.write(input.getBytes(StandardCharsets.UTF_8));
		}
		final String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
		return new Run(process.waitFor(), output);
	}
}
