// Step 96 (D128): one form of dates everywhere, "YYYY-MM-DD HH:MM" in the reader's time zone. The server writes the
// exact instant into <time datetime="…"> with its UTC form as text; times.js turns it local. Tests:
// src/test/js/dates.test.mjs (node --test).

/**
 * @param instant an ISO-8601 instant, as the server writes it ("2026-11-30T13:05:00Z")
 * @param timeZone an IANA zone; none: the reader's
 * @returns "2026-11-30 14:05", or the text itself when it is no instant
 */
export function localTime(instant, timeZone) {
	const date = new Date(instant);
	if (Number.isNaN(date.getTime())) {
		return instant;
	}
	const parts = Object.fromEntries(new Intl.DateTimeFormat('en-CA', {
		timeZone, year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hourCycle: 'h23',
	}).formatToParts(date).map(({ type, value }) => [type, value]));
	return `${parts.year}-${parts.month}-${parts.day} ${parts.hour}:${parts.minute}`;
}
