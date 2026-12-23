package com.gratchev.mizoine.repositories;

/** f17 step 3, f28 step 3: what unpacking a file (a mail, a picture, a PDF) into a folder beside it did. */
public sealed interface Unpacked {

	/** @param url the new folder's address */
	record Done(String url) implements Unpacked {
	}

	/** Not a mail, picture or PDF, or nothing in it can be read as one. */
	record NotUnpackable() implements Unpacked {
	}

	/** A folder, or a file, of the folder's name is there already; nothing done (f17 D2). */
	record FolderExists(String name) implements Unpacked {
	}

	/** The file is larger than any file may be. */
	record TooLarge() implements Unpacked {
	}

	/** More files than may be made (f17 D7). */
	record TooMany(int files) implements Unpacked {
	}

	/** Something failed on the way; nothing is left of it (f17 D8). */
	record Failed(String reason) implements Unpacked {
	}
}
