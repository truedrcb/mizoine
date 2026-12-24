package com.gratchev.mizoine.repositories;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The subfolders and files of a repository folder that the user may see.
 *
 * @param repository repository name
 * @param path the folder, from the repository root, with leading and trailing slash ("/" = root)
 * @param folders names of the visible subfolders, sorted; no hidden folders
 * @param files names of the visible files, sorted; no hidden files; none above a granted folder (D4)
 * @param tags the folder's own tags (step 62); none for a folder only on the way to a grant
 * @param folderTags the tags of the subfolders that have any, by name
 * @param editable the files of a known text format, which open in the browser's editor (step 68, D73)
 * @param writable whether the user may write in this folder: create, replace, move and delete in it (step 68)
 * @param details size, last change and kind of each subfolder and file, by name (step 36e, D93)
 */
@Schema(description = "The subfolders and files of a folder that the user may see")
public record FolderListing(
		@Schema(description = "Repository name") String repository,
		@Schema(description = "The folder, from the repository root, with leading and trailing '/' ('/' = the root)")
		String path,
		@Schema(description = "Names of the visible subfolders, sorted") List<String> folders,
		@Schema(description = "Names of the visible files, sorted; none in folders above a granted folder")
		List<String> files,
		@Schema(description = "The folder's own tags; none in folders above a granted folder") List<String> tags,
		@Schema(description = "The tags of each subfolder that has any, by its name") Map<String, List<String>> folderTags,
		@Schema(description = "The files of a known text format, which can be edited in the browser") List<String> editable,
		@Schema(description = "Whether the user may write in this folder: create, replace, move and delete files in it")
		boolean writable,
		@Schema(description = "Size, last change and kind of each subfolder and file, by name") Map<String, Entry> details) {

	/**
	 * Step 36e: what the listing says about one entry.
	 *
	 * @param size bytes; none for a folder
	 * @param bare f30 (D6): {@code true} for a subfolder without a file the user may see; else null, left out
	 * @param kind {@code folder}, {@code text} (opens in the editor), {@code picture}, {@code pdf} or {@code other}
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public record Entry(@Schema(description = "Bytes; none for a folder") Long size,
			@Schema(description = "Last change") Instant modified,
			@Schema(description = "folder, text (opens in the editor), picture, pdf or other") String kind,
			@Schema(description = "true for a subfolder with no files in it that the user may see (its tags and its "
					+ "meta.yaml are files too): at most subfolders, so list it next to find something; else left out")
			Boolean bare) {
	}
}
