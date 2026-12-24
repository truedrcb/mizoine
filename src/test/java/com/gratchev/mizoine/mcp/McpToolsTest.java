package com.gratchev.mizoine.mcp;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.gratchev.mizoine.repositories.RepositoryFileParser;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryRegistry;
import com.gratchev.mizoine.repositories.RepositoryWriter;
import com.gratchev.mizoine.uploads.UploadLinkService;
import com.gratchev.mizoine.uploads.UploadLinks;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.jackson3.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import tools.jackson.databind.json.JsonMapper;

/**
 * Step 33: what each MCP tool answers in every case, with the real {@link RepositoryFiles} on a temporary folder
 * (no server: {@code McpEndpointTest} covers the protocol). The texts tell the agent what happened and what to do.
 */
class McpToolsTest {

	private static final long LIMIT = 10;
	private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
	private static final byte[] PDF = {'%', 'P', 'D', 'F', '-', '1', '.', '7', (byte) 0xe2};

	private final Path base;
	private final List<SyncToolSpecification> withoutPublicUrl;
	private final List<SyncToolSpecification> tools;

	McpToolsTest(@TempDir final Path base) throws IOException {
		this.base = base;
		Files.createDirectories(base.resolve("tree/inbox/full"));
		Files.writeString(base.resolve("tree/inbox/full/kept.md"), "x");
		Files.writeString(base.resolve("tree/inbox/note.md"), "old");
		Files.write(base.resolve("tree/inbox/binary.bin"), new byte[] {(byte) 0xff, (byte) 0xfe});
		Files.write(base.resolve("tree/inbox/photo.png"), PNG);
		Files.write(base.resolve("tree/inbox/doc.pdf"), PDF);
		Files.createDirectories(base.resolve("tree/knowledge"));
		Files.createDirectories(base.resolve("tree/private"));
		Files.writeString(base.resolve("tree.yaml"), "path: tree\naccess:\n  agent: [inbox, knowledge]\n");
		final RepositoryFiles files = new RepositoryFiles(
				new RepositoryRegistry(base, new RepositoryFileParser(), user -> true, null), new RepositoryWriter());
		this.tools = tools(files, Optional.of("https://mizoine.example.org/"));
		this.withoutPublicUrl = tools(files, Optional.empty());
	}

	private static List<SyncToolSpecification> tools(final RepositoryFiles files, final Optional<String> publicUrl) {
		return new McpTools(files, LIMIT, new JacksonMcpJsonMapper(JsonMapper.builder().build()), Optional.empty(),
				new UploadLinkService(files, new UploadLinks(Clock.systemUTC()), publicUrl, LIMIT)).all();
	}

	private CallToolResult call(final String tool, final Map<String, Object> arguments) {
		return call(tools, tool, arguments);
	}

	private static CallToolResult call(final List<SyncToolSpecification> tools, final String tool,
			final Map<String, Object> arguments) {
		return tools.stream().filter(spec -> spec.tool().name().equals(tool)).findFirst().orElseThrow()
				.callHandler().apply(McpTransportContext.create(Map.of(McpTools.USER, "agent")), TestMcp.request(tool, arguments));
	}

	private String call(final String tool, final String path) {
		return TestMcp.text(call(tool, Map.of("repository", "tree", "path", path)));
	}

	private String write(final String path, final String content) {
		return TestMcp.text(call("write_file", Map.of("repository", "tree", "path", path, "content", content)));
	}

	// tags (step 64)

	private String setTags(final String path, final Object tags) {
		return TestMcp.text(call("set_tags", Map.of("repository", "tree", "path", path, "tags", tags)));
	}

	@Test
	void setTagsAndSeeThemInTheListing() throws IOException {
		assertThat(setTags("inbox/", List.of("project", "status:open"))).startsWith(
				"Tags of tree/inbox/: project, status:open (version ").doesNotContain("\"");
		assertThat(Files.readString(base.resolve("tree/inbox/.tags"))).isEqualTo("project\nstatus:open\n");

		assertThat(call("list_folder", "inbox/")).contains("\"tags\":[\"project\",\"status:open\"]");
		assertThat(call("list_folder", "/")).contains("\"folderTags\":{\"inbox\":[\"project\",\"status:open\"]}");
		assertThat(setTags("inbox/", List.of())).isEqualTo("Tags of tree/inbox/: none");
	}

	/** f30 step 2 (D6). */
	@Test
	void theListingHintsAtFoldersWithNothingInThem() {
		assertThat(call("list_folder", "/")).containsPattern("\"knowledge\":\\{[^}]*\"bare\":true")
				.doesNotContainPattern("\"inbox\":\\{[^}]*\"bare\"");
		assertThat(tools.stream().map(spec -> spec.tool()).filter(tool -> tool.name().equals("list_folder")).findFirst()
				.orElseThrow().description()).contains("bare");
	}

	@Test
	void setTagsExplainsWhyNot() {
		assertThat(setTags("inbox/", List.of("two words"))).isEqualTo(
				"error: Not a tag: \"two words\" (letters, digits, -, _, / and one : only).");
		assertThat(setTags("inbox/", "project")).isEqualTo("error: Not a list of texts: tags");
		assertThat(setTags("inbox/note.md", List.of("a"))).isEqualTo(
				"error: Tags are for folders: a folder's path ends with '/'.");
		assertThat(setTags("private/", List.of("a"))).isEqualTo("error: Not found: tree/private/");
		assertThat(TestMcp.text(call("set_tags", Map.of("repository", "tree", "path", "inbox/", "tags", List.of("a"),
				"if_match", "\"0-0\"")))).isEqualTo("error: Not changed: the tags of tree/inbox/ were changed since that "
						+ "version. Read them again first (list_folder).");
	}

	// write_file

	@Test
	void writeCreatesAndReplacesAndNamesTheVersion() throws IOException {
		assertThat(write("inbox/new.md", "a")).startsWith("Created tree/inbox/new.md, version ").doesNotContain("\"");
		assertThat(write("inbox/note.md", "new")).startsWith("Replaced tree/inbox/note.md, version ")
				.doesNotContain("\"");
		assertThat(Files.readString(base.resolve("tree/inbox/note.md"), StandardCharsets.UTF_8)).isEqualTo("new");
	}

	@Test
	void writeExplainsWhyNot() {
		assertThat(write("inbox/missing/x.md", "a")).isEqualTo("error: Not written: the folder of tree/inbox/missing/x.md "
				+ "does not exist. Create it with create_folder first.");
		assertThat(write("inbox/full", "a")).isEqualTo("error: Not written: tree/inbox/full is a folder.");
		assertThat(write("inbox/big.md", "x".repeat((int) LIMIT + 1))).isEqualTo("error: Not written: larger than 10 bytes.");
		assertThat(write("elsewhere.md", "a")).isEqualTo("error: Not found: tree/elsewhere.md");
	}

	// create_folder

	@Test
	void createFolderOnceAndAgain() {
		assertThat(call("create_folder", "inbox/topic/")).isEqualTo("Created folder tree/inbox/topic/");
		assertThat(call("create_folder", "inbox/topic/")).isEqualTo("Folder exists: tree/inbox/topic/");
	}

	@Test
	void createFolderExplainsWhyNot() {
		assertThat(call("create_folder", "inbox/a/b/")).isEqualTo("error: Not created: the parent folder of tree/inbox/a/b/ "
				+ "does not exist.");
		assertThat(call("create_folder", "inbox/note.md/")).isEqualTo("error: Not created: a file is at tree/inbox/note.md/");
		assertThat(call("create_folder", "other/")).isEqualTo("error: Not found: tree/other/");
		// step 70 (D81): a folder may not have the name of the tags file
		assertThat(call("create_folder", "inbox/.tags/")).isEqualTo("error: Not found: tree/inbox/.tags/");
		assertThat(base.resolve("tree/inbox/.tags")).doesNotExist();
	}

	// delete

	@Test
	void deleteExplainsWhyNot() {
		assertThat(call("delete", "inbox/full/")).isEqualTo("error: Not deleted: folder tree/inbox/full/ is not empty.");
		assertThat(call("delete", "inbox/")).isEqualTo("error: Not deleted: tree/inbox/ is one of your granted folders.");
		assertThat(call("delete", "inbox/missing.md")).isEqualTo("error: Not found: tree/inbox/missing.md");
		assertThat(call("delete", "inbox/note.md")).isEqualTo("Deleted tree/inbox/note.md");
	}

	// read_file, list_folder, arguments

	// step 77 (D82, D87): upload links, for files the person has (a photo in the chat): the bytes never pass the chat

	@Test
	void anUploadLinkIsMadeWhereTheAgentMayWrite() {
		final String answer = call("create_upload_link", "inbox/");

		assertThat(answer).matches("(?s)Upload link for tree/inbox/, valid for 15 minutes and up to 10 files: "
				+ "https://mizoine\\.example\\.org/\\.upload/[A-Za-z0-9_-]{43}/\n.*");
		assertThat(answer).contains("Give it to the person: they open it (e.g. on their phone) and choose the photos or files.")
				.contains("list_folder");
		assertThat(TestMcp.text(call("create_upload_link", Map.of("repository", "tree", "path", "inbox/",
				"name", "receipt.jpg")))).contains("for one file, receipt.jpg:");
	}

	@Test
	void atMostTwentyOpenUploadLinks() {
		for (int i = 0; i < UploadLinks.MAX_OPEN_PER_USER; i++) {
			assertThat(call("create_upload_link", "inbox/")).startsWith("Upload link for");
		}
		assertThat(call("create_upload_link", "inbox/")).isEqualTo("error: Too many open upload links (20): wait until "
				+ "some expire.");
	}

	@Test
	void noUploadLinkWhereTheAgentMayNotWriteOrWithoutAPublicAddress() {
		assertThat(call("create_upload_link", "private/")).isEqualTo("error: Not found: tree/private/");
		assertThat(call("create_upload_link", "inbox/note.md")).isEqualTo("error: Upload links are for folders: a "
				+ "folder's path ends with '/'.");
		assertThat(TestMcp.text(call("create_upload_link", Map.of("repository", "tree", "path", "inbox/", "name", ".env"))))
				.isEqualTo("error: Not a file name: .env");
		assertThat(TestMcp.text(call(withoutPublicUrl, "create_upload_link", Map.of("repository", "tree", "path", "inbox/"))))
				.isEqualTo("error: This Mizoine has no public address set, so it cannot make upload links.");
	}

	// step 74 (D80): binary files the standard MCP way: pictures as images, others as base64 resources

	@Test
	void aPictureIsReadAsAnImage() {
		final CallToolResult result = call("read_file", Map.of("repository", "tree", "path", "inbox/photo.png"));

		assertThat(result.isError()).isFalse();
		assertThat(TestMcp.text(result)).startsWith("tree/inbox/photo.png: image/png, 8 bytes, version ");
		final McpSchema.ImageContent image = (McpSchema.ImageContent) result.content().get(1);
		assertThat(image.mimeType()).isEqualTo("image/png");
		assertThat(Base64.getDecoder().decode(image.data())).isEqualTo(PNG);
		assertThat(structured(result)).containsEntry("mimeType", "image/png").containsEntry("size", 8)
				.containsKey("version");
	}

	/** Only the picture types models take as images; any other picture would make the client refuse the answer. */
	@Test
	void onlyCommonPictureTypesAreImages() throws IOException {
		for (final String name : new String[] {"a.jpg", "a.jpeg", "a.gif", "a.webp"}) {
			Files.write(base.resolve("tree/inbox/" + name), PNG);
			assertThat(call("read_file", Map.of("repository", "tree", "path", "inbox/" + name)).content().get(1))
					.as(name).isInstanceOf(McpSchema.ImageContent.class);
		}
		for (final String name : new String[] {"a.bmp", "a.tiff", "a.ico"}) {
			Files.write(base.resolve("tree/inbox/" + name), PNG);
			assertThat(call("read_file", Map.of("repository", "tree", "path", "inbox/" + name)).content().get(1))
					.as(name).isInstanceOf(McpSchema.EmbeddedResource.class);
		}
	}

	@Test
	void otherFilesAreReadAsBase64Resources() {
		for (final String[] file : new String[][] {{"inbox/doc.pdf", "application/pdf"},
			{"inbox/binary.bin", "application/octet-stream"}}) {
			final CallToolResult result = call("read_file", Map.of("repository", "tree", "path", file[0]));

			final McpSchema.BlobResourceContents blob = (McpSchema.BlobResourceContents)
					((McpSchema.EmbeddedResource) result.content().get(1)).resource();
			assertThat(blob.uri()).isEqualTo("/tree/" + file[0]);
			assertThat(blob.mimeType()).isEqualTo(file[1]);
		}
		final CallToolResult pdf = call("read_file", Map.of("repository", "tree", "path", "inbox/doc.pdf"));
		assertThat(Base64.getDecoder().decode(((McpSchema.BlobResourceContents)
				((McpSchema.EmbeddedResource) pdf.content().get(1)).resource()).blob())).isEqualTo(PDF);
	}

	@Test
	void largerThanTenMegabytesIsNotReadThroughMcp() throws IOException {
		Files.write(base.resolve("tree/inbox/big.png"), new byte[McpTools.MAX_BINARY_BYTES + 1]);

		assertThat(call("read_file", "inbox/big.png")).isEqualTo("error: Not read: tree/inbox/big.png has "
				+ (McpTools.MAX_BINARY_BYTES + 1) + " bytes, more than 10 MB through MCP. Download it over HTTP: "
				+ "/tree/inbox/big.png");
	}

	@Test
	void uploadedBytesArriveExactly() throws IOException {
		final byte[] bytes = {0, 1, (byte) 0x89, (byte) 0xff, '\r', '\n'};
		assertThat(upload("knowledge/scan.png", Base64.getEncoder().encodeToString(bytes), null))
				.startsWith("Created tree/knowledge/scan.png, version ");
		assertThat(Files.readAllBytes(base.resolve("tree/knowledge/scan.png"))).isEqualTo(bytes);

		final CallToolResult read = call("read_file", Map.of("repository", "tree", "path", "knowledge/scan.png"));
		assertThat(Base64.getDecoder().decode(((McpSchema.ImageContent) read.content().get(1)).data())).isEqualTo(bytes);
		// replaced only from the version it has
		final String version = (String) structured(read).get("version");
		assertThat(upload("knowledge/scan.png", "AA==", "\"old\"")).startsWith("error: Not written");
		assertThat(upload("knowledge/scan.png", "AA==", version)).startsWith("Replaced tree/knowledge/scan.png");
	}

	@Test
	void anUploadIsCheckedBeforeAnythingIsWritten() {
		assertThat(upload("knowledge/bad.png", "not base64!", null)).isEqualTo("error: Not written: content is no "
				+ "base64 (RFC 4648, no line breaks).");
		final String tooLarge = Base64.getEncoder().encodeToString(new byte[McpTools.MAX_BINARY_BYTES + 1]);
		assertThat(upload("knowledge/big.png", tooLarge, null)).isEqualTo("error: Not written: more than 10 MB through MCP. "
				+ "Upload it over HTTP (PUT on the file's URL).");
		assertThat(base.resolve("tree/knowledge/bad.png")).doesNotExist();
		assertThat(base.resolve("tree/knowledge/big.png")).doesNotExist();
		// only in the agent's folders
		assertThat(upload("private/x.png", "AA==", null)).isEqualTo("error: Not found: tree/private/x.png");
	}

	@Test
	void theUploadToolDeclaresItsContentAsBase64() {
		final McpSchema.Tool tool = tools.stream().map(spec -> spec.tool()).filter(t -> t.name().equals("upload_file"))
				.findFirst().orElseThrow();
		assertThat(tool.inputSchema().toString()).contains("contentEncoding=base64");
		assertThat(tools.stream().map(spec -> spec.tool()).filter(t -> t.name().equals("write_file")).findFirst()
				.orElseThrow().description()).contains("upload_file");
	}

	private String upload(final String path, final String content, final String ifMatch) {
		final Map<String, Object> arguments = new HashMap<>(Map.of("repository", "tree", "path", path,
				"content", content));
		if (ifMatch != null) {
			arguments.put("if_match", ifMatch);
		}
		return TestMcp.text(call("upload_file", arguments));
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> structured(final CallToolResult result) {
		return (Map<String, Object>) result.structuredContent();
	}

	@Test
	void folderTheAgentMayNotSeeIsNotFound() {
		assertThat(call("list_folder", "secret/")).isEqualTo("error: Not found: tree/secret/");
		assertThat(call("list_folder", "inbox/")).contains("\"folders\":[\"full\"]");
	}

	@Test
	void missingArgumentIsSaid() {
		assertThat(TestMcp.text(call("read_file", Map.of("repository", "tree")))).isEqualTo("error: Missing argument: path");
		assertThat(TestMcp.text(call("read_file", Map.of("repository", "tree", "path", 42)))).isEqualTo("error: Missing argument: path");
	}

	@Test
	void aVersionThatIsNoTextIsSaid() {
		assertThat(TestMcp.text(call("write_file", Map.of("repository", "tree", "path", "inbox/n.md", "content", "x",
				"if_match", 42)))).isEqualTo("error: Not a text: if_match");
		assertThat(TestMcp.text(call("move", Map.of("repository", "tree", "from", "inbox/n.md", "to", "inbox/m.md",
				"if_match", 42)))).isEqualTo("error: Not a text: if_match");
	}

	// step 42: read_file gives the version, so the agent can write back safely

	@SuppressWarnings("unchecked")
	private static String version(final CallToolResult result) {
		return (String) ((Map<String, Object>) result.structuredContent()).get("version");
	}

	@Test
	void readGivesTextAndVersion() {
		final CallToolResult read = call("read_file", Map.of("repository", "tree", "path", "inbox/note.md"));

		assertThat(TestMcp.text(read)).isEqualTo("old");
		assertThat(((Map<?, ?>) read.structuredContent()).get("text")).isEqualTo("old");
		assertThat(version(read)).matches("[0-9a-f]+-[0-9a-f]+");
	}

	/**
	 * f02 step 42, reported 2026-12-21: the version a write answers with is the one the next write passes, as the
	 * agent reads it in the answer, again and again; the quoted form of before still fits too.
	 */
	@Test
	void theVersionFromAWriteProtectsTheNextWrite() throws IOException {
		String answer = write("inbox/note.md", "first");
		for (int i = 0; i < 3; i++) {
			final String version = answer.substring(answer.lastIndexOf("version ") + "version ".length());
			answer = TestMcp.text(call("write_file", Map.of("repository", "tree", "path", "inbox/note.md",
					"content", "edit " + i, "if_match", version)));
			assertThat(answer).startsWith("Replaced tree/inbox/note.md, version ");
		}
		final String version = answer.substring(answer.lastIndexOf("version ") + "version ".length());
		assertThat(TestMcp.text(call("write_file", Map.of("repository", "tree", "path", "inbox/note.md",
				"content", "quoted", "if_match", "\"" + version + "\"")))).startsWith("Replaced");

		Files.writeString(base.resolve("tree/inbox/note.md"), "theirs, longer");
		assertThat(TestMcp.text(call("write_file", Map.of("repository", "tree", "path", "inbox/note.md",
				"content", "lost", "if_match", version)))).startsWith("error: Not written: tree/inbox/note.md was changed");
	}

	@Test
	void theVersionOfTagsProtectsTheNextChange() {
		final String answer = setTags("inbox/", List.of("project"));
		final String version = answer.substring(answer.lastIndexOf("version ") + "version ".length(), answer.length() - 1);

		assertThat(TestMcp.text(call("set_tags", Map.of("repository", "tree", "path", "inbox/", "tags",
				List.of("project", "done"), "if_match", version)))).startsWith("Tags of tree/inbox/: project, done");
	}

	@Test
	void theVersionFromReadProtectsTheWriteBack() throws IOException {
		final String version = version(call("read_file", Map.of("repository", "tree", "path", "inbox/note.md")));

		assertThat(TestMcp.text(call("write_file", Map.of("repository", "tree", "path", "inbox/note.md", "content", "mine",
				"if_match", version)))).startsWith("Replaced");

		// someone else changes it in between: the same version no longer fits
		Files.writeString(base.resolve("tree/inbox/note.md"), "theirs, longer");
		assertThat(TestMcp.text(call("write_file", Map.of("repository", "tree", "path", "inbox/note.md", "content", "lost",
				"if_match", version)))).startsWith("error: Not written: tree/inbox/note.md was changed");
		assertThat(Files.readString(base.resolve("tree/inbox/note.md"))).isEqualTo("theirs, longer");
	}

	@Test
	void writeTellsTheAgentToPassTheVersionFromRead() {
		assertThat(tools.stream().filter(spec -> spec.tool().name().equals("write_file")).findFirst().orElseThrow()
				.tool().description()).contains("version from read_file");
	}

	// step 41: move and rename

	private String move(final String from, final String to) {
		return TestMcp.text(call("move", Map.of("repository", "tree", "from", from, "to", to)));
	}

	@Test
	void moveBetweenGrantedFoldersAndRename() throws IOException {
		assertThat(move("inbox/note.md", "knowledge/note.md")).isEqualTo("Moved tree/inbox/note.md to tree/knowledge/note.md");
		assertThat(Files.readString(base.resolve("tree/knowledge/note.md"))).isEqualTo("old");
		assertThat(move("knowledge/note.md", "knowledge/renamed.md")).startsWith("Moved");
		assertThat(move("inbox/full/", "knowledge/full/")).startsWith("Moved");
		assertThat(base.resolve("tree/knowledge/full/kept.md")).exists();
	}

	@Test
	void moveExplainsWhyNot() throws IOException {
		Files.writeString(base.resolve("tree/knowledge/taken.md"), "x");

		assertThat(move("inbox/note.md", "knowledge/taken.md")).isEqualTo("error: Not moved: tree/knowledge/taken.md exists. "
				+ "Choose another name, or delete it first.");
		assertThat(move("inbox/note.md", "knowledge/none/x.md")).isEqualTo("error: Not moved: the folder of "
				+ "tree/knowledge/none/x.md does not exist. Create it with create_folder first.");
		assertThat(move("inbox/full/", "inbox/full/deeper/")).isEqualTo("error: Not moved: a folder cannot move into itself.");
		assertThat(move("inbox/", "knowledge/inbox/")).isEqualTo("error: Not moved: tree/inbox/ is one of your granted folders.");
		assertThat(TestMcp.text(call("move", Map.of("repository", "tree", "from", "inbox/note.md", "to", "knowledge/x.md",
				"if_match", "\"outdated\"")))).isEqualTo("error: Not moved: tree/inbox/note.md was changed since that version. "
				+ "Read it again first.");
		assertThat(base.resolve("tree/inbox/note.md")).exists();
	}

	@Test
	void nothingMovesOutOfOrIntoFoldersTheAgentMayNotWrite() throws IOException {
		Files.writeString(base.resolve("tree/private/secret.md"), "s");

		assertThat(move("inbox/note.md", "private/note.md")).isEqualTo("error: Not found: tree/inbox/note.md");
		assertThat(move("private/secret.md", "inbox/secret.md")).isEqualTo("error: Not found: tree/private/secret.md");
		assertThat(move("inbox/note.md", "inbox/.hidden.md")).isEqualTo("error: Not found: tree/inbox/note.md");
		assertThat(base.resolve("tree/inbox/note.md")).exists();
		assertThat(base.resolve("tree/private/secret.md")).exists();
	}
}
