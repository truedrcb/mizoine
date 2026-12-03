package com.gratchev.mizoine.thumbnails;

/** A file whose thumbnails cannot be made, with the reason in words for the user (never a path of the server). */
public class ThumbnailException extends Exception {

	private static final long serialVersionUID = 1L;

	public ThumbnailException(final String reason) {
		super(reason);
	}

	public ThumbnailException(final String reason, final Throwable cause) {
		super(reason, cause);
	}
}
