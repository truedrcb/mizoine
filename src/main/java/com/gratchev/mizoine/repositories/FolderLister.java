package com.gratchev.mizoine.repositories;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.MediaType;

import com.gratchev.mizoine.files.FileVersion;
import com.gratchev.mizoine.files.TextFormats;
import com.gratchev.mizoine.tags.Tags;

/** Makes a folder's {@link FolderListing}: what the user may see in it, and what a page or an agent needs to know of each. */
final class FolderLister {

	private FolderLister() {
	}

	/**
	 * The subfolders and files the user may see in a folder already checked, with the tags of the folder and of its
	 * subfolders where the user may read inside them (step 62), which files are editable, and whether the user may
	 * write in it (step 68).
	 */
	static FolderListing list(final GrantedRepository granted, final List<String> segments) {
		final String path = segments.isEmpty() ? "/" : "/" + String.join("/", segments) + "/";
		final List<String> folders = granted.visibleFolders(segments);
		final Map<String, Path> readable = granted.visibleFiles(segments);
		final List<String> files = List.copyOf(readable.keySet());
		final Map<String, FolderListing.Entry> details = new LinkedHashMap<>();
		folders.forEach(name -> RepositoryPaths.resolveFolder(granted.root(), RepositoryFiles.child(segments, name))
				.ifPresent(folder -> details.put(name, new FolderListing.Entry(null, modified(folder), "folder",
						granted.isBare(RepositoryFiles.child(segments, name)) ? true : null))));
		readable.forEach((name, file) -> FileVersion.of(file)
				.ifPresent(version -> details.put(name, new FolderListing.Entry(version.size(),
						version.modified().toInstant(), kind(name), null))));
		return new FolderListing(granted.name(), path, folders, files,
				granted.tags(segments).map(Tags::texts).orElse(List.of()), folderTags(granted, segments, folders),
				files.stream().filter(TextFormats.STANDARD::isEditable).toList(), granted.access().canWriteIn(segments),
				details);
	}

	private static Map<String, List<String>> folderTags(final GrantedRepository granted, final List<String> segments,
			final List<String> folders) {
		final Map<String, List<String>> folderTags = new LinkedHashMap<>();
		folders.forEach(name -> granted.tags(RepositoryFiles.child(segments, name))
				.filter(tags -> !tags.isEmpty()).ifPresent(tags -> folderTags.put(name, tags.texts())));
		return folderTags;
	}

	/** Step 36e: text opens in the editor (D73); pictures and PDFs by the type the download would have. */
	private static String kind(final String name) {
		if (TextFormats.STANDARD.isEditable(name)) {
			return "text";
		}
		final MediaType type = FileDownload.type(name);
		if ("image".equals(type.getType())) {
			return "picture";
		}
		return MediaType.APPLICATION_PDF.equalsTypeAndSubtype(type) ? "pdf" : "other";
	}

	private static Instant modified(final Path folder) {
		try {
			return Files.getLastModifiedTime(folder).toInstant();
		} catch (final IOException e) {
			// removed since it was listed
			return null;
		}
	}
}
