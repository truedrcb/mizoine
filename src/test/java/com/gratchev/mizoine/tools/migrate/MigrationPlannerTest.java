package com.gratchev.mizoine.tools.migrate;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** f29 step 1: what a migration would change (D3–D6, D8), without changing it. */
class MigrationPlannerTest {

	static final Path SAMPLE = Path.of("src/test/resources/migrate/test_repo1");
	private static final String ISSUE = "projects/P/issues/1/";

	private final Path dir;

	MigrationPlannerTest(@TempDir final Path dir) {
		this.dir = dir;
	}

	@Test
	void theSampleRepository() throws IOException {
		final MigrationPlan plan = plan(SAMPLE);
		assertThat(plan.isEmpty()).isFalse();
		assertThat(plan.conflicts()).isEmpty();
		assertThat(plan.steps(Step.Move.class).stream().map(move -> move.from() + " -> " + move.to())).containsExactlyInAnyOrder("""
				meta.json -> mizoine-0.1-meta.json
				projects/DEV/description.md -> DEV/README.md
				projects/DEV/issues/0/attachments/RsAuG1/file Mizoine-logo-transparent.png -> DEV/DEV-0 Mizoine Issue tracking system/2020-02-03 Mizoine-logo-transparent.png
				projects/DEV/issues/0/attachments/SphSp0/file icon-spring-boot.svg -> DEV/DEV-0 Mizoine Issue tracking system/2020-02-03 icon-spring-boot.svg
				projects/DEV/issues/0/attachments/hQzzR1/file bootstrap-stack.png -> DEV/DEV-0 Mizoine Issue tracking system/2020-02-03 bootstrap-stack.png
				projects/DEV/issues/0/description.md -> DEV/DEV-0 Mizoine Issue tracking system/README.md
				projects/DEV/issues/1/description.md -> DEV/DEV-1 Mizoine test issue title updated/README.md
				projects/DEV/issues/2/description.md -> DEV/DEV-2 Mizoine Markdown Syntax/README.md
				projects/DEV/issues/3/description.md -> DEV/DEV-3 Mizoine Frameworks documentation links/README.md
				projects/DEV/issues/4/description.md -> DEV/DEV-4 Mizoine Frameworks update/README.md
				projects/DEV/issues/5/comments/2019-04-29-085918Qimb__/description.md -> DEV/DEV-5 Mizoine Installation, Configuration, Build/2019-04-29 0859 comment.md
				projects/DEV/issues/5/description.md -> DEV/DEV-5 Mizoine Installation, Configuration, Build/README.md
				projects/DEV/issues/6/description.md -> DEV/DEV-6 Mizoine API/README.md
				projects/HOME/description.md -> HOME/README.md
				projects/HOME/issues/0/attachments/--_980/Screenshot-2017-12-1 spring io.png -> HOME/HOME-0 Different attachment types/2017-12-01 Screenshot-2017-12-1 spring io.png
				projects/HOME/issues/0/attachments/22gz0/12 _1_.webp -> HOME/HOME-0 Different attachment types/2023-08-10 12 _1_.webp
				projects/HOME/issues/0/attachments/AB-Def/icon-spring-boot.svg -> HOME/HOME-0 Different attachment types/2020-02-03 icon-spring-boot.svg
				projects/HOME/issues/0/attachments/Oo8PG_/file Invoice _ 251217.pdf -> HOME/HOME-0 Different attachment types/2020-02-03 Invoice _ 251217.pdf
				projects/HOME/issues/0/attachments/Oo8PG_/meta/description.md -> HOME/HOME-0 Different attachment types/2020-02-03 Invoice _ 251217.pdf.md
				projects/HOME/issues/0/comments/1d5ob/description.md -> HOME/HOME-0 Different attachment types/2021-05-12 1859 comment.md
				projects/HOME/issues/0/description.md -> HOME/HOME-0 Different attachment types/README.md
				projects/HOME/issues/1/comments/2017-12-22-141133zPWfz-/description.md -> HOME/HOME-1 Second issue/2017-12-22 1411 comment.md
				projects/HOME/issues/1/comments/2017-12-22-144944LMZfr0/description.md -> HOME/HOME-1 Second issue/2017-12-22 1449 comment.md
				projects/HOME/issues/1/description.md -> HOME/HOME-1 Second issue/README.md
				projects/HOME/issues/2/description.md -> HOME/HOME-2 Issue without comments and attachments/README.md
				projects/HOME/issues/4/comments/2018-03-14-142055NBnQi0/description.md -> HOME/HOME-4 Issue for comments test/2018-03-14 1420 comment.md
				projects/HOME/issues/4/comments/2018-06-07-104126R2yGB_/description.md -> HOME/HOME-4 Issue for comments test/2018-06-07 1041 comment.md
				projects/HOME/issues/4/description.md -> HOME/HOME-4 Issue for comments test/README.md
				projects/HOME/issues/5/attachments/FYjXq1/51WvCpQ1iJL._SL1200_.jpg -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 51WvCpQ1iJL._SL1200_.jpg
				projects/HOME/issues/5/attachments/JanXn1/51yuGM_3uiL._SL1200_.jpg -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 51yuGM_3uiL._SL1200_.jpg
				projects/HOME/issues/5/attachments/KYa_20/51Zlo9cwpSL._SL1200_.jpg -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 51Zlo9cwpSL._SL1200_.jpg
				projects/HOME/issues/5/attachments/Pb_QB1/s-l1600.jpg -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 s-l1600.jpg
				projects/HOME/issues/5/attachments/hVkiP_/MobileCinema-Q20_Datenblatt.pdf -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 MobileCinema-Q20_Datenblatt.pdf
				projects/HOME/issues/5/attachments/hVkiP_/meta/description.md -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 MobileCinema-Q20_Datenblatt.pdf.md
				projects/HOME/issues/5/attachments/lo3fi1/511q550EKOL._SL1200_.jpg -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 511q550EKOL._SL1200_.jpg
				projects/HOME/issues/5/attachments/qej42_/MobileCinema-Q20_Datasheet.pdf -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 MobileCinema-Q20_Datasheet.pdf
				projects/HOME/issues/5/attachments/qej42_/meta/description.md -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 MobileCinema-Q20_Datasheet.pdf.md
				projects/HOME/issues/5/attachments/zz5I7-/MobileCinema-Q20_manual_ml.pdf -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 MobileCinema-Q20_manual_ml.pdf
				projects/HOME/issues/5/attachments/zz5I7-/meta/description.md -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/2020-02-03 MobileCinema-Q20_manual_ml.pdf.md
				projects/HOME/issues/5/description.md -> HOME/HOME-5 Aiptek MobileCinema Q20 Pico/README.md
				""".split("\n"));
		final Map<String, String> texts = texts(plan);
		assertThat(texts).containsEntry("DEV/meta.yaml", """
				title: Development
				created: 2017-12-14T17:13:00
				icon: fas fa-flask
				badgeStyle: warning
				""").containsEntry("DEV/DEV-1 Mizoine test issue title updated/.tags", "status:finished\n")
				.containsEntry("HOME/.tags", "private\n")
				.containsEntry("HOME/HOME-1 Second issue/.tags", "second\nuntitled\n")
				.containsEntry("HOME/HOME-3 Issue without description, comments and attachments/meta.yaml", """
						title: "Issue without description, comments and attachments"
						created: 2017-12-07T10:05:56
						""")
				.containsEntry("DEV/DEV-0 Mizoine Issue tracking system/2020-02-03 bootstrap-stack.png.md", "# A PNG file\n")
				.containsEntry("projects/DEV/issues/6/description.md", "# Mizoine: API\n");
		assertThat(texts.get("projects/HOME/issues/0/description.md"))
				.contains("![Attachment image 1](2017-12-01%20Screenshot-2017-12-1%20spring%20io.png)")
				.contains("[This project, inline](../)").contains("[Yandex, linked by bottom ref][yandex]");
		assertThat(texts.get("projects/DEV/issues/2/description.md"))
				.contains("[DEV-1](../DEV-1%20Mizoine%20test%20issue%20title%20updated/)");
		assertThat(texts.get("projects/HOME/issues/1/comments/2017-12-22-141133zPWfz-/description.md"))
				.startsWith("*artem, 2017-12-22 14:11*\n\nMy first comment");
		assertThat(plan.notes()).contains("Link not resolved, left as it is: [i1RefA] in HOME/HOME-1 Second issue/2017-12-22 1449 comment.md",
				"Link not resolved, left as it is: /swagger-ui.html in DEV/README.md",
				"Kept under a new name, Mizoine 1.0 does not read it: mizoine-0.1-meta.json");
		assertThat(plan.steps(Step.Delete.class)).contains(
				new Step.Delete("projects/HOME/issues/5/attachments/Pb_QB1/meta/meta.json", "dropped: content type image/jpeg"),
				new Step.Delete("projects/DEV/issues/1/status/finished", "now in .tags"),
				new Step.Delete("projects/DEV/meta.json", "now in meta.yaml"));
	}

	@Test
	void everyFileOfTheSampleIsMovedOrDeleted() throws IOException {
		final MigrationPlan plan = plan(SAMPLE);
		final List<String> old;
		try (var files = Files.walk(SAMPLE)) {
			old = files.filter(Files::isRegularFile).map(file -> SAMPLE.relativize(file).toString()).toList();
		}
		assertThat(java.util.stream.Stream.concat(plan.steps(Step.Move.class).stream().map(Step.Move::from),
				plan.steps(Step.Delete.class).stream().map(Step.Delete::path))).containsExactlyInAnyOrderElementsOf(old);
	}

	@Test
	void aRepositoryOfTodayIsLeftAlone() throws IOException {
		file("meta.json", "{}");
		file("projects/shared/README.md", "# Shared");
		file("projects/notes.md", "");
		file(".mizoine/index", "");
		final MigrationPlan plan = plan(dir);
		assertThat(plan.isEmpty()).isTrue();
		assertThat(plan.notes()).isEmpty();
	}

	@Test
	void anEmptyFolderIsNothingToDo() throws IOException {
		assertThat(plan(dir).isEmpty()).isTrue();
	}

	@Test
	void whatIsBesideTheOldProjectsStaysAndIsNamed() throws IOException {
		file("projects/P/description.md", "# P");
		file("projects/other/a.txt", "");
		file("projects/b.txt", "");
		file("README.md", "");
		final MigrationPlan plan = plan(dir);
		assertThat(moves(plan)).containsExactly(Map.entry("projects/P/description.md", "P/README.md"));
		assertThat(plan.notes()).containsExactly("Not of the old Mizoine, left where it is: projects/b.txt",
				"Not of the old Mizoine, left where it is: projects/other/a.txt");
	}

	@Test
	void unknownFilesMoveAlongAndAreNamed() throws IOException {
		file("projects/P/meta.json", "{}");
		file("projects/P/x/a.txt", "");
		file(ISSUE + "description.md", "text");
		file(ISSUE + "b.txt", "");
		file(ISSUE + "attachments/a1/meta/odd.txt", "");
		file(ISSUE + "comments/loose.txt", "");
		final MigrationPlan plan = plan(dir);
		assertThat(moves(plan)).containsEntry("projects/P/x/a.txt", "P/x/a.txt").containsEntry(ISSUE + "b.txt", "P/P-1/b.txt")
				.containsEntry(ISSUE + "attachments/a1/meta/odd.txt", "P/P-1/attachments/a1/meta/odd.txt")
				.containsEntry(ISSUE + "comments/loose.txt", "P/P-1/comments/loose.txt").hasSize(5);
		assertThat(plan.notes()).contains("Unknown file, moved along: P/x/a.txt").hasSize(4);
	}

	@Test
	void aLongTitleIsCut() throws IOException {
		file(ISSUE + "meta.json", "{\"title\": \"%s\"}".formatted("a/b: " + "x".repeat(56) + " etc. yes"));
		assertThat(texts(plan(dir))).containsKey("P/P-1 a b " + "x".repeat(56) + "/meta.yaml");
		file(ISSUE + "meta.json", "{\"title\": \"..What now...\"}");
		assertThat(texts(plan(dir))).containsKey("P/P-1 What now/meta.yaml");
	}

	@Test
	void sameNamesAreNumberedAndNamed() throws IOException {
		file(ISSUE + "attachments/a1/pic.png", "1");
		file(ISSUE + "attachments/a2/Pic.png", "2");
		file(ISSUE + "comments/2019-04-29-085918a/description.md", "one");
		file(ISSUE + "comments/2019-04-29-085930b/description.md", "two");
		final MigrationPlan plan = plan(dir);
		assertThat(moves(plan)).containsEntry(ISSUE + "attachments/a2/Pic.png", "P/P-1/2020-02-03 Pic (2).png")
				.containsEntry(ISSUE + "comments/2019-04-29-085930b/description.md", "P/P-1/2019-04-29 0859 comment (2).md");
		assertThat(plan.notes()).containsExactlyInAnyOrder("Name taken, numbered: P/P-1/2019-04-29 0859 comment (2).md",
				"Name taken, numbered: P/P-1/2020-02-03 Pic (2).png");
	}

	@Test
	void previewsAndCopiesAreDroppedNothingElse() throws IOException {
		final String at = ISSUE + "attachments/a1/";
		file(at + "file a.pdf", "PDF");
		file(at + "meta/meta.json", "{\"fileName\": \"file a.pdf\", \"creator\": \"bob\", \"upload\": {\"originalFileName\": \"a.pdf\"}}");
		file(at + "meta/preview.jpg", "p");
		file(at + "meta/preview-1.jpg", "p");
		file(at + "meta/original.pdf", "PDF");
		file(at + "original.txt", "other");
		file(at + "preview.jpg", "p");
		file(at + "preview of a house.jpg", "p");
		file(at + ".mizoine/preview.jpg", "p");
		file(ISSUE + "attachments/a2/preview.jpg", "the attachment itself");
		file(".mizoine/lucene/1", "");
		final MigrationPlan plan = plan(dir);
		assertThat(plan.steps(Step.Delete.class)).containsExactlyInAnyOrder(
				new Step.Delete(at + "meta/meta.json", "dropped: creator bob"),
				new Step.Delete(at + "meta/preview.jpg", "preview"), new Step.Delete(at + "meta/preview-1.jpg", "preview"),
				new Step.Delete(at + "meta/original.pdf", "copy of file a.pdf"), new Step.Delete(at + "preview.jpg", "preview"),
				new Step.Delete(at + ".mizoine", "made by the old Mizoine"), new Step.Delete(".mizoine", "made by the old Mizoine"));
		assertThat(moves(plan)).containsOnly(Map.entry(at + "file a.pdf", "P/P-1/2020-02-03 a.pdf"),
				Map.entry(at + "original.txt", "P/P-1/2020-02-03 original.txt"),
				Map.entry(at + "preview of a house.jpg", "P/P-1/2020-02-03 preview of a house.jpg"),
				Map.entry(ISSUE + "attachments/a2/preview.jpg", "P/P-1/2020-02-03 preview.jpg"));
	}

	@Test
	void aPreviewIsNotTheAttachmentWhereMetaJsonDoesNotSay() throws IOException {
		file(ISSUE + "attachments/a1/preview.jpg", "p");
		file(ISSUE + "attachments/a1/z.pdf", "PDF");
		final MigrationPlan plan = plan(dir);
		assertThat(moves(plan)).containsExactly(Map.entry(ISSUE + "attachments/a1/z.pdf", "P/P-1/2020-02-03 z.pdf"));
		assertThat(texts(plan)).isEmpty();
		assertThat(plan.steps(Step.Delete.class)).containsExactly(new Step.Delete(ISSUE + "attachments/a1/preview.jpg", "preview"));
	}

	@Test
	void tagsAndStatus() throws IOException {
		file("projects/P/tags/in progress!", "");
		file("projects/P/tags/!", "");
		file("projects/P/status/done", "");
		file("projects/P/status/pinned", "");
		file("P/.tags", "mine, status:open\n");
		final MigrationPlan plan = plan(dir);
		assertThat(texts(plan)).containsEntry("P/.tags", "mine\nstatus:open\nin-progress\ndone\npinned\n");
		assertThat(plan.notes()).containsExactly("Not usable as a tag, dropped: projects/P/tags/!",
				"More than one status, now a plain tag: done in P/", "More than one status, now a plain tag: pinned in P/");
	}

	@Test
	void aStatusThereAlreadyIsNoSecondOne() throws IOException {
		file("projects/P/status/done", "");
		file("P/.tags", "status:done\n");
		final MigrationPlan plan = plan(dir);
		assertThat(texts(plan)).isEmpty();
		assertThat(plan.notes()).isEmpty();
	}

	@Test
	void moreTagsThanAFolderCanHaveAreAConflict() throws IOException {
		for (int i = 0; i <= 30; i++) {
			file("projects/P/tags/t" + i, "");
		}
		assertThat(plan(dir).conflicts()).containsExactly("Cannot write P/.tags: A folder can have at most 30 tags.");
	}

	@Test
	void factsAreAddedToThoseThere() throws IOException {
		file("projects/P/meta.json", "{\"title\": \"Old\", \"creator\": \"bob\"}");
		file("P/meta.yaml", "title: Mine\n");
		assertThat(texts(plan(dir))).containsEntry("P/meta.yaml", "title: Mine\nauthor: bob\n");
		file("P/meta.yaml", "title: Old\nauthor: bob\n");
		assertThat(texts(plan(dir))).isEmpty();
	}

	@Test
	void whatIsInTheWayIsAConflict() throws IOException {
		file("projects/P/description.md", "# Old");
		file("P/README.md", "# New");
		file("projects/P/meta.json", "{\"title\": \"T\"}");
		file("P/meta.yaml", "- a list\n");
		file("projects/Q/description.md", "# Q");
		file("Q", "a file");
		assertThat(plan(dir).conflicts()).containsExactlyInAnyOrder("Already there: P/README.md (for projects/P/description.md)",
				"Cannot add to P/meta.yaml: not keys and values", "Not a folder: Q (for projects/Q/description.md)");
	}

	@Test
	void aBrokenMetaJsonMovesAlong() throws IOException {
		file(ISSUE + "meta.json", "{");
		file(ISSUE + "description.md", "text");
		file(ISSUE + "attachments/a1/meta/meta.json", "[]");
		file(ISSUE + "comments/2019-04-29-085918a/description.md", "Hi");
		file(ISSUE + "comments/2019-04-29-085918a/meta.json", "{");
		final MigrationPlan plan = plan(dir);
		assertThat(moves(plan)).containsEntry(ISSUE + "meta.json", "P/P-1/meta.json")
				.containsEntry(ISSUE + "attachments/a1/meta/meta.json", "P/P-1/attachments/a1/meta/meta.json");
		assertThat(plan.notes()).anyMatch(note -> note.startsWith("Not readable: " + ISSUE + "meta.json (not JSON"));
		assertThat(plan.steps(Step.Delete.class)).isEmpty();
	}

	@Test
	void aTextThatIsNotUtf8MovesUnchanged() throws IOException {
		file(ISSUE + "description.md", "");
		Files.write(dir.resolve(ISSUE + "description.md"), "gr\u00fcn".getBytes(StandardCharsets.ISO_8859_1));
		file(ISSUE + "meta.json", "{\"title\": \"T\"}");
		final MigrationPlan plan = plan(dir);
		assertThat(texts(plan)).containsOnlyKeys("P/P-1 T/meta.yaml");
		assertThat(moves(plan)).containsEntry(ISSUE + "description.md", "P/P-1 T/README.md");
		assertThat(plan.notes()).containsExactly("Not UTF-8 text, moved unchanged: P/P-1 T/README.md");
	}

	@Test
	void metaWithoutItsFileIsNamed() throws IOException {
		file(ISSUE + "attachments/a1/meta/meta.json", "{\"title\": \"Gone\"}");
		file(ISSUE + "comments/c1/meta.json", "{\"title\": \"Empty\", \"creator\": \"bob\"}");
		file(ISSUE + "comments/2019-04-29-085918a/meta.json", "{\"creator\": \"bob\", \"sender\": \"carol\"}");
		file(ISSUE + "attachments/a2/meta/description.md", "a note");
		file(ISSUE + "attachments/a2/meta/meta.json", "{\"upload\": {\"originalFileName\": \"b.txt\"}}");
		final MigrationPlan plan = plan(dir);
		assertThat(plan.notes()).containsExactly("Comment without a text, dropped with its meta.json: " + ISSUE
				+ "comments/2019-04-29-085918a (creator bob, created 2019-04-29T08:59:18, sender carol)",
				"Comment without a text, dropped with its meta.json: " + ISSUE + "comments/c1 (title Empty, creator bob)",
				"Attachment without a file, dropped with its meta.json: " + ISSUE + "attachments/a1 (title Gone)");
		assertThat(plan.steps(Step.Delete.class)).contains(new Step.Delete(ISSUE + "comments/c1/meta.json", "the comment has no text"));
		assertThat(moves(plan)).containsExactly(Map.entry(ISSUE + "attachments/a2/meta/description.md", "P/P-1/2020-02-03 b.txt.md"));
	}

	@Test
	void aCommentWithoutATimeHasItsFilesDate() throws IOException {
		file(ISSUE + "comments/c1/description.md", "Hi");
		file(ISSUE + "comments/2019-99-99-999999x/description.md", "Ho");
		assertThat(moves(plan(dir))).containsOnly(Map.entry(ISSUE + "comments/c1/description.md", "P/P-1/2020-02-03 comment (2).md"),
				Map.entry(ISSUE + "comments/2019-99-99-999999x/description.md", "P/P-1/2020-02-03 comment.md"));
	}

	@Test
	void anAttachmentWithoutAUsableNameIsNamedAttachment() throws IOException {
		file(ISSUE + "attachments/a1/...", "x");
		assertThat(moves(plan(dir))).containsValue("P/P-1/2020-02-03 attachment");
	}

	/** A link is neither read nor replaced: it moves along as a file Mizoine does not know. */
	@Test
	void aLinkIsNoText() throws IOException {
		file("elsewhere.md", "secret");
		file(ISSUE + "meta.json", "{\"title\": \"T\"}");
		Files.createSymbolicLink(dir.resolve(ISSUE + "description.md"), dir.resolve("elsewhere.md"));
		final MigrationPlan plan = plan(dir);
		assertThat(texts(plan)).containsOnlyKeys("P/P-1 T/meta.yaml");
		assertThat(plan.notes()).containsExactly("Unknown file, moved along: P/P-1 T/description.md");
	}

	/** Cut off after some moves: the issue's folder is there, its title gone with its text. */
	@Test
	void goesOnWhereItWasCutOff() throws IOException {
		file("P/P-1 Heading/README.md", "# Heading");
		file("P/P-1 Heading/2020-02-03 a.png", "");
		file("P/P-1 Heading/2020-02-03 b.png.md", "# B\n");
		file("P/P-11 Other/README.md", "");
		file(ISSUE + "attachments/a1/meta/meta.json", "{}");
		file(ISSUE + "attachments/a2/b.png", "");
		file(ISSUE + "attachments/a2/meta/meta.json", "{\"title\": \"B\"}");
		final MigrationPlan plan = plan(dir);
		assertThat(moves(plan)).containsExactly(Map.entry(ISSUE + "attachments/a2/b.png", "P/P-1 Heading/2020-02-03 b.png"));
		assertThat(texts(plan)).isEmpty();
		assertThat(plan.notes()).isEmpty();
	}

	/** Links already rewritten: to a file there, to one still to move, to a folder still to make. */
	@Test
	void newLinksStayAfterBeingCutOff() throws IOException {
		file("P/P-1/2020-02-03 a.png", "");
		file(ISSUE + "description.md", "![a](2020-02-03%20a.png) ![b](2020-02-03%20b.png) [two](../P-2/)");
		file(ISSUE + "attachments/a2/b.png", "");
		file("projects/P/issues/2/description.md", "two");
		final MigrationPlan plan = plan(dir);
		assertThat(texts(plan)).isEmpty();
		assertThat(plan.notes()).isEmpty();
	}

	/** An attachment's own file goes after what is beside it, its meta.json last: a next run needs both to know the rest. */
	@Test
	void textsFirstThenOneAttachmentAfterTheOther() throws IOException {
		assertThat(plan(SAMPLE).steps()).element(0).isInstanceOf(Step.Write.class);
		final String at = ISSUE + "attachments/a1/";
		file(at + "file scan.pdf", "PDF");
		file(at + "a.txt", "beside it");
		file(at + "meta/description.md", "note");
		file(at + "meta/meta.json", "{\"fileName\": \"file scan.pdf\"}");
		file(at + "meta/preview.jpg", "p");
		file(at + "meta/unknown.txt", "u");
		file("projects/P/.mizoine/1", "");
		file(ISSUE + "attachments/a2/b.txt", "b");
		assertThat(plan(dir).steps().stream().map(step -> switch (step) {
			case Step.Write write -> write.path();
			case Step.Move move -> move.from();
			case Step.Delete delete -> delete.path();
		})).containsExactly(at + "meta/unknown.txt", "projects/P/.mizoine", at + "meta/description.md", at + "a.txt",
				at + "meta/preview.jpg", at + "file scan.pdf", at + "meta/meta.json", ISSUE + "attachments/a2/b.txt");
	}

	private void file(final String path, final String text) throws IOException {
		final Path file = dir.resolve(path);
		Files.createDirectories(file.getParent());
		Files.writeString(file, text);
	}

	private static MigrationPlan plan(final Path root) throws IOException {
		return MigrationPlanner.plan(root, _ -> LocalDate.of(2020, 2, 3));
	}

	private static Map<String, String> moves(final MigrationPlan plan) {
		return plan.steps(Step.Move.class).stream().collect(Collectors.toMap(Step.Move::from, Step.Move::to));
	}

	private static Map<String, String> texts(final MigrationPlan plan) {
		return plan.steps(Step.Write.class).stream().collect(Collectors.toMap(Step.Write::path, Step.Write::text));
	}
}
