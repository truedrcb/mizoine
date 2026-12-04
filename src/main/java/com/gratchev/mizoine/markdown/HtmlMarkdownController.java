package com.gratchev.mizoine.markdown;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import com.gratchev.mizoine.ApiTexts;
import com.gratchev.mizoine.MediaTypes;
import com.gratchev.mizoine.MizoineProperties;
import com.gratchev.mizoine.security.SecurityConfig;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;

/**
 * f18 step 2 (D2, D3, D5): {@code POST /.markdown}: HTML in, Markdown out, with the one converter (D1). Any logged-in
 * user: no repository is read or written. The body may be as large as an upload.
 */
@RestController
@Tag(name = "Markdown")
class HtmlMarkdownController {

	private static final MediaType MARKDOWN = new MediaType("text", "markdown", StandardCharsets.UTF_8);
	/** The most a byte array can hold, whatever the configured limit. */
	private static final long LARGEST_ARRAY = Integer.MAX_VALUE - 8;

	private final long maxBytes;

	HtmlMarkdownController(final MizoineProperties properties) {
		this.maxBytes = properties.maxFileSize().toBytes();
	}

	// no "consumes" or "produces": a request they did not fit would go on to the move of /{repository}/{*path} (a
	// client that states no preference, no Accept or */*, is taken to want HTML, WebConfig); both are checked here
	@PostMapping(SecurityConfig.HTML_TO_MARKDOWN)
	@Operation(summary = "Convert HTML to Markdown",
			description = "The request body is HTML (UTF-8), for example what was copied from a web page or a mail; "
					+ "the answer is the same as Markdown: headings, paragraphs, line breaks, emphasis, links, lists, "
					+ "quotes, code and tables. Scripts, styles, event handlers and pictures are left out; text that "
					+ "Markdown would read as markup is escaped. Nothing is stored. Needs no CSRF token: it changes "
					+ "nothing. At most as large as a file upload.")
	@ApiResponse(responseCode = "200", description = "The Markdown",
			content = @Content(mediaType = "text/markdown"))
	@ApiResponse(responseCode = "400", description = "An empty body: nothing to convert", content = @Content)
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "413", description = "Larger than the server's maximum file size", content = @Content)
	@ApiResponse(responseCode = "415", description = "Not text/html", content = @Content)
	@ApiResponse(responseCode = "500", description = "The conversion failed", content = @Content)
	ResponseEntity<String> convert(final HttpServletRequest request, final InputStream body) throws IOException {
		if (!MediaTypes.is(MediaType.TEXT_HTML, request.getContentType())) {
			return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE).build();
		}
		final byte[] html = body.readNBytes((int) Math.min(maxBytes + 1, LARGEST_ARRAY));
		if (html.length > maxBytes) {
			return ResponseEntity.status(HttpStatus.CONTENT_TOO_LARGE).build();
		}
		final String text = new String(html, StandardCharsets.UTF_8);
		if (text.isBlank()) {
			return ResponseEntity.badRequest().build();
		}
		// pasted HTML has no pictures of its own (cid:), so none is kept
		return ResponseEntity.ok().contentType(MARKDOWN).body(HtmlMarkdown.of(text, id -> ""));
	}
}
