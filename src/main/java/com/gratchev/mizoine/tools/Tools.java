package com.gratchev.mizoine.tools;

import java.io.PrintStream;
import java.util.List;

import com.gratchev.mizoine.tools.migrate.MigrateCommand;
import com.gratchev.mizoine.users.HashPasswordCommand;

/**
 * f29 (D9, D10): the {@code main} of the tools jar ({@code mizoine-tools-<version>.jar}): what is run now and then
 * beside the server, without Spring Boot.
 */
public final class Tools {

	private Tools() {
	}

	/** @return process exit code */
	static int run(final String[] arguments, final PrintStream err) {
		final String command = arguments.length == 0 ? "" : arguments[0];
		return switch (command) {
			case HashPasswordCommand.NAME -> HashPasswordCommand.fromSystem().run();
			case MigrateCommand.NAME -> MigrateCommand.fromSystem().run(List.of(arguments).subList(1, arguments.length));
			default -> usage(command, err);
		};
	}

	private static int usage(final String command, final PrintStream err) {
		if (!command.isEmpty()) {
			err.println("Unknown command: " + command);
		}
		err.println("Usage: java -jar mizoine-tools.jar <command>");
		err.printf("  %-32s a password's hash for users.yaml%n", HashPasswordCommand.NAME);
		err.printf("  %-32s a repository of Mizoine 0.1 to plain folders and files; without --apply, only the report%n",
				MigrateCommand.USAGE);
		return 2;
	}

	public static void main(final String[] arguments) {
		System.exit(run(arguments, System.err));
	}
}
