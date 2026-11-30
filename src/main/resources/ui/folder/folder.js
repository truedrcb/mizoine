// The folder page's logic (DEV.md steps 71–73), without the page: names, requests and their answers are decided
// here. It uses only the public file API on the files' own URLs, as curl and the editor do.
// Tests: src/test/js/folder.test.mjs (node --test).
import { SCRIPT, send, textFormat } from '../editor/editor.js';

/** The name of the tags file: the one name starting with "." that is not hidden (D81). */
const TAGS_FILE = '.tags';

/**
 * A name typed or picked in the browser: normalised to NFC (D78), then checked by the server's rules (D3, D81),
 * so that nothing is sent that the server would refuse anyway.
 * @returns {{name: string} | {error: string}}
 */
export function checkName(input) {
	const name = input.normalize('NFC');
	if (name === '') {
		return { error: 'Write a name.' };
	}
	if (/[/\\\u0000-\u001f]/.test(name)) {
		return { error: 'A name cannot contain / or \\.' };
	}
	if (name.includes('%')) {
		return { error: 'A name cannot contain %.' };
	}
	if (name.startsWith('.') && name !== TAGS_FILE) {
		return { error: 'A name cannot start with "." (hidden).' };
	}
	return { name };
}

/** Step 71 (D76): a new file is created to be edited, so it must be a known text format (D73). */
export function checkNewFileName(input, formats) {
	const checked = checkName(input);
	if ('error' in checked || textFormat(formats, checked.name) !== null) {
		return checked;
	}
	return { error: `Not a text format: ${checked.name} cannot be edited here. Upload it instead.` };
}

/** Step 36c (D81): a folder name follows the file rules, and is never .tags (it would hide its folder's tags). */
export function checkFolderName(input) {
	const checked = checkName(input);
	return 'name' in checked && checked.name === TAGS_FILE ? { error: 'A folder cannot be named .tags.' } : checked;
}

const decode = segment => decodeURIComponent(segment);

/**
 * Steps 73, 36d (D92): what was typed for Rename: a name stays in the folder; a path moves, relative to the folder
 * or from the repository root ('/…'), never out of the repository. Shown resolved ({@code label}) before it is sent.
 * @param folderUrl this folder's URL, encoded, ending with '/' (its first segment is the repository)
 * @returns {{skip: true} | {error: string} | {destination: string, label: string, moves: boolean}}
 */
export function moveTarget(folderUrl, current, typed, folder) {
	if (typed === null) {
		return { skip: true };
	}
	const [repository, ...here] = folderUrl.split('/').filter(Boolean).map(decode);
	const text = typed.normalize('NFC');
	const fromRoot = text.startsWith('/');
	const steps = (fromRoot ? text.slice(1) : text).replace(folder ? /\/+$/ : /$^/, '').split('/');
	const resolved = resolve(fromRoot ? [] : here, steps, folder);
	return 'error' in resolved ? resolved : target(repository, here, resolved.names, current, folder);
}

/**
 * Rename from what the user typed (steps 73, 36d): a refused name says why; nothing to do (cancelled, the same name)
 * is null; a move out of the folder only after the user said yes to its resolved place.
 * @param confirm asks the user with the place shown ({@code notes/archive/plan.md}); true to go on
 */
export async function renameBy(actions, folderUrl, name, typed, folder, confirm) {
	const target = moveTarget(folderUrl, name, typed, folder);
	if ('error' in target) {
		return { state: 'refused', error: target.error };
	}
	if ('skip' in target || (target.moves && !confirm(target.label))) {
		return null;
	}
	return actions.rename(name, target.destination, folder);
}

/** Walks the typed steps from {@code start}: '..' goes up (never above the repository), every name is checked. */
function resolve(start, steps, folder) {
	const names = [...start];
	for (const [index, step] of steps.entries()) {
		const last = index === steps.length - 1;
		if (step === '..') {
			if (names.length === 0) {
				return { error: 'Not inside this repository.' };
			}
			names.pop();
		} else if (step !== '.' || last) {
			// every step but a file's last one is a folder: never .tags (D81)
			const checked = !last || folder ? checkFolderName(step) : checkName(step);
			if ('error' in checked) {
				return checked;
			}
			names.push(checked.name);
		}
	}
	return { names };
}

/** Nothing to do for the same name in the same folder; else the destination, and whether it leaves the folder. */
function target(repository, here, names, current, folder) {
	const moves = names.length !== here.length + 1 || here.some((name, i) => names[i] !== name);
	if (!moves && names.at(-1) === current.normalize('NFC').replace(/\/$/, '')) {
		return { skip: true };
	}
	const suffix = folder ? '/' : '';
	return {
		destination: `/${encodeURIComponent(repository)}/${names.map(encodeURIComponent).join('/')}${suffix}`,
		label: `${repository}/${names.join('/')}${suffix}`,
		moves,
	};
}

/**
 * Step 72 (D77): one picked file: its name checked; an existing name replaced only if the user says yes.
 * @param replace asks the user, with the checked name, whether to replace the file of that name
 * @returns {Promise<{name: string, result: {state: string}}>}
 */
export async function uploadOne(actions, name, body, replace) {
	const checked = checkName(name);
	if ('error' in checked) {
		return { name, result: { state: 'refused', error: checked.error } };
	}
	const first = await actions.upload(checked.name, body);
	const result = first.state === 'exists' && replace(checked.name) ? await actions.upload(checked.name, body, true) : first;
	return { name: checked.name, result };
}

/** Whether the listing changed, and so reloads. */
export function reloads(result) {
	return ['uploaded', 'replaced', 'renamed', 'deleted'].includes(result.state);
}

/**
 * Step 36f: the list with one more tag ({@code #} as typed for a hashtag, case kept, compared without case); the
 * server checks it and keeps one value per key (D66, D67).
 */
export function withTag(tags, typed) {
	const tag = typed.trim().replace(/^#/, '');
	return tag === '' || tags.some(existing => existing.toLowerCase() === tag.toLowerCase()) ? tags : [...tags, tag];
}

export function withoutTag(tags, tag) {
	return tags.filter(existing => existing !== tag);
}

/**
 * Step 36g (D95): the QR code as one SVG path of its dark modules, with a quiet zone of four modules; drawn as
 * elements, never as a data: image (the CSP allows only Mizoine's own images).
 * @param code a made QR code of the vendored library ({@code getModuleCount}, {@code isDark})
 * @returns {{size: number, path: string}} the view box's size in modules and the path's data
 */
export function qrPath(code) {
	const count = code.getModuleCount();
	let path = '';
	for (let row = 0; row < count; row++) {
		for (let column = 0; column < count; column++) {
			if (code.isDark(row, column)) {
				path += `M${column + 4} ${row + 4}h1v1h-1z`;
			}
		}
	}
	return { size: count + 8, path };
}

/** The editor of a file (D28): the file's URL path as the one parameter. */
export function editorUrl(fileUrl) {
	return '/ui/editor.html?file=' + encodeURIComponent(fileUrl);
}

const ANSWERS = { 401: 'login', 403: 'login', 404: 'not-found', 409: 'conflict' };
const CREATE_RESULTS = { ...ANSWERS, 412: 'exists' };
const UPLOAD_RESULTS = { ...ANSWERS, 201: 'uploaded', 204: 'replaced', 412: 'exists', 413: 'too-large' };
const RENAME_RESULTS = { ...ANSWERS, 201: 'renamed', 412: 'exists' };
const DELETE_RESULTS = { ...ANSWERS, 204: 'deleted' };
/** A folder with content is never deleted (D15). */
const DELETE_FOLDER_RESULTS = { ...DELETE_RESULTS, 409: 'not-empty' };

function result(response, states) {
	const state = states[response.status];
	return state ? { state } : { state: 'error', status: response.status };
}

/** What the folder page does in one folder: each action one request of the file API. */
export class FolderActions {

	#folderUrl;
	#fetch;
	#csrf;

	/**
	 * @param folderUrl the folder's URL path, encoded, ending with '/'
	 * @param csrf gives the CSRF token for a write (D27)
	 */
	constructor(folderUrl, fetch, csrf) {
		this.#folderUrl = folderUrl;
		this.#fetch = fetch;
		this.#csrf = csrf;
	}

	fileUrl(name) {
		return this.#folderUrl + encodeURIComponent(name);
	}

	#headers(more) {
		const token = this.#csrf();
		return { ...SCRIPT, ...more, ...(token ? { 'X-XSRF-TOKEN': token } : {}) };
	}

	/** Step 71 (D76): an empty file, only if nothing has that name yet (If-None-Match: *). */
	async createFile(name) {
		const url = this.fileUrl(name);
		const response = await send(this.#fetch, url, {
			method: 'PUT',
			headers: this.#headers({ 'Content-Type': 'text/plain;charset=UTF-8', 'If-None-Match': '*' }),
			body: '',
		});
		return response.status === 201 ? { state: 'created', url } : result(response, CREATE_RESULTS);
	}

	/**
	 * Step 72 (D77): a file from the picker, as is. Only if nothing has that name yet (If-None-Match: *), unless the
	 * user said to replace it.
	 */
	async upload(name, body, replace = false) {
		const response = await send(this.#fetch, this.fileUrl(name), {
			method: 'PUT',
			headers: this.#headers(replace ? {} : { 'If-None-Match': '*' }),
			body,
		});
		return result(response, UPLOAD_RESULTS);
	}

	/** Step 36f: this folder's own tags and their version, for a change with If-Match (D13). */
	async loadTags() {
		const response = await send(this.#fetch, this.#folderUrl + '?tags', { headers: { ...SCRIPT, Accept: 'application/json' } });
		return response.ok ? { state: 'loaded', tags: (await response.json()).tags, version: response.headers.get('ETag') }
			: result(response, ANSWERS);
	}

	/** Step 36f: replaces the tags (step 63); only if unchanged since {@code version} was read (none: no tags yet). */
	async saveTags(tags, version) {
		const response = await send(this.#fetch, this.#folderUrl + '?tags', {
			method: 'PUT',
			headers: this.#headers({ 'Content-Type': 'application/json', ...(version ? { 'If-Match': version } : {}) }),
			body: JSON.stringify(tags),
		});
		if (response.ok) {
			return { state: 'saved', tags: (await response.json()).tags, version: response.headers.get('ETag') };
		}
		if (response.status === 400) {
			return { state: 'refused', error: (await response.json()).message };
		}
		return response.status === 412 ? { state: 'changed' } : result(response, ANSWERS);
	}

	/** Step 36f (D94): the tags in use in this repository as suggestions; none where search is off or no index. */
	async tagsInUse() {
		const repository = this.#folderUrl.split('/')[1];
		const response = await send(this.#fetch, `/${repository}/.tags/`, { headers: { ...SCRIPT, Accept: 'application/json' } });
		return response.ok ? (await response.json()).tags.map(count => count.tag) : [];
	}

	/** Step 36g (D95): an upload link for this folder (step 77): files from a phone without login, for 15 minutes. */
	async createUploadLink() {
		const response = await send(this.#fetch, this.#folderUrl + '?upload-link', {
			method: 'POST',
			headers: this.#headers({ 'Content-Type': 'application/json' }),
			body: '{}',
		});
		if (response.status === 201) {
			const link = await response.json();
			return { state: 'created', url: link.url, expires: link.expires };
		}
		return result(response, { ...ANSWERS, 409: 'no-public-url', 429: 'too-many' });
	}

	/** Step 36c: an empty folder, only if nothing has that name yet; then it opens. */
	async createFolder(name) {
		const url = this.fileUrl(name) + '/';
		const response = await send(this.#fetch, url, { method: 'PUT', headers: this.#headers({ 'If-None-Match': '*' }) });
		return response.status === 201 ? { state: 'created', url } : result(response, CREATE_RESULTS);
	}

	/**
	 * Steps 73, 36d: a move (step 41) to {@code destination}, from {@link moveTarget}; an existing name is never
	 * overwritten (D30).
	 */
	async rename(name, destination, folder = false) {
		const response = await send(this.#fetch, this.fileUrl(name) + (folder ? '/' : ''), {
			method: 'POST',
			headers: this.#headers({ Destination: destination }),
		});
		return result(response, RENAME_RESULTS);
	}

	/** Steps 73, 36c: after the user said yes; a folder only when empty (D15). */
	async remove(name, folder = false) {
		const response = await send(this.#fetch, this.fileUrl(name) + (folder ? '/' : ''),
			{ method: 'DELETE', headers: this.#headers({}) });
		return result(response, folder ? DELETE_FOLDER_RESULTS : DELETE_RESULTS);
	}
}
