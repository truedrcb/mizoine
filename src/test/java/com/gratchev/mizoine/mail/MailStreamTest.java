package com.gratchev.mizoine.mail;

import static com.gratchev.mizoine.mail.TestMail.deliver;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.gratchev.mizoine.TestRepositories;
import com.gratchev.mizoine.TestUsers;
import com.icegreen.greenmail.junit5.GreenMailExtension;
import com.icegreen.greenmail.util.ServerSetupTest;

import tools.jackson.databind.json.JsonMapper;

/** f25 step 2 (D1): over real HTTP, each step of the mail list arrives when it is done, not with the last one. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MailStreamTest {

	@RegisterExtension
	static final GreenMailExtension GREENMAIL = new GreenMailExtension(ServerSetupTest.IMAPS.dynamicPort())
			.withPerMethodLifecycle(false);

	private static final TestRepositories REPOSITORIES = TestRepositories.create()
			.folder("notes/inbox")
			.folder("mail-accounts")
			.repository("notes", "path: notes\naccess:\n  artem: [\"/\"]\n");

	/** Held back until the test has seen what the other account said. */
	private static final CountDownLatch SLOW_MAY_ANSWER = new CountDownLatch(1);

	@TestConfiguration
	static class SlowServer {

		@Bean
		@Primary
		MailServers slowMailServers() {
			return new MailServers(Duration.ofSeconds(5)) {
				@Override
				public Open open(final MailAccount account) throws MailException {
					if ("slow".equals(account.name())) {
						try {
							SLOW_MAY_ANSWER.await(20, TimeUnit.SECONDS);
						} catch (final InterruptedException e) {
							throw new MailException("interrupted");
						}
					}
					return TestMail.SERVERS.open(account);
				}
			};
		}
	}

	@DynamicPropertySource
	static void repositories(final DynamicPropertyRegistry registry) {
		REPOSITORIES.register(registry);
		registry.add("mizoine.mail.accounts-dir", () -> REPOSITORIES.path("mail-accounts").toString());
	}

	@BeforeAll
	static void mailboxAndAccounts() throws IOException {
		deliver(GREENMAIL.setUser("artem@example.com", "artem", "secret"), "carol@example.com", "Holiday", "x",
				Instant.parse("2026-11-30T09:15:00Z"));
		final String account = "  - {name: %s, host: 127.0.0.1, port: " + GREENMAIL.getImaps().getPort()
				+ ", login: artem, password: secret}\n";
		Files.writeString(REPOSITORIES.path("mail-accounts/artem.yaml"),
				"accounts:\n" + account.formatted("slow") + account.formatted("fast"));
	}

	@AfterAll
	static void deleteRepositories() throws IOException {
		REPOSITORIES.delete();
	}

	@LocalServerPort
	private int port;

	@Test
	@Timeout(30)
	void theFirstMailsArriveWhileASlowAccountIsStillAsked() throws Exception {
		final HttpResponse<InputStream> response = HttpClient.newHttpClient().send(HttpRequest
				.newBuilder(URI.create("http://127.0.0.1:" + port + "/notes/.mail"))
				.header("Accept", "application/x-ndjson").header("Authorization", TestUsers.basicAuthHeader(TestUsers.ARTEM)).build(),
				HttpResponse.BodyHandlers.ofInputStream());

		assertThat(response.statusCode()).isEqualTo(200);
		try (BufferedReader lines = new BufferedReader(new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
			assertThat(lines.readLine()).isEqualTo("{\"step\":\"started\",\"accounts\":[\"slow\",\"fast\"]}");
			assertThat(List.of(lines.readLine(), lines.readLine(), lines.readLine(), lines.readLine()))
					.allSatisfy(line -> assertThat(line).contains("\"account\":\"fast\"")).last().asString().contains("done");
			assertThat(SLOW_MAY_ANSWER.getCount()).isEqualTo(1);
			SLOW_MAY_ANSWER.countDown();
			assertThat(lines.lines()).hasSize(4).allSatisfy(line -> assertThat(line).contains("\"account\":\"slow\""));
		}
	}

	/** The browser is gone: the search is told to stop. */
	@Test
	void aBrokenConnectionStopsTheSearch() {
		final OutputStream broken = new OutputStream() {
			@Override
			public void write(final int b) throws IOException {
				throw new IOException("Broken pipe");
			}
		};

		assertThatThrownBy(() -> new MailStepWriter(broken, JsonMapper.shared()).accept(new MailStep.Done("home")))
				.isInstanceOf(CancellationException.class);
	}
}
