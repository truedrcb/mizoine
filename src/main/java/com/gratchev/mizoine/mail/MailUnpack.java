package com.gratchev.mizoine.mail;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.gratchev.mizoine.mail.MailFolder.MailFile;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryWriter.FolderResult;
import com.gratchev.mizoine.repositories.RepositoryWriter.MoveResult;
import com.gratchev.mizoine.repositories.RepositoryWriter.Precondition;
import com.gratchev.mizoine.repositories.RepositoryWriter.Result;
import com.gratchev.mizoine.tags.Tags;

/**
 * f17 step 3 (D2, D3, D7, D8, D9): a mail ({@code .eml}) unpacked into a folder beside it, named as the mail without
 * its ending: its files (step 2) through the one writer (size limit, change events), the tag {@code unpacked:email},
 * and the mail itself moved in last. All or nothing: a failure on the way removes what was made, and the mail stays.
 */
public class MailUnpack {

	/** D7: the most files an unpacked mail's folder gets, besides the mail itself. */
	public static final int MAX_FILES = 100;
	/** D3: the tag of an unpacked mail's folder. */
	public static final String TAG = "unpacked:email";

	private static final Logger LOG = LoggerFactory.getLogger(MailUnpack.class);
	private static final String EML = ".eml";

	/** What unpacking a mail did. */
	public sealed interface Unpacked {

		/** @param url the new folder's address */
		record Done(String url) implements Unpacked {
		}

		/** Not an {@code .eml} file, or nothing in it reads as a mail (D9). */
		record NotAMail() implements Unpacked {
		}

		/** D2: a folder, or a file, of the folder's name is there already; nothing done. */
		record FolderExists(String name) implements Unpacked {
		}

		/** The mail is larger than any file may be. */
		record TooLarge() implements Unpacked {
		}

		/** D7: more files than {@link #MAX_FILES}. */
		record TooMany(int files) implements Unpacked {
		}

		/** Something failed on the way; nothing is left of it (D8). */
		record Failed(String reason) implements Unpacked {
		}
	}

	private final RepositoryFiles files;
	private final long maxFileSize;
	private final ZoneId zone;

	/**
	 * @param maxFileSize the largest file that may be written, as for every upload
	 * @param zone the server's time zone, for the date in {@code README.md}
	 */
	public MailUnpack(final RepositoryFiles files, final long maxFileSize, final ZoneId zone) {
		this.files = files;
		this.maxFileSize = maxFileSize;
		this.zone = zone;
	}

	/**
	 * @param mail the mail's path in the repository
	 * @throws RepositoryFiles.NotVisibleException where the user may not write beside the mail, or cannot read it
	 */
	public Unpacked unpack(final String user, final String repository, final List<String> mail) {
		final String name = mail.getLast();
		final List<String> parent = mail.subList(0, mail.size() - 1);
		files.checkWritableFolder(user, repository, parent);
		final Path source = files.readableFile(user, repository, mail);
		if (!name.toLowerCase(Locale.ROOT).endsWith(EML)) {
			return new Unpacked.NotAMail();
		}
		try {
			if (Files.size(source) > maxFileSize) {
				return new Unpacked.TooLarge();
			}
			return switch (MailReader.read(Files.readAllBytes(source))) {
				case MailReader.Read.NotAMail _ -> new Unpacked.NotAMail();
				case MailReader.Read.Mail read -> unpacked(user, repository, mail, read.parts());
			};
		} catch (final IOException e) {
			return new Unpacked.Failed("The mail could not be read.");
		}
	}

	private Unpacked unpacked(final String user, final String repository, final List<String> mail,
			final MailParts parts) {
		// counted before the files are named: a mail of countless parts is refused at once
		final int count = MailFolder.count(parts);
		if (count > MAX_FILES) {
			return new Unpacked.TooMany(count);
		}
		final String name = MailFolder.folderName(mail.getLast());
		final List<String> folder = new ArrayList<>(mail.subList(0, mail.size() - 1));
		folder.add(name);
		final FolderResult made = files.createFolder(user, repository, folder, true);
		if (!(made instanceof FolderResult.Created)) {
			return made instanceof FolderResult.ParentMissing ? new Unpacked.Failed("Its folder is gone.")
					: new Unpacked.FolderExists(name);
		}
		final List<List<String>> written = new ArrayList<>();
		try {
			return filled(user, repository, mail, folder, MailFolder.files(parts, mail.getLast(), zone), written);
		} catch (final RuntimeException e) {
			LOG.warn("Unpacking {} in {} failed", mail, repository, e);
			removed(user, repository, folder, written);
			return new Unpacked.Failed(Optional.ofNullable(e.getMessage()).orElse("Unpacking failed."));
		}
	}

	private Unpacked filled(final String user, final String repository, final List<String> mail,
			final List<String> folder, final List<MailFile> content, final List<List<String>> written) {
		for (final MailFile file : content) {
			final List<String> path = child(folder, file.name());
			// listed first: a failure after the file is on disk still removes it
			written.add(path);
			final Result result = write(user, repository, path, file.content());
			if (!(result instanceof Result.Created)) {
				throw new IllegalStateException(file.name() + " could not be written.");
			}
		}
		files.setFolderTags(user, repository, folder, Tags.of(List.of(TAG)), Optional.empty());
		if (!(files.move(user, repository, mail, child(folder, mail.getLast()), false, Optional.empty())
				instanceof MoveResult.Moved)) {
			throw new IllegalStateException("The mail could not be moved into its folder.");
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

	/** D8: what was made, removed again; the folder last (its tags do not keep it). */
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

	private static List<String> child(final List<String> folder, final String name) {
		final List<String> child = new ArrayList<>(folder);
		child.add(name);
		return child;
	}
}
