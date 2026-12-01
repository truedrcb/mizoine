package com.gratchev.mizoine.repositories;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.commonmark.Extension;
import org.commonmark.ext.autolink.AutolinkExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.heading.anchor.HeadingAnchorExtension;
import org.commonmark.ext.task.list.items.TaskListItemsExtension;
import org.commonmark.node.AbstractVisitor;
import org.commonmark.node.Heading;
import org.commonmark.node.Image;
import org.commonmark.node.Link;
import org.commonmark.node.Node;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.renderer.text.TextContentRenderer;
import org.springframework.web.util.UriUtils;

/**
 * Markdown → HTML for the browser (step 38, T3.2): CommonMark with GitHub's tables, strikethrough, task lists and
 * autolinks. A pure function: no files, no requests.
 * <ul>
 * <li>Every heading gets an {@code id} from its text, as GitHub makes them (D23), so {@code document.md#topic}
 * works.</li>
 * <li>The Markdown is not trusted (D24): HTML written in it is shown as text, unsafe link schemes are dropped.</li>
 * <li>Links and pictures stay as written: relative ones are resolved by the browser against the document's
 * folder.</li>
 * </ul>
 */
final class MarkdownRenderer {

	private static final List<Extension> EXTENSIONS = List.of(TablesExtension.create(),
			StrikethroughExtension.create(), TaskListItemsExtension.create(), AutolinkExtension.create(),
			HeadingAnchorExtension.create());
	private static final Parser PARSER = Parser.builder().extensions(EXTENSIONS).build();
	private static final HtmlRenderer HTML = HtmlRenderer.builder().extensions(EXTENSIONS)
			.escapeHtml(true)
			.sanitizeUrls(true)
			.build();
	private static final TextContentRenderer TEXT = TextContentRenderer.builder().build();
	/** A URL with a scheme ({@code https:}, {@code mailto:}): not relative. */
	private static final Pattern SCHEME = Pattern.compile("^[a-zA-Z][a-zA-Z0-9+.-]*:");

	/**
	 * @param title the first heading as plain text, or the file name if there is none
	 * @param html the rendered body, safe to insert into a page
	 */
	record Document(String title, String html) {
	}

	private MarkdownRenderer() {
	}

	static Document render(final String markdown, final String fileName) {
		final Node document = PARSER.parse(markdown);
		final String title = firstHeading(document).map(TEXT::render).map(String::strip)
				.filter(text -> !text.isEmpty()).orElse(fileName);
		return new Document(title, HTML.render(document));
	}

	/**
	 * Steps 84–85 (D111): a preview of a file shown on another page (a folder page): rendered as {@link #render}, and
	 * every relative link and picture leads where it does on the file's own page.
	 *
	 * @param fileName the file's name, for references within it ({@code #topic})
	 * @param folder the file's folder relative to the page, encoded, ending with '/' ({@code comment%201/}), or
	 *            {@code ""} for the page's own folder
	 */
	static String preview(final String markdown, final String fileName, final String folder) {
		final HtmlRenderer renderer = HtmlRenderer.builder().extensions(EXTENSIONS)
				.escapeHtml(true)
				.sanitizeUrls(true)
				.attributeProviderFactory(context -> (node, tag, attributes) -> {
					if (node instanceof Link) {
						relocate(attributes, "href", fileName, folder);
					} else if (node instanceof Image) {
						relocate(attributes, "src", fileName, folder);
					}
				})
				.build();
		return renderer.render(PARSER.parse(markdown));
	}

	private static void relocate(final Map<String, String> attributes, final String name, final String fileName,
			final String folder) {
		final String url = attributes.get(name);
		if (url.isEmpty() || url.startsWith("/") || SCHEME.matcher(url).lookingAt()) {
			return;
		}
		attributes.put(name, url.startsWith("#") || url.startsWith("?")
				? folder + UriUtils.encodePathSegment(fileName, StandardCharsets.UTF_8) + url
				: folder + url);
	}

	/**
	 * Step 85: whether one line of Markdown is a heading, and its text.
	 *
	 * @return the heading's plain text (empty for {@code #} alone), or empty if the line is no heading
	 */
	static Optional<String> heading(final String line) {
		return PARSER.parse(line).getFirstChild() instanceof final Heading heading
				? Optional.of(TEXT.render(heading).strip()) : Optional.empty();
	}

	private static Optional<Heading> firstHeading(final Node document) {
		final Heading[] first = new Heading[1];
		document.accept(new AbstractVisitor() {
			@Override
			public void visit(final Heading heading) {
				if (first[0] == null) {
					first[0] = heading;
				}
			}
		});
		return Optional.ofNullable(first[0]);
	}
}
