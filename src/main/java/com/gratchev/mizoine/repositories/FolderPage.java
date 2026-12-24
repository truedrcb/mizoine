package com.gratchev.mizoine.repositories;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.gratchev.mizoine.facts.MetaFile;
import com.gratchev.mizoine.repositories.RepositoryController.Link;
import com.gratchev.mizoine.tags.Tags;

/**
 * Steps 83–86 (BACKLOG §4, the default layout): what a folder page shows, top to bottom: its description (its README
 * rendered), a preview of each other Markdown file, a preview of each subfolder, then the other files as lines. Each
 * entry once; a Markdown file that cannot be shown as text stays a line.
 *
 * @param description the README rendered, or null
 * @param addDescription whether to offer "Add description": the user may write here and there is no README (D115)
 * @param notes the other Markdown files, by name, each with its first lines (step 84)
 * @param folders the subfolders, or the paths in place of those with nothing in them (f30), by name, each with its
 *            README's title and first lines where it has one (step 85)
 * @param files the other files (step 86)
 * @param facts its {@code meta.yaml}, shown above its files (f28 step 6); null without one, or with a broken one
 */
record FolderPage(Part description, boolean addDescription, List<Part> notes, List<Part> folders, List<Link> files,
		PageFacts facts) {

	/** D109: the description's name, in any case. */
	static final String README = "README.md";

	/**
	 * One entry with what is rendered of it.
	 *
	 * @param link its name, URL, Edit and details, as in the list
	 * @param title for a subfolder: its README's leading heading; else null
	 * @param html the rendered description or first lines, safe to insert (D24); null for nothing to show
	 * @param more whether there is more than the first lines
	 * @param tags for a subfolder: its tags; else none
	 * @param facts for a subfolder: the day and who wrote it, from its {@code meta.yaml} (f28 step 6); else null
	 */
	record Part(Link link, String title, String html, boolean more, List<String> tags, String facts) {
	}

	/**
	 * @param folders the links of what is shown for the subfolders ({@link ShownFolders}), named by their paths
	 * @param files the files' links, as the listing has them
	 */
	static FolderPage of(final RepositoryConfig config, final RepositoryAccess access, final List<String> folder,
			final FolderListing listing, final List<Link> folders, final List<Link> files) {
		final Optional<String> readme = readme(listing.files());
		final Part description = readme.flatMap(name -> readable(config, access, folder, name))
				.flatMap(TextFile::read)
				.map(text -> new Part(link(files, readme.get()), null, MarkdownRenderer.render(text, readme.get()).html(), false,
						List.of(), null))
				.orElse(null);
		final List<Part> notes = new ArrayList<>();
		final List<Link> rest = new ArrayList<>();
		for (final Link file : files) {
			// the README is the description, or a line when it cannot be one (too large, no text): never a note
			if (readme.filter(file.name()::equals).isPresent()) {
				if (description == null) {
					rest.add(file);
				}
			} else {
				note(config, access, folder, file).ifPresentOrElse(notes::add, () -> rest.add(file));
			}
		}
		return new FolderPage(description, listing.writable() && readme.isEmpty(), notes,
				folders.stream().map(subfolder -> subfolder(config, access, folder, subfolder)).toList(), rest,
				facts(config, access, folder).orElse(null));
	}

	/** Step 84: a Markdown file's first lines, if its start is text. */
	private static Optional<Part> note(final RepositoryConfig config, final RepositoryAccess access,
			final List<String> folder, final Link file) {
		if (!MarkdownPage.isMarkdown(file.name())) {
			return Optional.empty();
		}
		return readable(config, access, folder, file.name()).flatMap(TextFile::start).map(start -> {
			final Preview.Lines lines = Preview.lines(start.text(), start.cut());
			return new Part(file, null, MarkdownRenderer.preview(lines.markdown(), file.name(), ""), lines.more(),
					List.of(), null);
		});
	}

	/** Step 85: a subfolder with its README's title and first lines, where it has one the user may read. */
	private static Part subfolder(final RepositoryConfig config, final RepositoryAccess access, final List<String> folder,
			final Link subfolder) {
		final List<String> segments = RepositoryFiles.below(folder, subfolder.name());
		final Optional<String> readme = readme(RepositoryPaths.childFiles(config.root(), segments));
		final String facts = facts(config, access, segments).map(PageFacts::line).orElse(null);
		final List<String> tags = RepositoryFiles.tags(config, access, segments).map(Tags::texts).orElse(List.of());
		return readme.flatMap(name -> readable(config, access, segments, name)).flatMap(TextFile::start)
				.map(start -> {
					final Preview.Lines lines = Preview.titled(start.text(), start.cut());
					return new Part(subfolder, lines.title(), lines.markdown().isEmpty() ? null
							: MarkdownRenderer.preview(lines.markdown(), readme.get(), subfolder.href()), lines.more(),
							tags, facts);
				})
				.orElse(new Part(subfolder, null, null, false, tags, facts));
	}

	/** f28 step 6: a folder's facts, where the user may read in it; its {@code meta.yaml} is never a link (as its tags). */
	private static Optional<PageFacts> facts(final RepositoryConfig config, final RepositoryAccess access,
			final List<String> folder) {
		return RepositoryFiles.readableFolder(config, access, folder).map(MetaFile::read)
				.flatMap(read -> read instanceof final MetaFile.Read.Found found ? Optional.of(PageFacts.of(found.facts()))
						: Optional.empty());
	}

	/** Step 97: a folder's title: its README's leading heading, where it has one the user may read. */
	static Optional<String> title(final RepositoryConfig config, final RepositoryAccess access, final List<String> folder) {
		return readme(RepositoryPaths.childFiles(config.root(), folder)).flatMap(name -> readable(config, access, folder, name))
				.flatMap(TextFile::start).flatMap(start -> Optional.ofNullable(Preview.titled(start.text(), start.cut()).title()));
	}

	/** D109: the first file named README.md in any case, by name. */
	private static Optional<String> readme(final List<String> names) {
		return names.stream().filter(README::equalsIgnoreCase).findFirst();
	}

	private static Optional<Path> readable(final RepositoryConfig config, final RepositoryAccess access,
			final List<String> folder, final String name) {
		return RepositoryFiles.readable(config, access, RepositoryFiles.child(folder, name));
	}

	private static Link link(final List<Link> files, final String name) {
		return files.stream().filter(file -> file.name().equals(name)).findFirst().orElseThrow();
	}
}
