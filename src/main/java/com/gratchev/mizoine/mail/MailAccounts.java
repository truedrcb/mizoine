package com.gratchev.mizoine.mail;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gratchev.mizoine.files.FileVersion;
import com.gratchev.mizoine.repositories.RepositoryFiles;

/**
 * f15 step 107 (D143): each user's mail accounts, from {@code <dir>/<username>.yaml}, read again when the file changes
 * (as the users file). A missing file means no accounts; a broken one too, warned once per version of the file. A user
 * name that is no plain file name reads nothing.
 * <p>
 * The folder holds passwords: inside a repository they could be read through Mizoine itself, so then it is not used
 * at all, and the server's log says why.
 */
public class MailAccounts {

	private static final Logger log = LoggerFactory.getLogger(MailAccounts.class);

	private static final String SUFFIX = ".yaml";

	/** What was read of one user's file, and from which version of it. */
	private record Loaded(Optional<FileVersion> version, List<MailAccount> accounts) {
	}

	private final Path dir;
	private final Supplier<List<Path>> repositoryRoots;
	private final MailAccountsParser parser = new MailAccountsParser();
	private final Map<String, Loaded> loaded = new ConcurrentHashMap<>();
	private final AtomicBoolean toldInside = new AtomicBoolean();

	/** @param repositoryRoots the roots of all repositories, asked on every use: repositories come and go */
	public MailAccounts(final Path dir, final Supplier<List<Path>> repositoryRoots) {
		this.dir = dir.toAbsolutePath().normalize();
		this.repositoryRoots = repositoryRoots;
	}

	/** @return the user's accounts, in the order of their file; never an exception */
	public List<MailAccount> of(final String user) {
		if (!RepositoryFiles.isFileName(user + SUFFIX) || insideARepository()) {
			return List.of();
		}
		final Path file = dir.resolve(user + SUFFIX);
		return loaded.compute(user, (name, known) -> current(file, known)).accounts();
	}

	private Loaded current(final Path file, final Loaded known) {
		// the version before the content: a change while reading is read next time
		final Optional<FileVersion> version = FileVersion.of(file);
		if (known != null && known.version().equals(version)) {
			return known;
		}
		if (version.isEmpty()) {
			return new Loaded(version, List.of());
		}
		try {
			return new Loaded(version, parser.parse(file));
		} catch (final MailAccountsException e) {
			log.warn("Mail accounts file {} cannot be used, its user has no mail accounts until it is fixed: {}", file,
					e.getMessage());
			return new Loaded(version, List.of());
		}
	}

	private boolean insideARepository() {
		final Path real = real(dir);
		final boolean inside = repositoryRoots.get().stream().map(MailAccounts::real).anyMatch(real::startsWith);
		if (inside && !toldInside.getAndSet(true)) {
			log.error("The mail accounts folder {} lies inside a repository, where its passwords could be read: no "
					+ "mail accounts are used. Move it out of every repository.", dir);
		}
		return inside;
	}

	/** Links resolved where the path exists, so that a link into a repository counts as inside it. */
	private static Path real(final Path path) {
		try {
			return path.toRealPath();
		} catch (final IOException e) {
			return path.toAbsolutePath().normalize();
		}
	}
}
