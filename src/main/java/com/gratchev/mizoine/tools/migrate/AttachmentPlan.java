package com.gratchev.mizoine.tools.migrate;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.gratchev.mizoine.files.FileNames;

/** f29 (D5, D6): an attachment's folder becomes its file in the issue's folder, and a note beside it if it has one. */
record AttachmentPlan(OldFiles old, NewFiles now, PlanDraft draft, Function<String, LocalDate> dates) {

	private static final Pattern PREVIEW = Pattern.compile("(?i)preview(?:-[^ ]*)?\\.(?:jpe?g|png|svg)");
	private static final Pattern COPY = Pattern.compile("original(?:\\.[^.]*)?");
	/** As an attachment of an imported mail (f17 D7). */
	private static final int NAME_LENGTH = 80;

	void plan(final String from, final String to, final OldMeta meta) throws IOException {
		final Optional<String> main = main(from, meta);
		final String description = from + "/meta/description.md";
		if (main.isPresent() || old.has(description)) {
			final String day = meta.created().map(LocalDateTime::toLocalDate)
					.orElseGet(() -> dates.apply(main.map(name -> from + "/" + name).orElse(description))).toString();
			final String place = to + "/" + name(to, day, original(main, meta));
			if (old.has(description)) {
				draft.moveText(description, place + ".md", text -> NewText.note(text, meta));
			} else {
				newNote(place + ".md", meta);
			}
			if (main.isPresent()) {
				// the file last: the next run of a migration cut off knows by it what the others are
				others(from, to, main.get(), day);
				draft.move(from + "/" + main.get(), place);
				draft.place(from, place);
			}
		} else {
			draft.dropped("Attachment without a file", from, meta);
		}
		meta(from + "/meta/meta.json", meta);
	}

	/** The attachment's file: as {@code meta.json} says, else what is no preview. */
	private Optional<String> main(final String from, final OldMeta meta) {
		final List<String> files = old.filesIn(from);
		return meta.fileName().filter(files::contains)
				.or(() -> files.stream().filter(name -> !PREVIEW.matcher(name).matches()).findFirst())
				.or(() -> files.stream().findFirst());
	}

	private static String original(final Optional<String> main, final OldMeta meta) {
		return Stream.of(meta.originalName(), main, meta.fileName(), meta.title()).flatMap(Optional::stream)
				.map(FileNames::plain).filter(name -> !name.isEmpty()).findFirst().orElse("attachment");
	}

	private String name(final String to, final String day, final String original) throws IOException {
		final String name = day + " " + FileNames.cut(original, NAME_LENGTH);
		final String free = now.free(to, name);
		if (!free.equals(name)) {
			draft.note("Name taken, numbered: " + to + "/" + free);
		}
		return free;
	}

	/** A title of its own, kept as a note; there already, or in the description, after a migration cut off. */
	private void newNote(final String path, final OldMeta meta) throws IOException {
		final String text = NewText.note("", meta);
		if (text.isEmpty() || now.text(path).filter(there -> there.contains(meta.title().orElse(text))).isPresent()) {
			return;
		}
		draft.write(path, text);
		now.add(path, "a note").forEach(draft::conflict);
	}

	/** What is beside the file: previews and copies go (D6), other files are attachments as well. */
	private void others(final String from, final String to, final String main, final String day) throws IOException {
		final String file = from + "/" + main;
		for (final String folder : List.of(from, from + "/meta")) {
			for (final String name : old.filesIn(folder)) {
				final String path = folder + "/" + name;
				if (path.equals(file) || draft.isDone(path)) {
					continue;
				}
				if (PREVIEW.matcher(name).matches()) {
					draft.delete(path, "preview");
				} else if (COPY.matcher(name).matches() && old.isCopy(path, file)) {
					draft.delete(path, "copy of " + main);
				} else if (folder.equals(from)) {
					draft.move(path, to + "/" + name(to, day, FileNames.plain(name)));
				}
			}
		}
	}

	private void meta(final String path, final OldMeta meta) {
		if (!old.has(path)) {
			return;
		}
		final String dropped = Stream.of(meta.creator().map("creator "::concat), meta.contentType().map("content type "::concat))
				.flatMap(Optional::stream).collect(Collectors.joining(", "));
		draft.delete(path, dropped.isEmpty() ? "nothing left in it" : "dropped: " + dropped);
	}
}
