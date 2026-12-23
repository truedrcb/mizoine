package com.gratchev.mizoine.repositories;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gratchev.mizoine.repositories.RepositoryWriter.FolderResult;
import com.gratchev.mizoine.repositories.RepositoryWriter.MoveResult;
import com.gratchev.mizoine.repositories.RepositoryWriter.Precondition;
import com.gratchev.mizoine.repositories.RepositoryWriter.Result;
import com.gratchev.mizoine.tags.Tags;

/**
 * f17 step 3 (D2, D3, D8), shared since f28 step 3: a file unpacked into a new folder beside it, through the one writer
 * (size limit, change events): the folder's new files, its tag, and the file itself moved in last. All or nothing: a
 * failure on the way removes what was made, and the file stays.
 */
public class FolderUnpack {

	private static final Logger LOG = LoggerFactory.getLogger(FolderUnpack.class);

	/** A file of the new folder. */
	public record NewFile(String name, byte[] content) {
	}

	private final RepositoryFiles files;
	private final long maxFileSize;

	/** @param maxFileSize the largest file that may be written, as for every upload */
	public FolderUnpack(final RepositoryFiles files, final long maxFileSize) {
		this.files = files;
		this.maxFileSize = maxFileSize;
	}

	/**
	 * @param file the file's path; the user may write in its folder (checked by the caller)
	 * @param name the new folder's name, beside the file
	 * @param content the folder's new files; none may have the file's name
	 */
	public Unpacked into(final String user, final String repository, final List<String> file, final String name,
			final List<NewFile> content, final String tag) {
		final List<String> folder = RepositoryFiles.child(file.subList(0, file.size() - 1), name);
		final FolderResult made = files.createFolder(user, repository, folder, true);
		if (!(made instanceof FolderResult.Created)) {
			return made instanceof FolderResult.ParentMissing ? new Unpacked.Failed("Its folder is gone.")
					: new Unpacked.FolderExists(name);
		}
		final List<List<String>> written = new ArrayList<>();
		try {
			return filled(user, repository, file, folder, content, tag, written);
		} catch (final RuntimeException e) {
			LOG.warn("Unpacking {} in {} failed", file, repository, e);
			removed(user, repository, folder, written);
			return new Unpacked.Failed(Optional.ofNullable(e.getMessage()).orElse("Unpacking failed."));
		}
	}

	private Unpacked filled(final String user, final String repository, final List<String> file,
			final List<String> folder, final List<NewFile> content, final String tag, final List<List<String>> written) {
		for (final NewFile newFile : content) {
			final List<String> path = RepositoryFiles.child(folder, newFile.name());
			// listed first: a failure after the file is on disk still removes it
			written.add(path);
			final Result result = write(user, repository, path, newFile.content());
			if (!(result instanceof Result.Created)) {
				throw new IllegalStateException(newFile.name() + " could not be written.");
			}
		}
		files.setFolderTags(user, repository, folder, Tags.of(List.of(tag)), Optional.empty());
		if (!(files.move(user, repository, file, RepositoryFiles.child(folder, file.getLast()), false, Optional.empty())
				instanceof MoveResult.Moved)) {
			throw new IllegalStateException("The file could not be moved into its folder.");
		}
		return new Unpacked.Done(RepositoryFiles.url(repository, folder, true));
	}

	private Result write(final String user, final String repository, final List<String> path, final byte[] content) {
		try (InputStream in = new ByteArrayInputStream(content)) {
			return files.write(user, repository, path, in, maxFileSize, Precondition.CREATE_ONLY);
		} catch (final IOException e) {
			throw new UncheckedIOException(e);
		}
	}

	/** f17 D8: what was made, removed again; the folder last (its tags do not keep it). */
	private void removed(final String user, final String repository, final List<String> folder,
			final List<List<String>> written) {
		try {
			files.setFolderTags(user, repository, folder, Tags.of(List.of()), Optional.empty());
			for (final List<String> path : written.reversed()) {
				files.delete(user, repository, path, false, Optional.empty());
			}
			files.delete(user, repository, folder, true, Optional.empty());
		} catch (final RuntimeException e) {
			LOG.error("Removing the half-made folder {} in {} failed", folder, repository, e);
		}
	}
}
