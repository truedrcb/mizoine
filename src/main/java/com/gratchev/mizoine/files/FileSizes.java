package com.gratchev.mizoine.files;

import java.util.Locale;

/** A size as people read it (step 36e): bytes, then KB, then MB with one decimal. */
public final class FileSizes {

	private static final long KB = 1024;

	private FileSizes() {
	}

	public static String words(final long bytes) {
		if (bytes < KB) {
			return bytes + " B";
		}
		return bytes < KB * KB ? Math.round(bytes / (double) KB) + " KB" : String.format(Locale.ROOT, "%.1f MB", bytes / (double) (KB * KB));
	}
}
