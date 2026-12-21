package com.gratchev.mizoine.mail;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;

/**
 * f25 step 1: one step of a search in the user's mail accounts, told as soon as it is done. {@link Started} comes
 * first; then each account's steps in this order, those of several accounts mixed; {@link Done} or {@link Failed} is an
 * account's last one. In JSON its kind is {@code step}.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "step")
@JsonSubTypes({@JsonSubTypes.Type(value = MailStep.Started.class, name = "started"),
		@JsonSubTypes.Type(value = MailStep.Opened.class, name = "opened"),
		@JsonSubTypes.Type(value = MailStep.Matched.class, name = "matched"),
		@JsonSubTypes.Type(value = MailStep.Read.class, name = "read"),
		@JsonSubTypes.Type(value = MailStep.Done.class, name = "done"),
		@JsonSubTypes.Type(value = MailStep.Failed.class, name = "failed")})
public sealed interface MailStep {

	/** The accounts that are asked now, all at once. */
	record Started(List<String> accounts) implements MailStep {
	}

	/** @param mails how many mails are in the mailbox */
	record Opened(String account, int mails) implements MailStep {
	}

	/** @param total how many mails match, also beyond those that will be read */
	record Matched(String account, int total) implements MailStep {
	}

	/** The next batch (D2), the newest mails of the account first. */
	record Read(String account, List<MailSummary> mails) implements MailStep {
	}

	record Done(String account) implements MailStep {
	}

	/** @param reason why the account could not be searched, or not to the end, in words */
	record Failed(String account, String reason) implements MailStep {
	}
}
