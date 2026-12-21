package com.gratchev.mizoine.mail;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

import tools.jackson.databind.json.JsonMapper;

/**
 * f25 step 2 (D1): writes each step as one line of JSON and sends it at once. The accounts tell their steps from threads
 * of their own, so one writes at a time. When the connection is gone, a {@link CancellationException} stops the search.
 */
class MailStepWriter implements Consumer<MailStep> {

	private final OutputStream out;
	private final JsonMapper json;

	MailStepWriter(final OutputStream out, final JsonMapper json) {
		this.out = out;
		this.json = json;
	}

	@Override
	public synchronized void accept(final MailStep step) {
		try {
			// as bytes first: the mapper would close the stream
			out.write((json.writeValueAsString(step) + "\n").getBytes(StandardCharsets.UTF_8));
			out.flush();
		} catch (final IOException e) {
			throw new CancellationException("nobody reads the answer any more");
		}
	}
}
