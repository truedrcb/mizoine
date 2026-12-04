package com.gratchev.mizoine.mail;

import java.time.ZoneId;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import com.gratchev.mizoine.MizoineProperties;
import com.gratchev.mizoine.repositories.Inbox;
import com.gratchev.mizoine.repositories.RepositoryConfig;
import com.gratchev.mizoine.repositories.RepositoryFiles;
import com.gratchev.mizoine.repositories.RepositoryRegistry;

/** f15 steps 107–112: mail import into the inbox, a layer of its own on top of the files. */
@Configuration
class MailConfig implements WebMvcConfigurer {

	private final MailImport mailImport;

	/** Lazy: the interceptors are asked for before this configuration's own beans exist. */
	MailConfig(@Lazy final MailImport mailImport) {
		this.mailImport = mailImport;
	}

	/** Step 112: Mail on the inbox page. */
	@Override
	public void addInterceptors(final InterceptorRegistry registry) {
		registry.addInterceptor(new MailInterceptor(mailImport));
	}

	/** D143: the folder of the accounts files, never inside a repository (its passwords could be read there). */
	@Bean
	MailAccounts mailAccounts(final MizoineProperties properties, final RepositoryRegistry registry) {
		return new MailAccounts(properties.mail().accountsDirPath(),
				() -> registry.all().stream().map(RepositoryConfig::root).toList());
	}

	@Bean
	MailServers mailServers(final MizoineProperties properties) {
		return new MailServers(properties.mail().timeout());
	}

	@Bean
	MailSearch mailSearch(final MailAccounts accounts, final MailServers servers) {
		return new MailSearch(accounts, servers);
	}

	/** As every upload: at most the largest file; the time in a file's name in the server's time zone (D149). */
	@Bean
	MailImport mailImport(final MailAccounts accounts, final MailServers servers, final RepositoryFiles files,
			final Inbox inbox, final MizoineProperties properties) {
		return new MailImport(accounts, servers, files, inbox, properties.maxFileSize().toBytes(), ZoneId.systemDefault());
	}

	/** f17 step 3: as every upload, each file at most the largest; the date in README.md in the server's time zone. */
	@Bean
	MailUnpack mailUnpack(final RepositoryFiles files, final MizoineProperties properties) {
		return new MailUnpack(files, properties.maxFileSize().toBytes(), ZoneId.systemDefault());
	}
}
