package com.gratchev.mizoine;

import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;

/** A request's {@code Content-Type} as sent, checked leniently: one decision for every place that asks. */
public final class MediaTypes {

	private MediaTypes() {
	}

	/**
	 * @return true for exactly this type, with or without parameters (such as a charset); not a wildcard it fits into,
	 *     and not a type that cannot be read, nor none
	 */
	public static boolean is(final MediaType type, final String contentType) {
		try {
			return contentType != null && type.equalsTypeAndSubtype(MediaType.parseMediaType(contentType));
		} catch (final InvalidMediaTypeException e) {
			return false;
		}
	}
}
