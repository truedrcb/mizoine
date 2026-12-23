package com.gratchev.mizoine.thumbnails;

import java.util.Map;
import java.util.Objects;

import com.gratchev.mizoine.thumbnails.Thumbnails.FileThumbnails;
import com.gratchev.mizoine.thumbnails.Thumbnails.FolderThumbnails;

/**
 * Step 103: what the folder page needs to show its previews: which files and subfolders are shown as documents (they
 * leave the lists), their pages, the state in words, and where Update previews starts its job.
 *
 * @param url where a job for this folder starts, and where its previews are read
 * @param factsMissing f28 step 4 (D4): an unpacked folder here lacks its {@code meta.yaml}, which the job adds
 */
public record FolderPreviews(FolderThumbnails thumbnails, String url, boolean factsMissing) {

	public boolean isEmpty() {
		return thumbnails.files().isEmpty() && thumbnails.folders().isEmpty();
	}

	/** Whether Update previews would make anything. */
	public boolean wanted() {
		return thumbnails.wanted() || factsMissing;
	}

	/** Whether this file is shown as a document. */
	public boolean file(final String name) {
		return thumbnails.files().containsKey(name);
	}

	/** Whether this subfolder is shown as a document (D140). */
	public boolean folder(final String name) {
		return thumbnails.folders().containsKey(name);
	}

	public FileThumbnails of(final String file) {
		return thumbnails.files().get(file);
	}

	/** A picture folder's pictures, by name. */
	public Map<String, FileThumbnails> pictures(final String folder) {
		return thumbnails.folders().get(folder);
	}

	/** How many files, and subfolders, are shown as documents: all of them, and their list is not shown. */
	public int files() {
		return thumbnails.files().size();
	}

	public int folders() {
		return thumbnails.folders().size();
	}

	/** What the page says about a picture folder: the first of its pictures that has something to say. */
	public String folderWords(final String folder) {
		return pictures(folder).values().stream().map(FileThumbnails::words).filter(Objects::nonNull).findFirst()
				.orElse(null);
	}
}
