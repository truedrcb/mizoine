// The folder page (DEV.md steps 71–73): connects folder.js to the server's folder page. All decisions are in
// folder.js (tested); this file only shows them. Without JavaScript the page still lists and links everything.
import { csrfToken } from '../editor/editor.js';
import { checkNewFileName, editorUrl, FolderActions, renameBy, checkFolderName, reloads, uploadOne, withTag, withoutTag, qrPath, moveFromInbox, describe } from './folder.js';

const MESSAGES = {
	uploaded: 'uploaded.',
	replaced: 'replaced.',
	exists: 'A file of that name exists already: nothing changed.',
	'too-large': 'Too large for the server: not uploaded.',
	login: 'Not logged in: reload the page and log in.',
	'not-found': 'Not possible here.',
	conflict: 'The folder is gone, or a folder of that name is in the way.',
	'not-empty': 'The folder is not empty: only empty folders are deleted.',
	changed: 'The tags were changed meanwhile: reload the page.',
	'too-many': 'Too many open upload links: wait until some expire.',
	'no-public-url': 'This Mizoine has no public address set: no upload links.',
	renamed: 'moved here.',
	error: 'Error, nothing changed.',
};

function message(result) {
	if (result.state === 'refused') {
		return result.error;
	}
	const detail = result.status === 0 ? ' (no answer from the server)' : result.status ? ` (${result.status})` : '';
	return (MESSAGES[result.state] ?? MESSAGES.error) + detail;
}

async function textFormats() {
	try {
		const response = await fetch('/ui/editor/text-formats.json');
		return response.ok ? await response.json() : null;
	} catch {
		return null;
	}
}

/** Step 71 (D76): New file, the one way to create a file in the browser; then it opens in the editor. */
function newFile(form, actions, formats) {
	const status = form.querySelector('.status');
	form.addEventListener('submit', async event => {
		event.preventDefault();
		const checked = checkNewFileName(form.elements.name.value, formats);
		if ('error' in checked) {
			status.textContent = checked.error;
			return;
		}
		const result = await actions.createFile(checked.name);
		if (result.state === 'created') {
			window.location.assign(editorUrl(result.url));
		} else {
			status.textContent = message(result);
		}
	});
	form.hidden = false;
}

/**
 * Step 72 (D77): the picked files, one after the other, each with a line saying how it went. A name that exists is
 * replaced only after the user said yes; when all are done, the listing reloads.
 */
function upload(form, actions) {
	const input = form.elements.files;
	const lines = form.querySelector('.uploads');
	input.addEventListener('change', async () => {
		lines.replaceChildren();
		const done = [];
		for (const file of input.files) {
			const line = lines.appendChild(document.createElement('li'));
			line.textContent = `${file.name}: uploading …`;
			const { name, result } = await uploadOne(actions, file.name, file,
				checked => window.confirm(`${checked} exists already. Replace it?`));
			line.textContent = `${name}: ${message(result)}`;
			done.push(result);
		}
		input.value = '';
		if (done.some(reloads)) {
			window.location.reload();
		}
	});
	form.hidden = false;
}

/** An icon (Font Awesome, solid) for a button or menu; hidden from screen readers, which read the label. */
function icon(name) {
	const element = document.createElement('i');
	element.className = `fa-solid ${name}`;
	element.setAttribute('aria-hidden', 'true');
	return element;
}

/** A button showing only its icon; its label is its name for screen readers and its tooltip. */
function button(iconName, label, onClick) {
	const element = document.createElement('button');
	element.type = 'button';
	element.setAttribute('aria-label', label);
	element.title = label;
	element.append(icon(iconName));
	element.addEventListener('click', onClick);
	return element;
}

/**
 * Steps 73, 36c, 36d: Rename (also a path: a move, asked first) and Delete for each file and subfolder, behind one
 * "⋯" (on the phone too); the listing reloads after either.
 */
function renameAndDelete(item, actions, folderUrl, folder) {
	const name = folder ? item.dataset.folder : item.dataset.file;
	const status = document.createElement('span');
	status.className = 'status';
	status.setAttribute('role', 'status');
	const done = result => {
		if (reloads(result)) {
			window.location.reload();
		} else {
			status.textContent = message(result);
		}
	};
	const menu = document.createElement('details');
	menu.className = 'actions';
	const summary = menu.appendChild(document.createElement('summary'));
	summary.append(icon('fa-ellipsis'));
	summary.setAttribute('aria-label', `Actions for ${name}`);
	summary.title = 'Actions';
	menu.append(button('fa-pen', 'Rename', async () => {
		const result = await renameBy(actions, folderUrl, name,
			window.prompt(`New name for ${name}, or a path to move it:`, name), folder, label => window.confirm(`Move to ${label}?`));
		if (result) {
			done(result);
		}
	}), ' ', button('fa-trash-can', 'Delete', async () => {
		if (window.confirm(`Delete ${name}${folder ? '/' : ''}?`)) {
			done(await actions.remove(name, folder));
		}
	}));
	// a preview (steps 84–85): in its title line, not after its text
	(item.querySelector(':scope > .title') ?? item).append(' ', menu, ' ', status);
}

/** Step 83 (D115): a folder without description gets its README.md, created only if none exists, in the editor. */
function addDescription(button, actions) {
	const status = button.parentElement.querySelector('.status');
	button.addEventListener('click', async () => {
		const result = await actions.createFile('README.md');
		if (result.state === 'created') {
			window.location.assign(editorUrl(result.url));
		} else {
			status.textContent = message(result);
		}
	});
	button.hidden = false;
}

/**
 * Step 36f (D94): the folder's tags, each removable, one field to add (suggestions from the tags in use); every
 * change is saved at once with the version read, so a change elsewhere is never overwritten.
 */
async function tags(form, actions) {
	const list = form.querySelector('.tag-list');
	const status = form.querySelector('.status');
	const loaded = await actions.loadTags();
	if (loaded.state !== 'loaded') {
		return;
	}
	let current = { tags: loaded.tags, version: loaded.version };
	const save = async next => {
		// nothing new (an empty field, a tag it has): no write, so the version stays as other windows know it
		if (next === current.tags) {
			return;
		}
		const saved = await actions.saveTags(next, current.version);
		if (saved.state === 'saved') {
			current = saved;
			status.textContent = '';
			show();
		} else {
			status.textContent = message(saved);
		}
	};
	const show = () => list.replaceChildren(...current.tags.map(tag => {
		const chip = document.createElement('span');
		chip.className = 'tag';
		chip.append(tag, ' ', button('fa-xmark', `Remove tag ${tag}`, () => save(withoutTag(current.tags, tag))));
		return chip;
	}));
	form.addEventListener('submit', async event => {
		event.preventDefault();
		await save(withTag(current.tags, form.elements.tag.value));
		form.elements.tag.value = '';
	});
	show();
	form.querySelector('datalist').replaceChildren(...(await actions.tagsInUse()).map(tag => new Option(tag)));
	document.querySelector('p.tags')?.remove();
	form.hidden = false;
}

/** Step 36g (D95): an upload link for this folder, as a QR code to scan with the phone, and to copy. */
function phoneUpload(section, actions) {
	const status = section.querySelector('.status');
	const box = section.querySelector('.link');
	section.querySelector('button').addEventListener('click', async () => {
		const link = await actions.createUploadLink();
		if (link.state !== 'created') {
			status.textContent = message(link);
			return;
		}
		const { qrcode } = await import('../vendor/qrcode.mjs');
		const code = qrcode(0, 'M');
		code.addData(link.url);
		code.make();
		const { size, path } = qrPath(code);
		const svg = section.querySelector('svg');
		svg.setAttribute('viewBox', `0 0 ${size} ${size}`);
		const drawing = document.createElementNS('http://www.w3.org/2000/svg', 'path');
		drawing.setAttribute('d', path);
		svg.replaceChildren(drawing);
		const url = section.querySelector('.url');
		url.href = link.url;
		url.textContent = link.url;
		section.querySelector('.copy').onclick = () => navigator.clipboard?.writeText(link.url);
		section.querySelector('.expires').textContent = `Valid until ${new Date(link.expires).toLocaleTimeString()}, `
			+ 'for up to 10 files; no login needed.';
		status.textContent = '';
		box.hidden = false;
	});
	section.hidden = false;
}

/** Step 36c: New folder; then it opens. */
function newFolder(form, actions) {
	const status = form.querySelector('.status');
	form.addEventListener('submit', async event => {
		event.preventDefault();
		const checked = checkFolderName(form.elements.name.value);
		if ('error' in checked) {
			status.textContent = checked.error;
			return;
		}
		const result = await actions.createFolder(checked.name);
		if (result.state === 'created') {
			window.location.assign(result.url);
		} else {
			status.textContent = result.state === 'exists' ? 'A folder or file of that name exists already.' : message(result);
		}
	});
	form.hidden = false;
}

/**
 * Step 80 (D105–D107): "Move here from inbox": the inbox's items with checkboxes; the selected ones move here, or
 * into a new folder here; one alone may get a new name. Each result is said; then this folder (or the new one) opens.
 */
function fromInbox(section, here, folderUrl, fetchCsrf) {
	const inbox = new FolderActions(section.dataset.inbox, ...fetchCsrf);
	const dialog = section.querySelector('.dialog');
	const status = section.querySelector('.status');
	const items = dialog.querySelector('.items');
	const rename = dialog.querySelector('.rename');
	let listed = [];
	const selected = () => listed.filter((item, index) => items.children[index].querySelector('input').checked);
	const onChange = () => {
		const chosen = selected();
		rename.hidden = chosen.length !== 1;
		if (chosen.length === 1) {
			dialog.elements.rename.value = chosen[0].name;
		}
	};
	// the inbox as it is now: on opening, and after a move that left items there (the moved ones are gone)
	const load = async () => {
		const loaded = await inbox.list();
		if (loaded.state !== 'loaded') {
			status.textContent = message(loaded);
			return;
		}
		if (loaded.items.length === 0) {
			status.textContent = 'The inbox is empty.';
			dialog.hidden = true;
			return;
		}
		listed = loaded.items;
		items.replaceChildren(...listed.map(item => {
			const line = document.createElement('li');
			const label = line.appendChild(document.createElement('label'));
			const box = label.appendChild(document.createElement('input'));
			box.type = 'checkbox';
			box.addEventListener('change', onChange);
			const details = document.createElement('small');
			details.className = 'details';
			details.textContent = describe(item);
			label.append(' ', item.name + (item.folder ? '/' : ''), ' ', details);
			return line;
		}));
		status.textContent = '';
		onChange();
		dialog.hidden = false;
	};
	section.querySelector('.open').addEventListener('click', async () => {
		dialog.querySelector('.results').replaceChildren();
		await load();
	});
	dialog.addEventListener('submit', async event => {
		event.preventDefault();
		const results = dialog.querySelector('.results');
		const moved = await moveFromInbox(inbox, here, folderUrl, selected(), dialog.elements.folder.value,
			rename.hidden ? null : dialog.elements.rename.value);
		if (moved.state !== 'moved') {
			results.replaceChildren(Object.assign(document.createElement('li'), { textContent: message(moved) }));
			return;
		}
		results.replaceChildren(...moved.results.map(({ name, result }) =>
			Object.assign(document.createElement('li'), { textContent: `${name}: ${message(result)}` })));
		// all moved: the place opens as it is now; else the results stay to be read, with a way there
		if (moved.results.every(({ result }) => result.state === 'renamed')) {
			window.location.assign(moved.url);
		} else {
			const open = results.appendChild(document.createElement('li')).appendChild(document.createElement('a'));
			open.href = moved.url;
			open.textContent = 'Show the folder';
			await load();
		}
	});
	section.hidden = false;
}

const form = document.getElementById('new-file');
if (form) {
	const fetchCsrf = [(url, options) => fetch(url, options), () => csrfToken(document.cookie)];
	const actions = new FolderActions(form.dataset.folder, ...fetchCsrf);
	upload(document.getElementById('upload'), actions);
	document.querySelectorAll('li[data-file], p.title[data-file]')
		.forEach(item => renameAndDelete(item, actions, form.dataset.folder, false));
	document.querySelectorAll('li[data-folder]').forEach(item => renameAndDelete(item, actions, form.dataset.folder, true));
	newFolder(document.getElementById('new-folder'), actions);
	tags(document.getElementById('tags'), actions);
	phoneUpload(document.getElementById('phone-upload'), actions);
	const description = document.getElementById('add-description');
	if (description) {
		addDescription(description, actions);
	}
	const inbox = document.getElementById('from-inbox');
	if (inbox) {
		fromInbox(inbox, actions, form.dataset.folder, fetchCsrf);
	}
	const formats = await textFormats();
	if (formats) {
		newFile(form, actions, formats);
	}
}
