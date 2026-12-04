package com.gratchev.mizoine.mail;

import java.util.Optional;

/**
 * f17 step 1: a part of a mail besides its text: an attachment, an inline picture, a mail inside the mail.
 *
 * @param name the file name it is given in the mail, decoded; untrusted, as everything in a mail
 * @param type its MIME type, lower case, without parameters ({@code image/png})
 * @param contentId what the mail's HTML calls it ({@code cid:…}), without the angle brackets
 * @param content its bytes, decoded from the mail's transfer encoding
 */
public record MailPart(Optional<String> name, String type, Optional<String> contentId, byte[] content) {
}
