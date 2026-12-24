package com.gratchev.mizoine.mcp;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import com.gratchev.mizoine.search.IndexInfo;
import com.gratchev.mizoine.search.Page;
import com.gratchev.mizoine.search.Search;
import com.gratchev.mizoine.search.SearchQuery;
import com.gratchev.mizoine.search.SearchResults;
import com.gratchev.mizoine.search.Snippet;
import com.gratchev.mizoine.search.Strictness;
import com.gratchev.mizoine.search.Vocabulary;
import com.gratchev.mizoine.tags.Tag;

import io.modelcontextprotocol.json.McpJsonMapper;
import io.modelcontextprotocol.json.TypeRef;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;

/**
 * The MCP tool {@code search} (step 59): the same search as the page, as the agent user, so only in the agent's
 * folders. The text lists the results for every client; the structured content has them all, as the JSON API.
 */
final class McpSearchTool {

	private static final String QUERY = "query";
	private static final String REPOSITORY = McpTool.REPOSITORY;
	private static final String LIMIT = "limit";
	private static final String DESCRIPTION = "Search the files you may read: by name, and text files by content, best "
			+ "first. Words are found in every spelling of a letter (ä = ae = a, ß = ss, accents) and in their word forms. "
			+ "The query: words (all must be found), \"a phrase\", -leftout, prefix*; at most 200 characters. If no file "
			+ "has all words, files with any of them; then words of a similar spelling: the answer says which. #tag "
			+ "finds folders with that tag (list_tags shows the tags in use). Results "
			+ "are only in the folders you may read. Read a result with read_file.";
	private static final TypeRef<Map<String, Object>> MAP = new TypeRef<>() {
	};

	private final Search search;
	private final McpJsonMapper json;

	McpSearchTool(final Search search, final McpJsonMapper json) {
		this.search = search;
		this.json = json;
	}

	/** The tools that need the search index: {@code search} and {@code list_tags} (steps 59, 64). */
	List<SyncToolSpecification> specifications() {
		return List.of(specification(), listTags());
	}

	private SyncToolSpecification listTags() {
		return McpTool.of("list_tags", "The tags in use on the folders you may read in a repository, with how often. Use "
				+ "these when you tag a folder (set_tags), instead of inventing new ones; statuses are key:value tags such "
				+ "as status:open. Find tagged folders with search: #tag.", List.of(McpTool.IN_REPOSITORY), this::listTags);
	}

	private CallToolResult listTags(final String user, final Map<String, Object> arguments) {
		final String repository = McpTool.text(arguments, REPOSITORY);
		final Vocabulary vocabulary = search.vocabulary(user, repository);
		return answer(vocabulary.tags().isEmpty() ? "No tags in use in " + repository + " yet."
				: "Tags in use in " + repository + ": " + vocabulary.tags().stream()
						.map(tag -> tag.tag() + " (" + tag.count() + ")").collect(Collectors.joining(", "))
						+ ". Keep to these where they fit.", vocabulary);
	}

	SyncToolSpecification specification() {
		return McpTool.of("search", DESCRIPTION, List.of(ToolArgument.text(QUERY, "What to find"),
				ToolArgument.text(REPOSITORY, "Optional: only in this repository, from list_repositories; else in all").optional(),
				ToolArgument.number(LIMIT, "Optional: how many results, 1 to 100 (default 20)").optional(),
				ToolArgument.texts(McpTool.TAGS, "Optional: only folders with all these tags").optional()), this::search);
	}

	private CallToolResult search(final String user, final Map<String, Object> arguments) {
		final Optional<String> repository = Optional.ofNullable(arguments.get(REPOSITORY)).map(String::valueOf);
		final SearchResults results = search.search(user, repository, SearchQuery.parse(McpTool.text(arguments, QUERY)),
				new Page(0, limit(arguments)), arguments.containsKey(McpTool.TAGS)
						? McpTool.texts(arguments, McpTool.TAGS).stream().map(Tag::of).toList() : List.of());
		return answer(text(results), results);
	}

	private CallToolResult answer(final String text, final Object structured) {
		return CallToolResult.builder().addTextContent(text).structuredContent(json.convertValue(structured, MAP))
				.isError(false).build();
	}

	private static int limit(final Map<String, Object> arguments) {
		final Object limit = arguments.get(LIMIT);
		if (limit == null) {
			return Page.DEFAULT_LIMIT;
		}
		if (!(limit instanceof final Number number)) {
			throw new IllegalArgumentException("Not a number: " + LIMIT);
		}
		return number.intValue();
	}

	/** One line per result, its first passage below it with the found words in {@code **bold**}. */
	private static String text(final SearchResults results) {
		if (results.strictness() == Strictness.NONE) {
			return "Nothing found for \"" + results.query() + "\"." + notSearched(results);
		}
		final StringBuilder text = new StringBuilder()
				.append(results.total()).append(results.total() == 1 ? " result" : " results")
				.append(" for \"").append(results.query()).append("\" (").append(level(results.strictness())).append("):");
		for (final SearchResults.Hit hit : results.hits()) {
			text.append("\n- ").append(hit.repository()).append('/').append(hit.path()).append(": ").append(hit.title());
			if (!hit.tags().isEmpty()) {
				text.append(" [").append(String.join(", ", hit.tags())).append(']');
			}
			hit.snippets().stream().findFirst().ifPresent(snippet -> text.append("\n  ").append(passage(snippet)));
		}
		return text.append("\nRead a file with read_file.").append(notSearched(results)).toString();
	}

	private static String level(final Strictness strictness) {
		return switch (strictness) {
			case ALL_WORDS -> "all words";
			case ANY_WORD -> "not all words: any of them";
			default -> "no word as written: similar spelling";
		};
	}

	private static String passage(final Snippet snippet) {
		return snippet.parts().stream()
				.map(part -> part.match() ? "**" + part.text() + "**" : part.text())
				.collect(Collectors.joining())
				.replaceAll("\\s+", " ")
				.strip();
	}

	private static String notSearched(final SearchResults results) {
		final List<String> missing = results.indexes().stream().filter(index -> !index.searchable())
				.map(IndexInfo::repository).toList();
		return missing.isEmpty() ? "" : "\nNot searched, no search index yet: " + String.join(", ", missing) + ".";
	}
}
