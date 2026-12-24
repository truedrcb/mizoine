package com.gratchev.mizoine.tools.migrate;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

import com.gratchev.mizoine.facts.MetaFile;
import com.gratchev.mizoine.files.FileNames;
import com.gratchev.mizoine.tags.Tag;
import com.gratchev.mizoine.tags.Tags;

/**
 * f29 step 1: the plan that turns a repository of the old Mizoine (0.1) into plain folders and files (D3–D6, D8).
 * Reads only. What it does not know moves along and is named; a repository without old projects has an empty plan.
 */
final class MigrationPlanner {

	private static final String PROJECTS = "projects";
	private static final String DESCRIPTION = "description.md";
	private static final String META = "meta.json";
	private static final Set<String> OF_A_PROJECT = Set.of(DESCRIPTION, META, "issues", "tags", "status");
	private static final int TITLE_LENGTH = 60;

	private final Path root;
	private final OldFiles old;
	private final NewFiles now;
	private final PlanDraft draft;
	private final Function<String, LocalDate> dates;

	private MigrationPlanner(final Path root, final Function<String, LocalDate> dates) throws IOException {
		this.root = root;
		this.old = OldFiles.read(root);
		this.now = new NewFiles(root);
		this.draft = new PlanDraft(old, now);
		this.dates = dates;
	}

	/** @param dates the day a file came into the repository, by its path */
	static MigrationPlan plan(final Path root, final Function<String, LocalDate> dates) throws IOException {
		return new MigrationPlanner(root, dates).plan();
	}

	private MigrationPlan plan() throws IOException {
		final List<String> projects = old.foldersIn(PROJECTS).stream().filter(this::isOld).toList();
		if (projects.isEmpty()) {
			return draft.finish();
		}
		rootMeta();
		for (final String project : projects) {
			project(project);
		}
		old.below(PROJECTS).stream().filter(file -> !draft.isDone(file))
				.forEach(file -> draft.note("Not of the old Mizoine, left where it is: " + file));
		old.caches().stream().filter(cache -> !cache.startsWith(PROJECTS) || projects.contains(cache.split("/")[1]))
				.forEach(cache -> draft.deleteAside(cache, "made by the old Mizoine"));
		return draft.finish();
	}

	/** By what only the old Mizoine had: {@code projects/} may be a folder of today as well. */
	private boolean isOld(final String project) {
		return old.below(PROJECTS + "/" + project).stream().map(file -> file.split("/")[2]).anyMatch(OF_A_PROJECT::contains);
	}

	private void rootMeta() {
		if (Files.isRegularFile(root.resolve(META), LinkOption.NOFOLLOW_LINKS)) {
			final String kept = "mizoine-0.1-meta.json";
			draft.move(META, kept);
			draft.note("Kept under a new name, Mizoine 1.0 does not read it: " + kept);
		}
	}

	private void project(final String project) throws IOException {
		final String from = PROJECTS + "/" + project;
		folder(from, project, meta(from + "/" + META));
		for (final String number : old.foldersIn(from + "/issues")) {
			issue(from + "/issues/" + number, project, project + "-" + number);
		}
		unknown(from, project);
	}

	/** D3: the key and the title, so that a list of folders says what each issue is. */
	private void issue(final String from, final String project, final String key) throws IOException {
		final OldMeta meta = meta(from + "/" + META);
		final Optional<String> there = now.folderOf(project, key);
		final String to = project + "/" + (there.isPresent() ? there.get() : (key + " " + title(from, meta)).strip());
		folder(from, to, meta);
		for (final String comment : old.foldersIn(from + "/comments")) {
			comment(from + "/comments/" + comment, to);
		}
		for (final String attachment : old.foldersIn(from + "/attachments")) {
			new AttachmentPlan(old, now, draft, dates).plan(from + "/attachments/" + attachment, to,
					meta(from + "/attachments/" + attachment + "/meta/" + META));
		}
		unknown(from, to);
	}

	private String title(final String from, final OldMeta meta) throws IOException {
		final String description = from + "/" + DESCRIPTION;
		final Optional<String> heading = old.has(description) ? old.text(description).flatMap(NewText::heading) : Optional.empty();
		return FileNames.plain(meta.title().or(() -> heading).orElse("")).codePoints().limit(TITLE_LENGTH)
				.collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString()
				.replaceFirst("[. ]+$", "");
	}

	/** What a project and an issue have in common: a text, facts and tags. */
	private void folder(final String from, final String to, final OldMeta meta) throws IOException {
		draft.place(from, to + "/");
		if (old.has(from + "/" + DESCRIPTION)) {
			draft.moveText(from + "/" + DESCRIPTION, to + "/README.md", text -> NewText.description(text, meta));
		}
		tags(from, to);
		if (old.has(from + "/" + META)) {
			facts(to + "/" + MetaFile.NAME, meta);
			draft.delete(from + "/" + META, "now in " + MetaFile.NAME);
		}
	}

	/** D6, by f28's rule: only the facts missing there. */
	private void facts(final String path, final OldMeta meta) throws IOException {
		switch (MetaFile.added(now.text(path), meta.facts())) {
			case MetaFile.Merge.Changed changed -> draft.write(path, changed.text());
			case MetaFile.Merge.Broken broken -> draft.conflict("Cannot add to " + path + ": " + broken.reason());
			case MetaFile.Merge.Unchanged _ -> {
			}
		}
	}

	/** D4: a tag was an empty file named as the tag; a status is the value of {@code status:}, of which there is one. */
	private void tags(final String from, final String to) throws IOException {
		final Tags there = Tags.read(now.text(to + "/.tags").orElse(""));
		final List<String> tags = new ArrayList<>(there.list().stream().map(Tag::text).toList());
		tags.addAll(tagsIn(from + "/tags"));
		final List<String> status = tagsIn(from + "/status");
		if (status.size() == 1 && isTheStatus(status.getFirst(), there)) {
			tags.add("status:" + status.getFirst());
		} else {
			status.forEach(value -> draft.note("More than one status, now a plain tag: " + value + " in " + to + "/"));
			tags.addAll(status);
		}
		if (tags.size() == there.list().size()) {
			return;
		}
		try {
			draft.write(to + "/.tags", Tags.of(tags).format());
		} catch (final IllegalArgumentException e) {
			draft.conflict("Cannot write " + to + "/.tags: " + e.getMessage());
		}
	}

	/** Not beside another one, nor when it is a plain tag there: one of several, from a migration cut off. */
	private static boolean isTheStatus(final String value, final Tags there) {
		return there.list().stream().filter(tag -> tag.key().equals(Optional.of("status"))).findFirst()
				.map(Tag.of("status:" + value)::equals).orElseGet(() -> !there.list().contains(Tag.of(value)));
	}

	private List<String> tagsIn(final String folder) {
		final List<String> tags = new ArrayList<>();
		for (final String name : old.filesIn(folder)) {
			final String tag = name.replaceAll("[^\\p{L}\\p{N}_-]+", "-").replaceAll("^-+|-+$", "");
			if (tag.isEmpty()) {
				draft.note("Not usable as a tag, dropped: " + folder + "/" + name);
			} else {
				tags.add(tag);
			}
			draft.delete(folder + "/" + name, tag.isEmpty() ? "not usable as a tag" : "now in .tags");
		}
		return tags;
	}

	/** D5. */
	private void comment(final String from, final String to) throws IOException {
		final OldMeta meta = CommentTime.of(from.substring(from.lastIndexOf('/') + 1), meta(from + "/" + META));
		final boolean hasText = old.has(from + "/" + DESCRIPTION);
		if (hasText) {
			final String day = CommentTime.text(meta).orElseGet(() -> dates.apply(from + "/" + DESCRIPTION).toString());
			final String name = day + " comment.md";
			final String free = now.free(to, name);
			if (!free.equals(name)) {
				draft.note("Name taken, numbered: " + to + "/" + free);
			}
			draft.moveText(from + "/" + DESCRIPTION, to + "/" + free, text -> NewText.comment(text, meta));
			draft.place(from, to + "/" + free);
		} else {
			draft.dropped("Comment without a text", from, meta);
		}
		if (old.has(from + "/" + META)) {
			draft.delete(from + "/" + META, hasText ? "now in the comment" : "the comment has no text");
		}
	}

	private void unknown(final String from, final String to) {
		old.below(from).stream().filter(file -> !draft.isDone(file)).toList().forEach(file -> {
			final String place = to + file.substring(from.length());
			draft.moveAside(file, place);
			draft.note("Unknown file, moved along: " + place);
		});
	}

	/** One that cannot be read moves along, so that nothing is lost. */
	private OldMeta meta(final String path) throws IOException {
		if (!old.has(path)) {
			return OldMeta.NONE;
		}
		try {
			return OldMeta.parse(old.text(path).orElseThrow(() -> new IllegalArgumentException("not UTF-8 text")));
		} catch (final IllegalArgumentException e) {
			draft.unreadable(path, e.getMessage());
			return OldMeta.NONE;
		}
	}
}
