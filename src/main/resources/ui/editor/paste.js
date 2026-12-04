// f18 step 3: pasting HTML as Markdown in the editor of Markdown files. All decisions are here (tested); the page
// (page.js) only connects them to the switch and the text field.
// Tests: src/test/js/paste.test.mjs (node --test).
import { SCRIPT, send } from './editor.js';

/** D4: where the browser keeps the switch's last state. */
export const PASTE_SETTING = 'mizoine.editor.paste';

/** D4: the switch only in the editor of Markdown files. */
export function offersHtmlPaste(language) {
	return language === 'markdown';
}

/** D4: 'html' only when chosen before; storage that is switched off (some private windows) means Text. */
export function pasteMode(storage) {
	try {
		return storage.getItem(PASTE_SETTING) === 'html' ? 'html' : 'text';
	} catch {
		return 'text';
	}
}

export function keepPasteMode(storage, mode) {
	try {
		storage.setItem(PASTE_SETTING, mode);
	} catch {
		// not kept: the switch still works for this page
	}
}

/**
 * What a paste is: 'text' (the browser pastes, as always), 'no-html' (HTML mode, but the clipboard holds none: the
 * browser pastes the text, and the editor says why), or 'html' (converted; the text kept for a failure).
 * @param clipboard the paste event's DataTransfer
 */
export function pasteOf(mode, clipboard) {
	if (mode !== 'html') {
		return { kind: 'text' };
	}
	const html = clipboard ? clipboard.getData('text/html') : '';
	return html.trim() ? { kind: 'html', html, text: clipboard.getData('text/plain') } : { kind: 'no-html' };
}

const REFUSED = { 401: 'login', 403: 'login', 413: 'too-large' };

/** D2: the HTML to the server's converter (f18 step 2); no CSRF token needed (D5). */
export async function toMarkdown(fetch, html) {
	const response = await send(fetch, '/.markdown', {
		method: 'POST',
		headers: { 'Content-Type': 'text/html;charset=UTF-8', Accept: 'text/markdown', ...SCRIPT },
		body: html,
	});
	if (response.ok) {
		return { state: 'converted', markdown: await response.text() };
	}
	return { state: REFUSED[response.status] ?? 'error', status: response.status };
}

const FALLBACK = {
	login: 'Not logged in: pasted as text.',
	'too-large': 'Too large to convert: pasted as text.',
	'no-html': 'No HTML in the clipboard: pasted as text.',
};

/**
 * What goes in at the cursor, and what the editor says. The Markdown without its last line breaks, so a word pasted
 * into a line stays in it. A failure pastes the text instead; for 'no-html' the browser has pasted it already (null).
 */
export function pasted(result, text) {
	if (result.state === 'converted') {
		return { insert: result.markdown.replace(/\n+$/, ''), message: 'Pasted as Markdown.' };
	}
	if (result.state === 'no-html') {
		return { insert: null, message: FALLBACK['no-html'] };
	}
	const why = result.status === 0 ? 'no answer from the server' : result.status;
	return { insert: text, message: FALLBACK[result.state] ?? `Not converted (${why}): pasted as text.` };
}
