package com.gratchev.mizoine.unpack;

import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.gratchev.mizoine.MizoineProperties;
import com.gratchev.mizoine.repositories.FolderFacts;
import com.gratchev.mizoine.repositories.FolderUnpack;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.ShownFolders;

/** f28 steps 3 and 4: unpacking pictures and PDFs, beside mails (f17); the facts of folders unpacked before. */
@Configuration(proxyBeanMethods = false)
class UnpackConfig {

	@Bean
	FileUnpack fileUnpack(final RepositoryFiles files, final MizoineProperties properties) {
		final long maxFileSize = properties.maxFileSize().toBytes();
		return new FileUnpack(files, new FolderUnpack(files, maxFileSize), maxFileSize);
	}

	/** f28 step 4: a mail's date in the server's time zone, as on unpacking (f17). */
	@Bean
	UnpackedFacts unpackedFacts(final RepositoryFiles files, final ShownFolders shownFolders, final MizoineProperties properties) {
		return new UnpackedFacts(files, shownFolders, new FolderFacts(files), properties.maxFileSize().toBytes(),
				ZoneId.systemDefault());
	}
}
