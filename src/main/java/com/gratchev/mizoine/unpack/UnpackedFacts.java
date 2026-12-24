package com.gratchev.mizoine.unpack;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.gratchev.mizoine.facts.Facts;
import com.gratchev.mizoine.facts.MetaFile;
import com.gratchev.mizoine.mail.MailFacts;
import com.gratchev.mizoine.mail.MailUnpack;
import com.gratchev.mizoine.repositories.FolderFacts;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryFiles.NotVisibleException;
import com.gratchev.mizoine.repositories.ShownFolders;

/**
 * f28 step 4 (D4): folders unpacked before {@code meta.yaml} existed (tagged {@code unpacked:…}, without it) get it
 * from the file inside, named as the folder: a mail, picture or PDF. Run by the previews job ("Update previews") on
 * what a folder's page shows: the folder and its subfolders, or the paths in place of those (f30), nothing deeper.
 */
public class UnpackedFacts {

	private static final String UNPACKED = "unpacked:";

	private final RepositoryFiles files;
	private final ShownFolders shownFolders;
	private final FolderFacts facts;
	private final long maxFileSize;
	private final ZoneId zone;

	/** @param zone of a mail's date, as on unpacking */
	public UnpackedFacts(final RepositoryFiles files, final ShownFolders shownFolders, final FolderFacts facts,
			final long maxFileSize, final ZoneId zone) {
		this.files = files;
		this.shownFolders = shownFolders;
		this.facts = facts;
		this.maxFileSize = maxFileSize;
		this.zone = zone;
	}

	/** The folder and its shown subfolders that are unpacked, have no {@code meta.yaml}, and the user may write in. */
	public List<List<String>> missing(final String user, final String repository, final List<String> folder) {
		final List<List<String>> missing = new ArrayList<>();
		final List<List<String>> candidates = new ArrayList<>();
		candidates.add(folder);
		shownFolders.in(user, repository, folder)
				.forEach(path -> candidates.add(RepositoryFiles.below(folder, String.join("/", path))));
		for (final List<String> candidate : candidates) {
			if (lacksFacts(user, repository, candidate)) {
				missing.add(candidate);
			}
		}
		return missing;
	}

	private boolean lacksFacts(final String user, final String repository, final List<String> folder) {
		return files.writableFolder(user, repository, folder)
				.filter(listing -> !listing.files().contains(MetaFile.NAME))
				.filter(listing -> files.folderTags(user, repository, folder).tags().texts().stream()
						.anyMatch(tag -> tag.startsWith(UNPACKED)))
				.isPresent();
	}

	/** Adds the facts of the file named as the folder; whether the folder has them now. */
	public boolean add(final String user, final String repository, final List<String> folder) {
		try {
			return source(user, repository, folder)
					.flatMap(name -> read(files.readableFile(user, repository, RepositoryFiles.child(folder, name)), name))
					.map(found -> facts.add(user, repository, folder, found))
					.filter(outcome -> outcome instanceof FolderFacts.Outcome.Added
							|| outcome instanceof FolderFacts.Outcome.Unchanged)
					.isPresent();
		} catch (final NotVisibleException e) {
			return false;
		}
	}

	/** The file unpacked into this folder: the one named as the folder, without its ending. */
	private Optional<String> source(final String user, final String repository, final List<String> folder) {
		return files.writableFolder(user, repository, folder).flatMap(listing -> listing.files().stream()
				.filter(name -> FileUnpack.folderName(name).equals(folder.getLast()) && !MetaFile.NAME.equals(name))
				.findFirst());
	}

	private Optional<Facts> read(final Path path, final String name) {
		try {
			if (Files.size(path) > maxFileSize) {
				return Optional.empty();
			}
			final Optional<Facts> found = MailUnpack.isMail(name) ? MailFacts.of(Files.readAllBytes(path), zone)
					: FileUnpack.read(path, name).map(FileUnpack.Found::facts);
			return found.map(facts -> Facts.builder().text(Facts.ORIGINAL_NAME, name).all(facts).build());
		} catch (final IOException e) {
			return Optional.empty();
		}
	}
}
