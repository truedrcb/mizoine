// The mail page (f15 steps 111–112; a page of its own since f20): the user's mails, to import into the inbox. Requests and
// what is said about their answers are decided here; page.js only shows them.
// Tests: src/test/js/mail.test.mjs (node --test).
import { localTime } from '../dates.js';
import { SCRIPT } from '../editor/editor.js';
import { size } from '../folder/folder.js';

/** The list's address: the words, trimmed; without words the newest mails. */
export function listUrl(mailUrl, words) {
	const trimmed = words.trim();
	return trimmed ? `${mailUrl}?q=${encodeURIComponent(trimmed)}` : mailUrl;
}

/** One request: its answer, or why not ({state: 'login' | 'not-found' | 'error', status}; 0: no answer). */
async function sent(fetch, url, options) {
	try {
		const response = await fetch(url, options);
		if (response.ok) {
			return { state: 'ok', response };
		}
		const state = { 401: 'login', 404: 'not-found' }[response.status] ?? 'error';
		return { state, status: response.status };
	} catch {
		return { state: 'error', status: 0 };
	}
}

/**
 * f25 (D1): the list in steps, a JSON object on each line of the answer, each told to onStep as it arrives.
 * @param signal stops it, for a new search
 * @returns {state: 'ended' | 'broken' | 'stopped'}, or why there was no answer, as for every request
 */
export async function readList(fetch, mailUrl, words, onStep, signal) {
	const answer = await sent(fetch, listUrl(mailUrl, words), { headers: { ...SCRIPT, Accept: 'application/x-ndjson' }, signal });
	if (signal?.aborted) {
		return { state: 'stopped' };
	}
	if (answer.state !== 'ok') {
		return answer;
	}
	try {
		await eachLine(answer.response.body, line => onStep(JSON.parse(line)));
		return { state: 'ended' };
	} catch {
		return { state: signal?.aborted ? 'stopped' : 'broken' };
	}
}

/** Whole lines only: the network cuts anywhere, also inside a letter; what follows the last line end is no step. */
async function eachLine(body, onLine) {
	const reader = body.getReader();
	const decoder = new TextDecoder();
	let rest = '';
	for (let part = await reader.read(); !part.done; part = await reader.read()) {
		const lines = (rest + decoder.decode(part.value, { stream: true })).split('\n');
		rest = lines.pop();
		lines.forEach(onLine);
	}
}

/** D147: at most this many lines, as the server's list. */
const LIMIT = 50;

/** f25: what the steps so far say: what each account is doing, and the mails of all of them, newest first (D3). */
export class Progress {
	#accounts = new Map();
	mails = [];

	/** @param isTicked whether a mail's line is ticked: it stays, however old it is */
	take(step, isTicked) {
		if (step.step === 'started') {
			this.#accounts = new Map(step.accounts.map(name => [name, { step: 'started', total: 0, read: 0 }]));
			return;
		}
		const account = this.#accounts.get(step.account);
		account.step = step.step;
		if (step.step === 'opened') {
			account.inMailbox = step.mails;
		} else if (step.step === 'matched') {
			account.total = step.total;
		} else if (step.step === 'read') {
			account.read += step.mails.length;
			this.mails = newest([...this.mails, ...step.mails], isTicked);
		} else if (step.step === 'failed') {
			account.reason = step.reason;
		}
	}

	/** A line for each account. */
	said() {
		return [...this.#accounts].map(([name, account]) => `${name}: ${doing(account)}`);
	}

	/** Whether every account came to its end; otherwise the answer broke off. */
	complete() {
		return this.#accounts.size > 0 && [...this.#accounts.values()].every(({ step }) => step === 'done' || step === 'failed');
	}

	total() {
		return [...this.#accounts.values()].reduce((sum, { total }) => sum + total, 0);
	}

	failed() {
		return [...this.#accounts].filter(([, { step }]) => step === 'failed').map(([account, { reason }]) => ({ account, reason }));
	}
}

const mailCount = number => `${number} ${number === 1 ? 'mail' : 'mails'}`;

function doing(account) {
	switch (account.step) {
		case 'started':
			return 'connecting …';
		case 'opened':
			return `searching ${mailCount(account.inMailbox)} …`;
		case 'done':
			return 'done';
		case 'failed':
			return account.reason;
		default:
			return `${account.read} of ${mailCount(Math.min(account.total, LIMIT))} read`;
	}
}

/** Newest first; over the limit the oldest go, except those ticked. */
function newest(mails, isTicked) {
	const sorted = mails.toSorted((one, other) => Date.parse(other.date) - Date.parse(one.date));
	for (let i = sorted.length - 1; i >= 0 && sorted.length > LIMIT; i--) {
		if (!isTicked(sorted[i])) {
			sorted.splice(i, 1);
		}
	}
	return sorted;
}

/**
 * How the lines shown become the wanted ones without moving any that stays (its focus and place on the screen).
 * @returns {gone, added: [{line, before}]}: added in this order, before a line that stays, or null: at the end
 */
export function placed(shown, wanted) {
	const stays = new Set(shown.filter(line => wanted.includes(line)));
	return {
		gone: shown.filter(line => !stays.has(line)),
		added: wanted.map((line, index) => ({ line, before: wanted.slice(index).find(next => stays.has(next)) ?? null }))
			.filter(({ line }) => !stays.has(line)),
	};
}

/** One request answered with JSON as a whole. */
async function asked(fetch, url, options) {
	const answer = await sent(fetch, url, options);
	try {
		return answer.state === 'ok' ? { state: 'ok', body: await answer.response.json() } : answer;
	} catch {
		return { state: 'error', status: 0 };
	}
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
	if (answer.state === 'broken') {
		return 'The connection broke off: some mails may be missing. Search again.';
	}
	return `Error (${answer.status === 0 ? 'no answer from the server' : answer.status}).`;
}

/** f20 (D2): when every chosen mail was imported, back to the inbox at once; otherwise the results stay to be read. */
export function backToInbox(results) {
	return results.length > 0 && results.every(({ result }) => result === 'imported');
}
