package com.gratchev.mizoine.tools.migrate;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.stream.Stream;

/** f29: a plan being made. Links are rewritten last, when every new place is known. */
final class PlanDraft {

	private final OldFiles old;
	private final NewFiles now;
	private final List<Step> writes = new ArrayList<>();
	/** What says nothing about the rest: done before {@link #changes}, while the old projects can still be recognized. */
	private final List<Step> aside = new ArrayList<>();
	private final List<Step> changes = new ArrayList<>();
	private final List<String> notes = new ArrayList<>();
	private final List<String> conflicts = new ArrayList<>();
	private final List<Text> texts = new ArrayList<>();
	private final Map<String, String> places = new HashMap<>();
	/** The old files the plan says something about. */
	private final Set<String> done = new HashSet<>();

	private final Set<String> unreadable = new HashSet<>();

	/** @param before the text there; {@code after} with its heading, author …, but the old links */
	private record Text(String from, String to, String before, String after) {
	}

	PlanDraft(final OldFiles old, final NewFiles now) {
		this.old = old;
		this.now = now;
	}

	void move(final String from, final String to) {
		move(from, to, changes);
	}

	/** Moves a file nothing else depends on. */
	void moveAside(final String from, final String to) {
		move(from, to, aside);
	}

	private void move(final String from, final String to, final List<Step> steps) {
		done.add(from);
		places.put(from, to);
		steps.add(new Step.Move(from, to));
		conflicts.addAll(now.add(to, from));
	}

	/** Moves a Markdown text, changed by {@code change}; one that is not UTF-8 as it is. */
	void moveText(final String from, final String to, final UnaryOperator<String> change) throws IOException {
		move(from, to);
		old.text(from).ifPresentOrElse(text -> texts.add(new Text(from, to, text, change.apply(text))),
				() -> note("Not UTF-8 text, moved unchanged: " + to));
	}

	/** Writes a new file, or a new text of one there; none for the text it has. */
	void write(final String path, final String text) throws IOException {
		if (!now.text(path).equals(Optional.of(text))) {
			writes.add(new Step.Write(path, text));
		}
	}

	/** One that could not be read is not dropped. */
	void delete(final String path, final String reason) {
		if (!unreadable.contains(path)) {
			done.add(path);
			changes.add(new Step.Delete(path, reason));
		}
	}

	/** Deletes a folder nothing else depends on. */
	void deleteAside(final String path, final String reason) {
		aside.add(new Step.Delete(path, reason));
	}

	void unreadable(final String path, final String reason) {
		unreadable.add(path);
		note("Not readable: " + path + " (" + reason + ")");
	}

	/** Links to the old path lead to the new one; a folder ends with {@code /}. */
	void place(final String from, final String to) {
		places.put(from, to);
	}

	void note(final String note) {
		notes.add(note);
	}

	/** Names what is lost with a {@code meta.json} about nothing. */
	void dropped(final String what, final String from, final OldMeta meta) {
		final String known = meta.known();
		if (!known.isEmpty()) {
			note(what + ", dropped with its meta.json: " + from + " (" + known + ")");
		}
	}

	void conflict(final String conflict) {
		conflicts.add(conflict);
	}

	boolean isDone(final String path) {
		return done.contains(path);
	}

	MigrationPlan finish() {
		final LinkRewriter links = new LinkRewriter(new OldPlaces(places, now::has));
		for (final Text text : texts) {
			final LinkRewriter.Rewritten rewritten = links.rewrite(text.after(), text.from(), text.to());
			rewritten.unresolved().forEach(link -> note("Link not resolved, left as it is: " + link + " in " + text.to()));
			if (!rewritten.text().equals(text.before())) {
				writes.add(new Step.Write(text.from(), rewritten.text()));
			}
		}
		return new MigrationPlan(Stream.of(writes, aside, changes).flatMap(List::stream).toList(), List.copyOf(notes),
				List.copyOf(conflicts));
	}
}
