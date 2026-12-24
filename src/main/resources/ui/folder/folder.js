// The folder page's logic (DEV.md steps 71–73), without the page: names, requests and their answers are decided
// here. It uses only the public file API on the files' own URLs, as curl and the editor do.
// Tests: src/test/js/folder.test.mjs (node --test).
import { SCRIPT, send, textFormat } from '../editor/editor.js';
import { localTime } from '../dates.js';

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
 * Steps 73, 36d (D92), 93: what was typed for Move: a name stays in the folder; a path moves, relative to the folder
 * or from the repository root ('/…'), never out of the repository. Shown resolved ({@code label}) before it is sent.
 * @param folderUrl this folder's URL, encoded, ending with '/' (its first segment is the repository)
 * @returns {{skip: true} | {error: string} | {destination: string, label: string, moves: boolean}}
 */
export function moveTarget(folderUrl, current, typed, folder) {
	const [repository, ...here] = folderUrl.split('/').filter(Boolean).map(decode);
	const text = typed.normalize('NFC');
	const fromRoot = text.startsWith('/');
	const steps = (fromRoot ? text.slice(1) : text).replace(folder ? /\/+$/ : /$^/, '').split('/');
	const resolved = resolve(fromRoot ? [] : here, steps, folder);
	return 'error' in resolved ? resolved : target(repository, here, resolved.names, current, folder);
}

/**
 * Step 93 (D126): Rename in its dialog takes a name only (a move is Move), checked while typing.
 * @returns {{error: string} | {unchanged: true} | {destination: string, hint: string}}
 */
export function renameCheck(folderUrl, current, typed, folder) {
	const checked = folder ? checkFolderName(typed) : checkName(typed);
	// f30 (D5): of a path only the last folder is renamed
	const above = current.split('/');
	const name = above.pop();
	const parentUrl = folderUrl + above.map(step => `${encodeURIComponent(step)}/`).join('');
	return 'error' in checked ? checked : asChecked(moveTarget(parentUrl, name, checked.name, folder), () => '');
}

/**
 * Step 93: Move in its dialog: a path (step 36d's rules), shown resolved while typing.
 * @returns {{error: string} | {unchanged: true} | {destination: string, hint: string}}
 */
export function moveCheck(folderUrl, current, typed, folder) {
	return asChecked(moveTarget(folderUrl, current, typed, folder),
		target => target.moves ? `Moves to ${target.label}` : `Stays here, renamed to ${target.label.split('/').at(folder ? -2 : -1)}`);
}

function asChecked(target, hint) {
	if ('error' in target) {
		return target;
	}
	return 'skip' in target ? { unchanged: true } : { destination: target.destination, hint: hint(target) };
}

/**
 * Step 93: what the dialog shows for a check: its text, whether it is a refusal, whether OK can make the change.
 * @param refusal what the server said to the change just tried: shown until the next typing
 */
export function dialogState(said, refusal = '') {
	return { text: refusal || (said.error ?? said.hint ?? ''), refused: refusal !== '' || 'error' in said,
		ready: !('error' in said || 'unchanged' in said) };
}

/** Step 93: the item at {@code url} by its path below this folder (the page opens there, if it shows it), else ''. */
export function itemHere(folderUrl, url) {
	const rest = url.startsWith(folderUrl) ? url.slice(folderUrl.length).replace(/\/$/, '') : '';
	return decodeURIComponent(rest);
}

/** Step 93: the item named in the page's address ({@code #…}), else ''; also for one that cannot be decoded. */
export function itemAsked(hash) {
	try {
		return decodeURIComponent(hash.slice(1));
	} catch {
		return '';
	}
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

/** Nothing to do for the same name in the same folder ({@code current} may be a path, f30); else the destination, and whether it leaves the folder. */
function target(repository, here, typed, current, folder) {
	const now = [...here, ...current.replace(/\/$/, '').split('/')];
	const same = (a, b) => a.normalize('NFC') === b.normalize('NFC');
	// a folder on the way keeps its name as stored, which may be another form of the typed one (D78)
	const names = typed.map((name, i) => i < Math.min(typed.length - 1, now.length)
		&& now.slice(0, i + 1).every((stored, j) => same(stored, typed[j])) ? now[i] : name);
	const moves = names.length !== now.length || now.slice(0, -1).some((name, i) => names[i] !== name);
	if (!moves && same(names.at(-1), now.at(-1))) {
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
 * @param replace asks the user, with the checked name, whether to replace the file of that name (also later: a promise)
 * @returns {Promise<{name: string, result: {state: string}}>}
 */
export async function uploadOne(actions, name, body, replace) {
	const checked = checkName(name);
	if ('error' in checked) {
		return { name, result: { state: 'refused', error: checked.error } };
	}
	const first = await actions.upload(checked.name, body);
	const result = first.state === 'exists' && await replace(checked.name) ? await actions.upload(checked.name, body, true) : first;
	return { name: checked.name, result };
}

/** Whether the listing changed, and so reloads. */
export function reloads(result) {
	return ['uploaded', 'replaced', 'renamed', 'deleted'].includes(result.state);
}

/**
 * How uploads ended.
 * @param {{name: string, result: {state: string}}[]} results
 * @returns {{changed: boolean, complete: boolean}} changed: the folder is to be shown anew; complete: everything went
 *     in, nothing left to read
 */
export function uploadsEnd(results) {
	return { changed: results.some(({ result }) => reloads(result)),
		complete: results.every(({ result }) => reloads(result)) };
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

/**
 * Step 80 (D105–D107): the selected inbox items into this folder, one move each (step 41), never overwriting (D30);
 * an item refused there stays in the inbox and the others go on. Optionally into a new folder here, created first
 * (only if nothing has that name). One item alone may get a new name on the way. Names are checked before anything
 * is sent.
 * @param inbox the inbox's {@link FolderActions}; here: this folder's
 * @param hereUrl this folder's URL, encoded, ending with '/'
 * @param items the selected items, from {@link FolderActions#list}
 * @param newFolder a name for a new folder here, or '' for none
 * @param rename the new name for a single item, or null / '' to keep its name
 * @returns {Promise<{state: 'moved', url: string, results: {name: string, result: {state: string}}[]}
 *     | {state: string, error?: string}>} url: where the items went
 */
export async function moveFromInbox(inbox, here, hereUrl, items, newFolder, rename) {
	const checked = checkMove(items, newFolder, rename);
	if ('error' in checked) {
		return { state: 'refused', error: checked.error };
	}
	const place = await placeFor(here, hereUrl, checked.folder);
	if (place.state !== 'created') {
		return place;
	}
	const results = [];
	for (const [index, item] of items.entries()) {
		const name = checked.names[index];
		const destination = place.url + encodeURIComponent(name) + (item.folder ? '/' : '');
		results.push({ name, result: await inbox.rename(item.name, destination, item.folder) });
	}
	return { state: 'moved', url: place.url, results };
}

/** Everything typed, checked before anything is sent: the items' names where they go, and the new folder's. */
function checkMove(items, newFolder, rename) {
	if (items.length === 0) {
		return { error: 'Select what to move here.' };
	}
	const folderName = newFolder.trim();
	const checked = [folderName === '' ? { name: null } : checkFolderName(folderName), ...newNames(items, rename?.trim())];
	const refused = checked.find(one => 'error' in one);
	return refused ?? { folder: checked[0].name, names: checked.slice(1).map(one => one.name) };
}

/** Where the items go: here, or a new folder here, created first and never over an existing name. */
async function placeFor(here, hereUrl, folder) {
	if (folder === null) {
		return { state: 'created', url: hereUrl };
	}
	const created = await here.createFolder(folder);
	return created.state === 'exists'
		? { state: 'refused', error: `A folder or file named ${folder} exists here already: nothing moved.` } : created;
}

/** Each item's name where it goes: its own, or for a single item the new one typed, checked as a file or folder. */
function newNames(items, rename) {
	if (items.length === 1 && rename) {
		return [items[0].folder ? checkFolderName(rename) : checkName(rename)];
	}
	return items.map(item => ({ name: item.name }));
}

const KB = 1024;

/**
 * A size as the folder page shows it (36e, FileSizes.words on the server): bytes, then KB, then MB with one decimal;
 * also the Mail dialog's (f15 step 112).
 */
export function size(bytes) {
	if (bytes < KB) {
		return `${bytes} B`;
	}
	return bytes < KB * KB ? `${Math.round(bytes / KB)} KB` : `${(bytes / (KB * KB)).toFixed(1)} MB`;
}

/** Step 80: an inbox item's details as the folder page shows them (36e): kind, size in KB, last change. */
export function describe(item) {
	const parts = [];
	if (item.kind) {
		parts.push(item.kind);
	}
	if (item.size !== undefined) {
		parts.push(size(item.size));
	}
	if (item.modified) {
		parts.push(localTime(item.modified));
	}
	return parts.join(' · ');
}

/**
 * f17 (D1), f28 step 3 (D10): what a file can be unpacked as, into a folder of its own: 'mail', 'picture' or 'pdf'; null
 * for anything else. By its ending: the server reads the file and says if it is not what its name claims.
 */
export function unpacks(name) {
	if (/.\.eml$/i.test(name)) {
		return 'mail';
	}
	if (/.\.pdf$/i.test(name)) {
		return 'pdf';
	}
	return /.\.(jpe?g|png|gif|webp|hei[cf]|tiff?|bmp)$/i.test(name) ? 'picture' : null;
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

/** Step 92 (D120): the form open after a click on the action that opens {@code clicked}: one at a time; a second click closes it. */
export function opened(current, clicked) {
	return current === clicked ? null : clicked;
}

/** Step 92: the search for a tag in its repository ("#tag"), as the server links it. */
export function tagSearchUrl(search, tag) {
	return `${search}?q=${encodeURIComponent(`#${tag}`).replaceAll('%3A', ':')}`;
}

/**
 * Step 91 (D131): a button is busy while its work (a request) runs: disabled, its icon a spinner; a click on a busy
 * button does nothing, so nothing is sent twice. Afterwards, even after a failure, it is as before.
 * @returns the work's result, or undefined when the button was busy already
 */
export async function whileBusy(button, work) {
	if (button.disabled) {
		return undefined;
	}
	const shown = button.querySelector('i');
	const icon = shown.className;
	button.disabled = true;
	button.classList.add('busy');
	shown.className = 'fa-solid fa-spinner';
	try {
		return await work();
	} finally {
		button.disabled = false;
		button.classList.remove('busy');
		shown.className = icon;
	}
}

/**
 * Step 103 (D132, D133): Update previews: starts the job that makes the folder's missing previews, then asks for its
 * state every second until it is done. Each state is told as it comes.
 * @param fetch the browser's fetch (a stand-in in the tests)
 * @param url the folder's thumbnails address (POST starts the job; its state is at the answer's Location)
 * @param wait a pause of the given milliseconds
 * @param told called with each state as it comes, and with the error
 * @returns the last state of the job, or {state: 'error', status} (0: no answer)
 */
export async function makePreviews(fetch, url, wait, told) {
	const asked = async (address, options) => {
		try {
			const response = await fetch(address, options);
			return response.ok ? { job: await response.json(), response } : { error: { state: 'error', status: response.status } };
		} catch {
			return { error: { state: 'error', status: 0 } };
		}
	};
	let answer = await asked(url, { method: 'POST', headers: { 'Content-Type': 'application/json', Accept: 'application/json' } });
	const address = answer.response?.headers.get('Location');
	while (!answer.error) {
		told(answer.job);
		if (answer.job.state === 'done') {
			return answer.job;
		}
		await wait(1000);
		answer = await asked(address, { headers: { Accept: 'application/json' } });
	}
	told(answer.error);
	return answer.error;
}

/** Step 103: what the page's notice says about a thumbnail job, and in which colour (kind). */
export function previewsSaid(job) {
	if (job.state === 'error') {
		const detail = job.status === 0 ? 'no answer from the server' : job.status;
		return { text: `Previews could not be made (${detail}).`, kind: 'refused' };
	}
	if (job.state === 'queued') {
		return { text: 'Previews: waiting for other jobs …', kind: '' };
	}
	if (job.state !== 'done') {
		return { text: `Previews: ${job.done} of ${job.total} …`, kind: '' };
	}
	return job.failed.length === 0 ? { text: 'Previews made.', kind: 'done' }
		: { text: `Previews made, none for: ${job.failed.join(', ')}.`, kind: 'refused' };
}

/** What the folder page does in one folder: each action one request of the file API. */
/** f21 step 3: what the lightbox says when the large image is not there (made by Update previews, D4). */
export const NO_LARGE_VIEW = 'No large view yet: Update previews makes it.';

/** f21: a plain click on a thumbnail opens the lightbox; with a key held or another button, the link opens the file. */
export function opensLightbox(event) {
	return event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey;
}

/**
 * f21: the pages of one document, from the links of its line of thumbnails (each `{ href, image }`, the image an
 * <img>): those with a large image (`data-large`), in order.
 */
export function lightboxPages(links) {
	return links.filter(link => link.image.dataset.large).map(link => ({
		file: link.href, small: link.image.src, large: link.image.dataset.large, alt: link.image.alt,
	}));
}

/** f21: the previous (-1) or next (+1) page, stopping at the ends. */
export function steppedPage(index, total, step) {
	return Math.min(total - 1, Math.max(0, index + step));
}

/** f21: where the lightbox is ("Page 3 of 12", nothing for a single page), and that the large image is missing. */
export function pageSaid(index, total, noLargeView) {
	return [total > 1 ? `Page ${index + 1} of ${total}` : '', noLargeView ? NO_LARGE_VIEW : '']
		.filter(Boolean).join(' · ');
}

const LIGHTBOX_KEYS = { ArrowLeft: -1, ArrowRight: 1 };

/** f21: ← back, → on; 0 for every other key (Esc closes the dialog by itself). */
export function lightboxKey(key) {
	return LIGHTBOX_KEYS[key] ?? 0;
}

/** The least distance a finger moves sideways for a swipe, in CSS pixels. */
const SWIPE = 50;

/** f21: a swipe to the left goes on (+1), to the right back (-1); short or mostly upright moves are none (0). */
export function swiped(start, end) {
	const across = end.x - start.x;
	if (Math.abs(across) <= SWIPE || Math.abs(across) <= Math.abs(end.y - start.y)) {
		return 0;
	}
	return across < 0 ? 1 : -1;
}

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

	/** @param name also a path (f30) */
	fileUrl(name) {
		return this.#folderUrl + name.split('/').map(encodeURIComponent).join('/');
	}

	/** f16 (D5): the same actions in a folder below this one, named step by step. */
	within(names) {
		return new FolderActions(this.#folderUrl + names.map(name => `${encodeURIComponent(name)}/`).join(''),
			this.#fetch, this.#csrf);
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

	/**
	 * Step 80: this folder's subfolders and files with their details (36e), as items to move; its own tags file is
	 * none (it holds the folder's tags).
	 * @returns {Promise<{state: 'loaded', items: {name: string, folder: boolean, size?: number, modified?: string,
	 *     kind?: string}[]} | {state: string}>}
	 */
	async list() {
		const response = await send(this.#fetch, this.#folderUrl, { headers: { ...SCRIPT, Accept: 'application/json' } });
		if (!response.ok) {
			return result(response, ANSWERS);
		}
		const listing = await response.json();
		const item = (name, folder) => ({ name, folder, ...listing.details[name] });
		return { state: 'loaded', items: [...listing.folders.map(name => item(name, true)),
			...listing.files.filter(name => name !== TAGS_FILE).map(name => item(name, false))] };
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

	/**
	 * f17 step 5 (D1), f28 step 3: a mail, picture or PDF unpacked into a new folder beside it; the folder's address,
	 * or the server's reason (a folder of that name, not unpackable, too large).
	 */
	async unpack(name) {
		const response = await send(this.#fetch, this.fileUrl(name) + '?unpack', {
			method: 'POST',
			headers: this.#headers({ 'Content-Type': 'application/json' }),
		});
		if (response.status === 201) {
			return { state: 'unpacked', url: (await response.json()).url };
		}
		if ([400, 409, 413, 500].includes(response.status)) {
			const reason = await response.json().then(body => body?.message, () => undefined);
			if (reason) {
				return { state: 'refused', error: reason };
			}
		}
		return result(response, ANSWERS);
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
