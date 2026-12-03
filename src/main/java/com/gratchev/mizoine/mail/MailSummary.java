package com.gratchev.mizoine.mail;

import java.time.Instant;

/**
 * f15 step 108: one line of the list, only what the mail's headers say (its body is never fetched for the list).
 *
 * @param account the name of the account it is in
 * @param date when it was sent (its {@code Date} header), else when it arrived
 * @param from the first sender, with its name ({@code Jürgen Müller <jm@example.com>})
 * @param subject decoded; empty without one
 * @param size in bytes, as the server counts them
 */
public record MailSummary(String account, MailId id, Instant date, String from, String subject, long size) {
}
