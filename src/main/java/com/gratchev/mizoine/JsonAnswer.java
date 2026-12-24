package com.gratchev.mizoine;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** An answer that is JSON whatever the request's {@code Accept} says: for scripts and agents, refusals included. */
public final class JsonAnswer {

	private JsonAnswer() {
	}

	public static ResponseEntity<Object> json(final HttpStatus status, final Object body) {
		return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(body);
	}
}
