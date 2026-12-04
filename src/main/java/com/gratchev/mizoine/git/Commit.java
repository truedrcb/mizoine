package com.gratchev.mizoine.git;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * f22 step 1: one commit of the current branch, as {@code git log} gives it.
 *
 * @param date the author's date
 * @param notPushed the upstream does not have it yet (D2); never marked without an upstream
 */
@Schema(description = "One commit of the current branch")
public record Commit(
		@Schema(description = "The full commit hash") String hash,
		@Schema(description = "The abbreviated hash, as Git shows it") String shortHash,
		@Schema(description = "The author's name") String author,
		@Schema(description = "When the author made it") Instant date,
		@Schema(description = "The first line of the message") String subject,
		@Schema(description = "The upstream branch does not have it yet; false when there is no upstream")
		boolean notPushed) {
}
