package com.gratchev.mizoine.mail;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;

import com.gratchev.mizoine.repositories.FolderUnpack;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.Unpacked;

/**
 * f17 step 3 (D2, D3, D7, D8, D9): a mail ({@code .eml}) unpacked into a folder beside it, named as the mail without
 * its ending: its files (step 2) and the tag {@code unpacked:email}, all or nothing ({@link FolderUnpack}).
 */
public class MailUnpack {

	/** D7: the most files an unpacked mail's folder gets, besides the mail itself. */
	public static final int MAX_FILES = 100;
	/** D3: the tag of an unpacked mail's folder. */
	public static final String TAG = "unpacked:email";

	private static final String EML = ".eml";

	private final RepositoryFiles files;
	private final FolderUnpack folders;
	private final long maxFileSize;
	private final ZoneId zone;

	/**
	 * @param maxFileSize the largest file that may be written, as for every upload
	 * @param zone the server's time zone, for the date in {@code README.md}
	 */
	public MailUnpack(final RepositoryFiles files, final long maxFileSize, final ZoneId zone) {
		this.files = files;
		this.folders = new FolderUnpack(files, maxFileSize);
		this.maxFileSize = maxFileSize;
		this.zone = zone;
	}

	/** Whether this file is one to unpack here: by its name, as the folder page offers it. */
	public static boolean isMail(final String name) {
		return name.toLowerCase(Locale.ROOT).endsWith(EML);
	}

	/**
	 * @param mail the mail's path in the repository
	 * @throws RepositoryFiles.NotVisibleException where the user may not write beside the mail, or cannot read it
	 */
	public Unpacked unpack(final String user, final String repository, final List<String> mail) {
		files.checkWritableFolder(user, repository, mail.subList(0, mail.size() - 1));
		final Path source = files.readableFile(user, repository, mail);
		if (!isMail(mail.getLast())) {
			return new Unpacked.NotUnpackable();
		}
		try {
			if (Files.size(source) > maxFileSize) {
				return new Unpacked.TooLarge();
			}
			return switch (MailReader.read(Files.readAllBytes(source))) {
				case MailReader.Read.NotAMail _ -> new Unpacked.NotUnpackable();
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
		return folders.into(user, repository, mail, MailFolder.folderName(mail.getLast()),
				MailFolder.files(parts, mail.getLast(), zone).stream()
						.map(file -> new FolderUnpack.NewFile(file.name(), file.content())).toList(), TAG);
	}
}
