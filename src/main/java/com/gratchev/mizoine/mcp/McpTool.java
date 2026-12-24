package com.gratchev.mizoine.mcp;

import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.stream.Collectors;

import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.search.IndexInfo;
import com.gratchev.mizoine.search.NotSearchableException;

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;

/** What all MCP tools share: how one is declared and called, how it reads its arguments, how it says what went wrong. */
final class McpTool {

	/** The logged-in user, put into the transport context by {@link McpConfig}. */
	static final String USER = "user";

	static final String REPOSITORY = "repository";
	static final String PATH = "path";
	static final String FROM = "from";
	static final String TAGS = "tags";
	static final ToolArgument IN_REPOSITORY = ToolArgument.text(REPOSITORY, "Repository name, from list_repositories");

	private McpTool() {
	}

	/**
	 * A tool whose errors (not found, misconfigured, no index, an argument that is wrong) become tool errors.
	 *
	 * @param call what it does, for this user with these arguments
	 */
	static SyncToolSpecification of(final String name, final String description, final List<ToolArgument> arguments,
			final BiFunction<String, Map<String, Object>, CallToolResult> call) {
		return SyncToolSpecification.builder()
				.tool(McpSchema.Tool.builder(name, ToolArgument.schema(arguments)).description(description).build())
				.callHandler((final McpTransportContext context, final CallToolRequest request) -> answer(call,
						(String) context.get(USER), request.arguments() == null ? Map.of() : request.arguments()))
				.build();
	}

	private static CallToolResult answer(final BiFunction<String, Map<String, Object>, CallToolResult> call,
			final String user, final Map<String, Object> arguments) {
		try {
			return call.apply(user, arguments);
		} catch (final RepositoryFiles.NotVisibleException e) {
			// the path as the agent wrote it, as in the tools' own "Not found"
			return error("Not found: " + where(arguments));
		} catch (final NotSearchableException e) {
			return error("Not searched: no search index yet for "
					+ e.indexes().stream().map(IndexInfo::repository).collect(Collectors.joining(", "))
					+ ". A person with access to the whole repository can build it.");
		} catch (final RepositoryFiles.MisconfiguredException | IllegalArgumentException e) {
			return error(e.getMessage());
		}
	}

	/** A text argument; missing or not text is the agent's error, said in the tool's answer. */
	static String text(final Map<String, Object> arguments, final String name) {
		if (!(arguments.get(name) instanceof final String value)) {
			throw new IllegalArgumentException("Missing argument: " + name);
		}
		return value;
	}

	/** A list of texts; anything else is the agent's error, said in the answer. */
	static List<String> texts(final Map<String, Object> arguments, final String name) {
		if (!(arguments.get(name) instanceof final List<?> list) || !list.stream().allMatch(String.class::isInstance)) {
			throw new IllegalArgumentException("Not a list of texts: " + name);
		}
		return list.stream().map(String.class::cast).toList();
	}

	/**
	 * What the tool works on, as the agent wrote it: the {@code path}, for {@code move} its {@code from}, in the
	 * repository; for a tool without a path the repository alone.
	 */
	static String where(final Map<String, Object> arguments) {
		if (arguments.containsKey(FROM)) {
			return where(arguments, FROM);
		}
		return arguments.containsKey(PATH) ? where(arguments, PATH) : String.valueOf(arguments.get(REPOSITORY));
	}

	static String where(final Map<String, Object> arguments, final String path) {
		return text(arguments, REPOSITORY) + "/" + text(arguments, path).replaceFirst("^/", "");
	}

	static CallToolResult ok(final String text) {
		return CallToolResult.builder().addTextContent(text).isError(false).build();
	}

	static CallToolResult error(final String text) {
		return CallToolResult.builder().addTextContent(text).isError(true).build();
	}
}
