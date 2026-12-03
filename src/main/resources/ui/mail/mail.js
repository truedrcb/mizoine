// The Mail dialog on the inbox page (f15 steps 111–112): the user's mails, to import into the inbox. Requests and
// what is said about their answers are decided here; page.js only shows them.
// Tests: src/test/js/mail.test.mjs (node --test).
import { localTime } from '../dates.js';
import { size } from '../folder/folder.js';

/** The list's address: the words, trimmed; without words the newest mails. */
export function listUrl(mailUrl, words) {
	const trimmed = words.trim();
	return trimmed ? `${mailUrl}?q=${encodeURIComponent(trimmed)}` : mailUrl;
}

/** One request: its JSON, or why not ({state: 'login' | 'not-found' | 'error', status}; 0: no answer). */
async function asked(fetch, url, options) {
	try {
		const response = await fetch(url, options);
		if (response.ok) {
			return { state: 'ok', body: await response.json() };
		}
		const state = { 401: 'login', 404: 'not-found' }[response.status] ?? 'error';
		return { state, status: response.status };
	} catch {
		return { state: 'error', status: 0 };
	}
}

/** @returns {state: 'listed', mails, total, failed}, or why not */
export async function listMail(fetch, mailUrl, words) {
	const answer = await asked(fetch, listUrl(mailUrl, words), { headers: { Accept: 'application/json' } });
	return answer.state === 'ok' ? { state: 'listed', ...answer.body } : answer;
}

/** Only the account and id of each chosen mail are sent. @returns {state: 'imported', results}, or why not */
export async function importMail(fetch, mailUrl, chosen) {
	const answer = await asked(fetch, `${mailUrl}/import`, {
		method: 'POST',
		headers: { 'Content-Type': 'application/json', Accept: 'application/json' },
		body: JSON.stringify({ mails: chosen.map(({ account, id }) => ({ account, id })) }),
	});
	return answer.state === 'ok' ? { state: 'imported', results: answer.body.mails } : answer;
}

/** A mail's line (D128 dates); on the phone the date and sender above, the subject below (CSS). */
export function line(mail, timeZone) {
	return {
		when: localTime(mail.date, timeZone),
		from: mail.from || '(no sender)',
		subject: mail.subject || '(no subject)',
		details: `${mail.account} · ${size(mail.size)}`,
	};
}

export function listSaid(listed) {
	const shown = listed.mails.length;
	if (listed.total === 0) {
		return 'No mails found.';
	}
	if (listed.total > shown) {
		return `The newest ${shown} of ${listed.total} mails: search to find others.`;
	}
	return shown === 1 ? '1 mail.' : `${shown} mails.`;
}

/** D147: an account that failed is named with its reason; the others still answer. */
export function failedSaid(failed) {
	return failed.length === 0 ? ''
		: `Not searched: ${failed.map(({ account, reason }) => `${account} (${reason})`).join('; ')}.`;
}

/** What a mail's line says after the import, and in which colour (kind). */
export function resultSaid(result) {
	switch (result.result) {
		case 'imported':
			return { text: `Imported as ${result.name}.`, kind: 'done' };
		case 'exists':
			return { text: `${result.name} is in the inbox already: skipped.`, kind: 'refused' };
		case 'too-large':
			return { text: 'Too large to import.', kind: 'refused' };
		default:
			return { text: `Not imported: ${result.reason}.`, kind: 'refused' };
	}
}

export function errorSaid(answer) {
	if (answer.state === 'login') {
		return 'Not logged in: reload the page and log in.';
	}
	if (answer.state === 'not-found') {
		return 'Mail is not available here (any more): reload the page.';
	}
	return `Error (${answer.status === 0 ? 'no answer from the server' : answer.status}).`;
}

/**
 * After an import the page shows the inbox as it is now: at once when every mail was imported; otherwise the results
 * stay to be read, and closing the dialog shows it (if anything was imported).
 */
export function afterImport(results) {
	const imported = results.filter(({ result }) => result === 'imported').length;
	return { now: imported === results.length, onClose: imported > 0 };
}
