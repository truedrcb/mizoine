// f16: files and folders dropped onto a folder page (D1–D5), without the page: what is read, what is uploaded where,
// and what is left out are decided here. The upload is Upload's (f07 D77): one PUT per file, never over a file
// without asking. Tests: src/test/js/drop.test.mjs (node --test).
import { checkFolderName, checkName, reloads, uploadOne } from './folder.js';

/** D5: more files than this are asked about first. */
export const MANY = 100;

/**
 * The dropped items, read from the browser's entries ({@code DataTransferItem.webkitGetAsEntry()}): a file, or a
 * folder with everything in it (D3).
 * @returns {Promise<({name: string, file: File} | {name: string, folder: Array} | {name: string, error: string})[]>}
 */
export async function readDropped(entries) {
	return Promise.all(entries.map(entry => entry.isDirectory ? readFolder(entry) : readFile(entry)));
}

function readFile(entry) {
	return new Promise(done => entry.file(file => done({ name: entry.name, file }),
		() => done({ name: entry.name, error: 'could not be read' })));
}

async function readFolder(entry) {
	const reader = entry.createReader();
	const entries = [];
	try {
		// the browser gives a folder's entries in batches, until an empty one
		for (let batch = await nextBatch(reader); batch.length > 0; batch = await nextBatch(reader)) {
			entries.push(...batch);
		}
	} catch {
		return { name: entry.name, error: 'could not be read' };
	}
	return { name: entry.name, folder: await readDropped(entries) };
}

function nextBatch(reader) {
	return new Promise((done, failed) => reader.readEntries(done, failed));
}

/**
 * D5: what is made and uploaded where, and what is left out with its reason. Folders come before what is in them.
 * @returns {{top: string[], folders: string[][], files: {path: string[], file: File}[], left: {name: string, reason: string}[]}}
 */
export function dropPlan(items) {
	const plan = { top: items.map(item => item.name), folders: [], files: [], left: [] };
	add(plan, [], items);
	return plan;
}

function add(plan, here, items) {
	for (const item of items) {
		const folder = 'folder' in item;
		const reason = refused(item, folder);
		if (reason) {
			plan.left.push({ name: [...here, item.name].join('/') + (folder ? '/' : ''), reason });
			continue;
		}
		const path = [...here, (folder ? checkFolderName : checkName)(item.name).name];
		if (folder) {
			plan.folders.push(path);
			add(plan, path, item.folder);
		} else {
			plan.files.push({ path, file: item.file });
		}
	}
}

/** Why an item is left out (a folder with all in it), or nothing. */
function refused(item, folder) {
	if ('error' in item) {
		return `${item.error}.`;
	}
	if (item.name.startsWith('.')) {
		return 'hidden: left out.';
	}
	const checked = (folder ? checkFolderName : checkName)(item.name);
	return 'error' in checked ? checked.error : null;
}

/** D5: whether to ask before so many files. */
export function asksFirst(plan) {
	return plan.files.length > MANY;
}

/**
 * D4, D5: the folders first (New folder's request; one that exists is used as it is), then the files one by one, as
 * Upload; then what was left out.
 * @param replace asks the user whether to replace the file of that name (as Upload)
 * @param uploading told before each file: its path, its number and how many there are
 * @returns {Promise<{changed: boolean, complete: boolean, results: {name: string, result: {state: string}}[]}>}
 *     changed: the folder is to be shown anew; complete: everything went in, nothing left to read
 */
export async function uploadDropped(actions, plan, replace, uploading = () => {}) {
	const { made, failed, results } = await makeFolders(actions, plan.folders);
	for (const [index, { path, file }] of plan.files.entries()) {
		const name = path.join('/');
		if (below(failed, path)) {
			results.push({ name, result: { state: 'refused', error: 'Not uploaded: its folder could not be made.' } });
			continue;
		}
		uploading(name, index + 1, plan.files.length);
		const { result } = await uploadOne(actions.within(path.slice(0, -1)), path.at(-1), file, replace);
		results.push({ name, result });
	}
	results.push(...plan.left.map(({ name, reason }) => ({ name, result: { state: 'refused', error: reason } })));
	return { changed: made || results.some(({ result }) => reloads(result)),
		complete: results.every(({ result }) => reloads(result)), results };
}

/**
 * D5: the folders, each before what is in it; one that exists is used as it is. Below a folder that could not be
 * made nothing is tried.
 * @returns {Promise<{made: boolean, failed: string[][], results: {name: string, result: {state: string}}[]}>}
 */
async function makeFolders(actions, folders) {
	const made = { made: false, failed: [], results: [] };
	for (const path of folders) {
		if (below(made.failed, path)) {
			continue;
		}
		const result = await actions.within(path.slice(0, -1)).createFolder(path.at(-1));
		made.made ||= result.state === 'created';
		if (result.state !== 'created' && result.state !== 'exists') {
			made.failed.push(path);
			made.results.push({ name: `${path.join('/')}/`, result });
		}
	}
	return made;
}

/** Whether the path is one of the folders, or in one of them. */
function below(folders, path) {
	return folders.some(folder => folder.every((name, i) => path[i] === name));
}
