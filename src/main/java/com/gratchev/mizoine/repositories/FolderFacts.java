package com.gratchev.mizoine.repositories;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gratchev.mizoine.facts.Facts;
import com.gratchev.mizoine.facts.MetaFile;
import com.gratchev.mizoine.repositories.RepositoryFiles.FileContent;
import com.gratchev.mizoine.repositories.RepositoryFiles.NotVisibleException;
import com.gratchev.mizoine.repositories.RepositoryWriter.Precondition;
import com.gratchev.mizoine.repositories.RepositoryWriter.Result;

/**
 * f28 step 1 (D4): facts added to a folder's {@code meta.yaml} through the one writer (atomic, change events), only
 * where the user may write. Read with its version, written only over that version: a change in between is read again,
 * never written over.
 */
public class FolderFacts {

	/** A change of the file between reading and writing: read again so often, then give up. */
	static final int ATTEMPTS = 3;

	private static final Logger LOG = LoggerFactory.getLogger(FolderFacts.class);

	/** What adding did. */
	public sealed interface Outcome {

		record Added() implements Outcome {
		}

		/** Every key was there, or there was nothing to add. */
		record Unchanged() implements Outcome {
		}

		/** The file is no keys and values, or no text: left as it is (D4). */
		record Broken(String reason) implements Outcome {
		}

		/** A folder in the file's place, the folder gone, or changed again and again meanwhile. */
		record NotWritten(String reason) implements Outcome {
		}
	}

	private final RepositoryFiles files;

	public FolderFacts(final RepositoryFiles files) {
		this.files = files;
	}

	/** @throws NotVisibleException where the user may not write in the folder */
	public Outcome add(final String user, final String repository, final List<String> folder, final Facts facts) {
		files.checkWritableFolder(user, repository, folder);
		final List<String> file = RepositoryFiles.child(folder, MetaFile.NAME);
		for (int attempt = 0; attempt < ATTEMPTS; attempt++) {
			final Optional<FileContent> current = current(user, repository, file);
			if (current.isPresent() && !(current.get() instanceof FileContent.Text)) {
				return new Outcome.Broken("not text");
			}
			final Optional<FileContent.Text> text = current.map(FileContent.Text.class::cast);
			final Optional<Outcome> outcome = switch (MetaFile.added(text.map(FileContent.Text::content), facts)) {
				case MetaFile.Merge.Unchanged _ -> Optional.of(new Outcome.Unchanged());
				case MetaFile.Merge.Broken broken -> Optional.of(new Outcome.Broken(broken.reason()));
				case MetaFile.Merge.Changed changed -> written(user, repository, file, changed.text(),
						text.map(FileContent.Text::version));
			};
			if (outcome.isPresent()) {
				return outcome.get();
			}
		}
		LOG.warn("Facts of {} in {} not written: the file kept changing", folder, repository);
		return new Outcome.NotWritten("it kept changing meanwhile");
	}

	/** Empty for no file; a folder in its place reads as none and is found by the write. */
	private Optional<FileContent> current(final String user, final String repository, final List<String> file) {
		try {
			return Optional.of(files.readContent(user, repository, file, MetaFile.MAX_BYTES));
		} catch (final NotVisibleException e) {
			return Optional.empty();
		}
	}

	/** Empty: changed meanwhile, to be read again. */
	private Optional<Outcome> written(final String user, final String repository, final List<String> file,
			final String text, final Optional<String> version) {
		final Precondition precondition = version.map(Precondition::ifMatch).orElse(Precondition.CREATE_ONLY);
		final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		return switch (files.write(user, repository, file, new ByteArrayInputStream(bytes), MetaFile.MAX_BYTES,
				precondition)) {
			case Result.Created _, Result.Replaced _ -> Optional.of(new Outcome.Added());
			case Result.PreconditionFailed _ -> Optional.empty();
			case Result.IsFolder _ -> Optional.of(new Outcome.NotWritten("a folder of that name is in its place"));
			case Result other -> Optional.of(new Outcome.NotWritten(other.getClass().getSimpleName()));
		};
	}
}
