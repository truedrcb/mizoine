// Step 96 (D128): one form of dates everywhere, "YYYY-MM-DD HH:MM" in the reader's time zone
// (src/main/resources/ui/dates.js). Run: node --test src/test/js/   (also part of mvn verify)
import { test } from 'node:test';
import assert from 'node:assert/strict';

import { localTime } from '../../main/resources/ui/dates.js';

test('an instant in the reader\'s time zone, to the minute', () => {
	assert.equal(localTime('2026-11-30T13:05:00Z', 'Europe/Berlin'), '2026-11-30 14:05');
	assert.equal(localTime('2026-07-01T13:05:59Z', 'Europe/Berlin'), '2026-07-01 15:05');
	assert.equal(localTime('2026-11-30T13:05:00Z', 'UTC'), '2026-11-30 13:05');
});

test('midnight is 00:00, and the day changes with the zone', () => {
	assert.equal(localTime('2026-12-31T23:30:00Z', 'Europe/Berlin'), '2027-01-01 00:30');
	assert.equal(localTime('2026-01-01T03:00:00Z', 'America/New_York'), '2025-12-31 22:00');
});

test('without a zone, the zone of the system it runs on', () => {
	assert.match(localTime('2026-11-30T13:05:00Z'), /^2026-11-30 \d\d:05$/);
});

test('what is no instant stays as it is', () => {
	assert.equal(localTime('soon'), 'soon');
});
