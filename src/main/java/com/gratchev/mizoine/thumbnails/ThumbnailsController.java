package com.gratchev.mizoine.thumbnails;

import java.net.URI;
import java.security.Principal;
import java.util.ArrayList;
import java.util.List;

import org.springframework.core.io.FileSystemResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.servlet.view.RedirectView;

import com.gratchev.mizoine.ApiTexts;
import com.gratchev.mizoine.facts.MetaFile;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.thumbnails.ThumbnailJobs.JobStatus;
import com.gratchev.mizoine.thumbnails.Thumbnails.FileThumbnails;
import com.gratchev.mizoine.thumbnails.Thumbnails.FolderThumbnails;
import com.gratchev.mizoine.unpack.UnpackedFacts;

import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Step 102 (D139): thumbnails over HTTP, the addresses of BACKLOG §4. No MCP tools: agents read the files themselves.
 */
@RestController
@Tag(name = "Thumbnails")
class ThumbnailsController {

	private static final String REPOSITORY = "repository";
	private static final String PATH = "path";
	private static final String NOT_FOUND = "Unknown repository, a file or folder the user may not read, or a file "
			+ "without thumbnails (only pictures in JPEG, PNG, GIF, BMP or TIFF, and PDFs have them)";
	private static final String WHAT = "A file, or a folder (ending with '/'), below the repository root";

	private final Thumbnails thumbnails;
	private final ThumbnailJobs jobs;
	private final UnpackedFacts facts;

	ThumbnailsController(final Thumbnails thumbnails, final ThumbnailJobs jobs, final UnpackedFacts facts) {
		this.thumbnails = thumbnails;
		this.jobs = jobs;
		this.facts = facts;
	}

	@GetMapping(value = "/{repository}/.thumbnails/{*path}", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "thumbnails", summary = "The thumbnails of a file, or the previews of a folder",
			description = "A file: the state of its thumbnails and its pages, each with its image's address and size. "
					+ "A folder (ending with '/'): all previews its page shows, in one answer: its pictures and PDFs, "
					+ "and its subfolders of only pictures, each shown as one document. Thumbnails are made by a job "
					+ "(POST on the same address); until then they are missing. A file changed since is out of date: its "
					+ "old thumbnails are shown until made again.")
	@ApiResponse(responseCode = "200", description = "The thumbnails of the file, or the previews of the folder",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE,
					schema = @Schema(oneOf = {FileThumbnails.class, FolderThumbnails.class})))
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "404", description = NOT_FOUND, content = @Content)
	@ApiResponse(responseCode = "500", description = "The repository is configured wrongly", content = @Content)
	Object thumbnails(@PathVariable(REPOSITORY) @Parameter(description = "Repository name") final String repository,
			@PathVariable(PATH) @Parameter(description = WHAT) final String path, final Principal principal) {
		final List<String> segments = RepositoryFiles.segments(path);
		return RepositoryFiles.isFolder(path) ? thumbnails.folder(principal.getName(), repository, segments)
				: thumbnails.file(principal.getName(), repository, segments);
	}

	@GetMapping("/{repository}/.thumbnail/{page}/{*path}")
	@Operation(operationId = "thumbnailImage", summary = "The image of a page's thumbnail",
			description = "A JPEG of the page, as made for the file; its address is in the file's thumbnails. The "
					+ "browser may keep it, asking each time whether it changed (ETag). With size=large the page's "
					+ "large image instead, made together with the thumbnail: at most 1600 pixels on its longer side, "
					+ "never larger than the picture.")
	@ApiResponse(responseCode = "200", description = "The image", content = @Content(mediaType = MediaType.IMAGE_JPEG_VALUE))
	@ApiResponse(responseCode = "304", description = "Not changed (If-None-Match)", content = @Content)
	@ApiResponse(responseCode = "400", description = "A size other than 'large'", content = @Content)
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "404", description = NOT_FOUND + "; or no image made of that page", content = @Content)
	@ApiResponse(responseCode = "500", description = "The repository is configured wrongly", content = @Content)
	ResponseEntity<FileSystemResource> image(
			@PathVariable(REPOSITORY) @Parameter(description = "Repository name") final String repository,
			@PathVariable("page") @Parameter(description = "The page, from 1") final int page,
			@PathVariable(PATH) @Parameter(description = "The file below the repository root") final String path,
			@RequestParam(name = "size", required = false)
			@Parameter(description = "'large' for the page's large image; without it the thumbnail") final String size,
			@RequestHeader(value = HttpHeaders.IF_NONE_MATCH, required = false) final String ifNoneMatch,
			final Principal principal) {
		final List<String> segments = RepositoryFiles.segments(path);
		final Thumbnails.Image image = thumbnails.image(principal.getName(), repository, page, segments, size(size))
				.orElseThrow(() -> RepositoryFiles.notVisible(repository, segments));
		final ResponseEntity.BodyBuilder response = ResponseEntity.status(
				image.etag().equals(ifNoneMatch) ? HttpStatus.NOT_MODIFIED : HttpStatus.OK)
				.eTag(image.etag()).cacheControl(CacheControl.noCache().cachePrivate());
		return image.etag().equals(ifNoneMatch) ? response.build()
				: response.contentType(MediaType.IMAGE_JPEG).body(new FileSystemResource(image.path()));
	}

	// "consumes" as the other JSON actions: a form of another site cannot send it (no CSRF token needed)
	@PostMapping(value = "/{repository}/.thumbnails/{*path}", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "makeThumbnails", summary = "Make thumbnails in the background",
			description = "Starts a job that makes the thumbnails of a file, or of what a folder's page shows (its "
					+ "pictures and PDFs, and the pictures of its subfolders of only pictures; nothing deeper than the page shows). Only "
					+ "those missing or out of date are made. For a folder it also writes the facts of the folder and its "
					+ "subfolders that were unpacked (from a mail, picture or PDF) without them, where the user may "
					+ "write, to their meta.yaml, from the file inside named as the folder; such a folder counts as one "
					+ "file of the job, named as its meta.yaml. One job runs at a time, the others wait in order. Its "
					+ "state is at the address in Location, for the user who started it. Send Content-Type: "
					+ "application/json; the body may be empty.")
	@ApiResponse(responseCode = "202", description = "Queued; the job's state, its address in Location",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = JobStatus.class)))
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "404", description = NOT_FOUND, content = @Content)
	@ApiResponse(responseCode = "500", description = "The repository is configured wrongly", content = @Content)
	ResponseEntity<JobStatus> make(@PathVariable(REPOSITORY) @Parameter(description = "Repository name") final String repository,
			@PathVariable(PATH) @Parameter(description = WHAT) final String path, final Principal principal) {
		final String user = principal.getName();
		final List<String> segments = RepositoryFiles.segments(path);
		final boolean folder = RepositoryFiles.isFolder(path);
		final List<Thumbnails.Item> items = new ArrayList<>(thumbnails.items(user, repository, segments, folder));
		if (folder) {
			// f28 step 4 (D4): unpacked folders without meta.yaml get it, as far as the previews go
			facts.missing(user, repository, segments).forEach(unpacked -> items.add(factsOf(segments, unpacked)));
		}
		final JobStatus job = jobs.submit(user, repository, items, item -> item.work() == Thumbnails.Work.FACTS
				? facts.add(user, repository, item.segments()) : thumbnails.make(user, repository, item.segments()));
		// JSON also without an Accept header, where the pages' default (HTML) would not fit
		return ResponseEntity.accepted().location(URI.create("/" + repository + "/.thumbnail-jobs/" + job.id()))
				.contentType(MediaType.APPLICATION_JSON).body(job);
	}

	@GetMapping(value = "/{repository}/.thumbnail-jobs/{id}", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "thumbnailJob", summary = "The state of a thumbnail job",
			description = "Queued, running or done; how many files are dealt with of how many, and which failed. "
					+ "Only for the user who started it; jobs are forgotten when the server restarts.")
	@ApiResponse(responseCode = "200", description = "The job's state",
			content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = JobStatus.class)))
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "404", description = "Unknown or forgotten job, or one another user started", content = @Content)
	JobStatus job(@PathVariable(REPOSITORY) @Parameter(description = "Repository name") final String repository,
			@PathVariable("id") @Parameter(description = "The job's id") final String id, final Principal principal) {
		return jobs.status(principal.getName(), repository, id)
				.orElseThrow(() -> RepositoryFiles.notVisible(repository, List.of()));
	}

	private static final String WHOLE = "Unknown repository, or the user has no access to the whole repository";

	@GetMapping(value = "/{repository}/.thumbnail-cache", produces = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "thumbnailUsage", summary = "The space a repository's thumbnails take",
			description = "How many files have thumbnails kept, how many bytes they take, and how many of those files "
					+ "are gone (moved, renamed or deleted). Only with access to the whole repository.")
	@ApiResponse(responseCode = "200", description = "The space taken", content = @Content(
			mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ThumbnailCache.Usage.class)))
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "404", description = WHOLE, content = @Content)
	@ApiResponse(responseCode = "500", description = "The repository is configured wrongly, or the thumbnails could not "
			+ "be read", content = @Content)
	ThumbnailCache.Usage usage(@PathVariable(REPOSITORY) @Parameter(description = "Repository name") final String repository,
			final Principal principal) {
		return thumbnails.usage(principal.getName(), repository);
	}

	// no "produces": a client without an Accept header must reach it too
	@PostMapping(value = "/{repository}/.thumbnail-cache/cleanup", consumes = MediaType.APPLICATION_JSON_VALUE)
	@Operation(operationId = "thumbnailCleanup", summary = "Remove the thumbnails of files that are gone",
			description = "Removes the thumbnails of files that were moved, renamed or deleted; the others stay. Only with "
					+ "access to the whole repository. Send Content-Type: application/json; the body may be empty.")
	@ApiResponse(responseCode = "200", description = "Removed; how many, and the space taken now", content = @Content(
			mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = Thumbnails.Cleanup.class)))
	@ApiResponse(responseCode = "401", description = ApiTexts.NOT_LOGGED_IN, content = @Content)
	@ApiResponse(responseCode = "404", description = WHOLE, content = @Content)
	@ApiResponse(responseCode = "500", description = "The repository is configured wrongly, or the thumbnails could not "
			+ "be removed", content = @Content)
	ResponseEntity<Thumbnails.Cleanup> cleanup(
			@PathVariable(REPOSITORY) @Parameter(description = "Repository name") final String repository,
			final Principal principal) {
		return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON)
				.body(thumbnails.removeUnused(principal.getName(), repository));
	}

	/** The search index page's button: the same, then back to that page (Post/Redirect/Get, 303), which says what happened. */
	@PostMapping(value = "/{repository}/.thumbnail-cache/cleanup", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
	@Hidden // the browser's way to the operation documented above
	RedirectView cleanupForm(@PathVariable(REPOSITORY) final String repository, final Principal principal,
			final RedirectAttributes redirect) {
		final int removed = thumbnails.removeUnused(principal.getName(), repository).removed();
		redirect.addFlashAttribute("outcome", removed == 1 ? "Removed the thumbnails of 1 file that is gone."
				: "Removed the thumbnails of " + removed + " files that are gone.");
		final RedirectView page = new RedirectView("/" + repository + "/.search/index");
		page.setStatusCode(HttpStatus.SEE_OTHER);
		return page;
	}

	/** f28 step 4: the facts of a folder, named in the job as its meta.yaml below the job's folder. */
	static Thumbnails.Item factsOf(final List<String> folder, final List<String> unpacked) {
		final List<String> name = new ArrayList<>(unpacked.subList(folder.size(), unpacked.size()));
		name.add(MetaFile.NAME);
		return new Thumbnails.Item(unpacked, String.join("/", name), Thumbnails.Work.FACTS);
	}

	/** f21 (D3): none for the thumbnail, {@code large} for the large image. */
	private static ThumbnailCache.Size size(final String size) {
		if (size == null) {
			return ThumbnailCache.Size.THUMBNAIL;
		}
		if ("large".equals(size)) {
			return ThumbnailCache.Size.LARGE;
		}
		throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "size: only 'large'");
	}
}
