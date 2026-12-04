package com.gratchev.mizoine.markdown;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

/**
 * f17 step 2 (D6): a mail's HTML as Markdown: headings, paragraphs, line breaks, emphasis, links, pictures, lists,
 * quotes, code and tables (a line per row). Our own on jsoup, which reads any HTML as a browser would: the libraries
 * for this were not maintained (checked 2026-12-04). Everything else of the HTML is left out or kept as its text;
 * text Markdown would read as markup is escaped.
 * <p>
 * f18 step 1 (D1): the one converter, in a package of its own, for the unpacked mail and for HTML pasted in the editor.
 */
public final class HtmlMarkdown {

	private static final Set<String> LEFT_OUT = Set.of("head", "script", "style", "title", "noscript", "template");
	private static final Set<String> BLOCKS = Set.of("p", "div", "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol",
			"blockquote", "pre", "hr", "table", "thead", "tbody", "tfoot", "tr", "section", "article", "header",
			"footer", "center", "address", "dl", "form", "main", "aside", "nav", "figure");
	/** The marker around emphasised text, by its element. */
	private static final Map<String, String> EMPHASIS = Map.of("b", "**", "strong", "**", "i", "*", "em", "*",
			"s", "~~", "strike", "~~", "del", "~~");
	/**
	 * What Markdown would read as markup in a text, and only that, so everyday text keeps its characters: a backslash
	 * before punctuation; a backtick; {@code *} and {@code ~} unless between spaces; {@code _} unless inside a word;
	 * {@code ]} that ends a link's text or a reference; {@code <} that starts a tag or an address; {@code &} that
	 * starts an entity such as {@code &copy;}.
	 */
	private static final Pattern SPECIAL = Pattern.compile(String.join("|", "\\\\(?=\\p{Punct}|$)", "`",
			"(?<=\\S)[*~]|[*~](?=\\S)", "(?<![\\p{L}\\p{N}])_|_(?![\\p{L}\\p{N}])", "](?=[(\\[:])",
			"<(?=[\\p{Alpha}/!?])", "&(?=#?\\w+;)"));
	/** At a line's start, what Markdown reads as a numbered list ({@code 1. }, {@code 1) }) ... */
	private static final Pattern NUMBERED = Pattern.compile("^(\\d{1,9})([.)])(?=\\s|$)");
	/**
	 * ... or as a list ({@code - }, {@code + }, {@code * }), a rule or a heading's underline ({@code ---},
	 * {@code ===}), a quote ({@code >}) or a heading ({@code # }).
	 */
	private static final Pattern MARK = Pattern.compile("^(?:[-+*](?=\\s|$)|[-=_*]+\\s*$|>|#{1,6}(?=\\s|$))");
	private static final Pattern BACKTICKS = Pattern.compile("`+");
	private static final int FENCE = 3;
	private static final Pattern SPACES = Pattern.compile(" {2,}");
	/** A hard line break: a backslash at the line's end. */
	private static final String BREAK = "\\\n";
	private static final String CID = "cid:";

	private final Function<String, String> pictures;

	private HtmlMarkdown(final Function<String, String> pictures) {
		this.pictures = pictures;
	}

	/**
	 * @param pictures the file of a picture of the mail, by its content ID ({@code cid:…}); empty: left out
	 * @return the Markdown, ending with a line break; empty when nothing is readable
	 */
	public static String of(final String html, final Function<String, String> pictures) {
		final List<String> blocks = new HtmlMarkdown(pictures).blocks(Jsoup.parse(html).body());
		return blocks.isEmpty() ? "" : String.join("\n\n", blocks) + "\n";
	}

	/** An element's content as blocks: text between its blocks becomes a paragraph. */
	private List<String> blocks(final Element parent) {
		final List<String> blocks = new ArrayList<>();
		final StringBuilder inline = new StringBuilder();
		for (final Node child : parent.childNodes()) {
			if (child instanceof final Element element && BLOCKS.contains(element.normalName())) {
				paragraph(inline, blocks);
				blocks.addAll(block(element));
			} else {
				inline.append(inline(child));
			}
		}
		paragraph(inline, blocks);
		return blocks;
	}

	private static void paragraph(final StringBuilder inline, final List<String> blocks) {
		final String text = clean(inline.toString());
		if (!text.isEmpty()) {
			blocks.add(text);
		}
		inline.setLength(0);
	}

	/** Spaces collapsed, each line without spaces around it. */
	private static String clean(final String text) {
		return SPACES.matcher(text).replaceAll(" ").lines().map(String::strip).map(HtmlMarkdown::lineStart)
				.reduce((a, b) -> a + "\n" + b).orElse("").strip();
	}

	/** A line's start that Markdown would read as markup, escaped: the line stays text. */
	private static String lineStart(final String line) {
		return MARK.matcher(NUMBERED.matcher(line).replaceFirst("$1\\\\$2")).replaceFirst("\\\\$0");
	}

	private List<String> block(final Element element) {
		final String name = element.normalName();
		return switch (name) {
			case "h1", "h2", "h3", "h4", "h5", "h6" -> nonEmpty("#".repeat(name.charAt(1) - '0') + " ",
					clean(children(element)));
			case "ul", "ol" -> nonEmpty("", list(element, "ol".equals(name)));
			case "blockquote" -> nonEmpty("", String.join("\n\n", blocks(element)).lines()
					.map(line -> line.isEmpty() ? ">" : "> " + line).reduce((a, b) -> a + "\n" + b).orElse(""));
			case "pre" -> List.of(fenced(element.wholeText().stripTrailing()));
			case "hr" -> List.of("---");
			case "tr" -> nonEmpty("", element.children().stream().map(cell -> clean(children(cell)))
					.reduce((a, b) -> a + " | " + b).orElse(""));
			default -> blocks(element);
		};
	}

	/** Code as written, in a fence longer than any run of backticks in it. */
	private static String fenced(final String code) {
		final int longest = BACKTICKS.matcher(code).results().mapToInt(run -> run.group().length()).max().orElse(0);
		final String fence = "`".repeat(Math.max(FENCE, longest + 1));
		return fence + "\n" + code + "\n" + fence;
	}

	private static List<String> nonEmpty(final String prefix, final String text) {
		return text.isEmpty() ? List.of() : List.of(prefix + text);
	}

	/** Each item on its line; what an item holds below its first line is indented under it. */
	private String list(final Element list, final boolean ordered) {
		final List<String> items = new ArrayList<>();
		for (final Element item : list.children()) {
			final String marker = ordered ? (items.size() + 1) + ". " : "- ";
			final String content = String.join("\n", blocks(item));
			items.add(marker + content.replace("\n", "\n" + " ".repeat(marker.length())));
		}
		return String.join("\n", items);
	}

	private String inline(final Node node) {
		if (node instanceof final TextNode text) {
			return escaped(text.text());
		}
		return node instanceof final Element element && !LEFT_OUT.contains(element.normalName()) ? element(element) : "";
	}

	/** An element within a text: its markup, or only its content. */
	private String element(final Element element) {
		return switch (element.normalName()) {
			case "br" -> BREAK;
			case "code", "tt" -> wrapped("`", element.text().replace("`", ""));
			case "a" -> link(element);
			case "img" -> picture(element);
			default -> EMPHASIS.containsKey(element.normalName())
					? wrapped(EMPHASIS.get(element.normalName()), children(element))
					: children(element);
		};
	}

	private String children(final Element element) {
		final StringBuilder text = new StringBuilder();
		element.childNodes().forEach(child -> text.append(inline(child)));
		return text.toString();
	}

	private static String wrapped(final String marker, final String text) {
		return text.isBlank() ? text : marker + text.strip() + marker;
	}

	private String link(final Element element) {
		final String text = clean(children(element));
		final String href = address(element.attr("href"));
		// a link of nothing but a picture from elsewhere is left out with it
		return href.isEmpty() || text.isEmpty() ? text : "[" + text + "](<" + href + ">)";
	}

	private String picture(final Element element) {
		final String src = element.attr("src").strip();
		// only the mail's own pictures: one from the web (often a tracking pixel) is not part of the mail
		final String file = src.startsWith(CID) ? pictures.apply(src.substring(CID.length())) : "";
		return file.isEmpty() ? "" : "![" + escaped(element.attr("alt")) + "](<" + file + ">)";
	}

	/** An address as a link's destination in angle brackets: never with a bracket or a line break in it. */
	private static String address(final String written) {
		return written.strip().replaceAll("[<>\\r\\n]", "");
	}

	public static String escaped(final String text) {
		return SPECIAL.matcher(text).replaceAll(match -> "\\\\\\" + match.group());
	}
}
