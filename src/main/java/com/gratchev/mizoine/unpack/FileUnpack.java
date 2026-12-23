package com.gratchev.mizoine.unpack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import com.gratchev.mizoine.facts.Facts;
import com.gratchev.mizoine.facts.MetaFile;
import com.gratchev.mizoine.facts.PdfFacts;
import com.gratchev.mizoine.facts.PictureFacts;
import com.gratchev.mizoine.repositories.FolderUnpack;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.Unpacked;

/**
 * f28 step 3 (D10): a picture or PDF unpacked into a folder beside it, named as the file without its ending: its facts
 * in {@code meta.yaml}, the tag {@code unpacked:picture} or {@code unpacked:pdf} (as f17 D3), and the file moved in.
 * Its text (OCR, a PDF's own text) is not part of it yet (BACKLOG §4).
 */
public class FileUnpack {

	public static final String PICTURE = "unpacked:picture";
	public static final String PDF = "unpacked:pdf";

	/** What a file is, and its facts. */
	record Found(String tag, Facts facts) {
	}

	private final RepositoryFiles files;
	private final FolderUnpack folders;
	private final long maxFileSize;

	/** @param maxFileSize the largest file that may be read, as for every upload */
	public FileUnpack(final RepositoryFiles files, final FolderUnpack folders, final long maxFileSize) {
		this.files = files;
		this.folders = folders;
		this.maxFileSize = maxFileSize;
	}

	/** @throws RepositoryFiles.NotVisibleException where the user may not write beside the file, or cannot read it */
	public Unpacked unpack(final String user, final String repository, final List<String> file) {
		files.checkWritableFolder(user, repository, file.subList(0, file.size() - 1));
		final Path source = files.readableFile(user, repository, file);
		final String name = file.getLast();
		try {
			if (Files.size(source) > maxFileSize) {
				return new Unpacked.TooLarge();
			}
		} catch (final IOException e) {
			return new Unpacked.Failed("The file could not be read.");
		}
		return read(source, name).map(found -> folders.into(user, repository, file, folderName(name),
				List.of(meta(name, found.facts())), found.tag())).orElse(new Unpacked.NotUnpackable());
	}

	/** The new folder's facts: the file's name, then what was read from it. */
	private static FolderUnpack.NewFile meta(final String name, final Facts facts) {
		final Facts all = Facts.builder().text(Facts.ORIGINAL_NAME, name).all(facts).build();
		return new FolderUnpack.NewFile(MetaFile.NAME, MetaFile.text(all).getBytes(StandardCharsets.UTF_8));
	}

	/** A PDF by its ending, read as one; else a picture, if metadata-extractor reads it as an image. */
	static Optional<Found> read(final Path source, final String name) {
		if (name.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
			return PdfFacts.of(source).map(facts -> new Found(PDF, facts));
		}
		return PictureFacts.of(source).filter(facts -> String.valueOf(facts.values().get("type")).startsWith("image/"))
				.map(facts -> new Found(PICTURE, facts));
	}

	/** The name without its ending (from its last dot, if not the first character). */
	static String folderName(final String name) {
		final int dot = name.lastIndexOf('.');
		return dot > 0 ? name.substring(0, dot) : name;
	}
}
