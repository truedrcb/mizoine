package com.gratchev.mizoine.files;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * The version of a file on disk: its size and modification time. Every write changes it, also writes by editors
 * outside Mizoine. One rule for all: reloading the users file and repository files when they change, and the
 * HTTP {@code ETag} of the file API ({@code If-Match}).
 */
public record FileVersion(long size, FileTime modified) {

	/** @return the version of a regular file; empty if it is missing, not a regular file or unreadable */
	public static Optional<FileVersion> of(final Path file) {
		try {
			final BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
			return attributes.isRegularFile()
					? Optional.of(new FileVersion(attributes.size(), attributes.lastModifiedTime()))
					: Optional.empty();
		} catch (final IOException e) {
			return Optional.empty();
		}
	}

	/**
	 * The version as agents see and pass it (MCP, f02 step 42): size and modification time in hex, without the
	 * quotes of the HTTP tag.
	 */
	public String value() {
		return Long.toHexString(size) + "-" + Long.toHexString(modified.to(TimeUnit.NANOSECONDS));
	}

	/** Strong HTTP ETag: the value in quotes. */
	public String etag() {
		return "\"" + value() + "\"";
	}

	/**
	 * Whether an {@code If-Match} or an agent's {@code if_match} names this version: in any form {@link #value(String)}
	 * reads. A weak tag counts too: compressing proxies and CDNs (Cloudflare, nginx with gzip) turn the strong ETag
	 * into {@code W/"…"} on the way to the client, which sends it back like that.
	 */
	public boolean isNamedBy(final String tag) {
		return value(tag).equals(value());
	}

	/**
	 * The value a tag names, the one rule for every form a client sends (f02 step 42, reported 2026-12-21): spaces
	 * around it, a {@code W/} before it and its quotes removed; a tag with one quote only stays as it is, and names no
	 * version.
	 */
	public static String value(final String tag) {
		final String trimmed = tag.strip();
		final String strong = trimmed.startsWith("W/") ? trimmed.substring(2) : trimmed;
		return strong.length() >= 2 && strong.startsWith("\"") && strong.endsWith("\"")
				? strong.substring(1, strong.length() - 1)
				: strong;
	}
}
