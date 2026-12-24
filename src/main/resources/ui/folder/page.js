// The folder page (DEV.md steps 71–73): connects folder.js to the server's folder page, one module per feature. All
// decisions are in folder.js and drop.js (tested); the other modules only show them. Without JavaScript the page still
// lists and links everything.
import { csrfToken } from '../editor/editor.js';
import { message, onClick, onSubmit, say } from './elements.js';
import { checkFolderName, checkNewFileName, editorUrl, FolderActions, opened } from './folder.js';
import { fromInbox } from './inbox.js';
import { itemActions } from './items.js';
import { showChanged } from './reload.js';
import { tags } from './tags.js';
import { drop, phoneUpload, upload } from './uploads.js';

async function textFormats() {
	try {
		const response = await fetch('/ui/editor/text-formats.json');
		return response.ok ? await response.json() : null;
	} catch {
		return null;
	}
}

/**
 * Step 92 (D120): the toolbar's actions that have a form: it opens under the bar, one at a time, a second click
 * closes it. What an opened form needs first (the inbox's items, an upload link) is fetched while its action is busy.
 * @returns a way to set what happens when a form opens
 */
function panels(toolbar) {
	const openers = [...toolbar.querySelectorAll('[data-opens]')];
	const onOpen = new Map();
	let current = null;
	for (const opener of openers) {
		opener.setAttribute('aria-controls', opener.dataset.opens);
		opener.setAttribute('aria-expanded', 'false');
		onClick(opener, async () => {
			current = opened(current, opener.dataset.opens);
			for (const other of openers) {
				const open = other.dataset.opens === current;
				other.setAttribute('aria-expanded', String(open));
				document.getElementById(other.dataset.opens).hidden = !open;
			}
			say('');
			if (current) {
				const panel = document.getElementById(current);
				await onOpen.get(current)?.();
				panel.querySelector('input:not([type="checkbox"])')?.focus();
			}
		});
	}
	return { onOpen: (id, handler) => onOpen.set(id, handler) };
}

/** Step 71 (D76): New file, the one way to create a file in the browser; then it opens in the editor. */
function newFile(form, actions, formats, opener) {
	onSubmit(form, async () => {
		const checked = checkNewFileName(form.elements.name.value, formats);
		if ('error' in checked) {
			say(checked.error, 'refused');
			return;
		}
		const result = await actions.createFile(checked.name);
		if (result.state === 'created') {
			window.location.assign(editorUrl(result.url));
		} else {
			say(message(result), 'refused');
		}
	});
	opener.hidden = false;
}

/** Step 83 (D115): a folder without description gets its README.md, created only if none exists, in the editor. */
function addDescription(button, actions) {
	onClick(button, async () => {
		const result = await actions.createFile('README.md');
		if (result.state === 'created') {
			window.location.assign(editorUrl(result.url));
		} else {
			say(message(result), 'refused');
		}
	});
}

/** Step 36c: New folder; then it opens. */
function newFolder(form, actions) {
	onSubmit(form, async () => {
		const checked = checkFolderName(form.elements.name.value);
		if ('error' in checked) {
			say(checked.error, 'refused');
			return;
		}
		const result = await actions.createFolder(checked.name);
		if (result.state === 'created') {
			window.location.assign(result.url);
		} else {
			say(result.state === 'exists' ? 'A folder or file of that name exists already.' : message(result), 'refused');
		}
	});
}

const form = document.getElementById('new-file');
if (form) {
	const fetchCsrf = [(url, options) => fetch(url, options), () => csrfToken(document.cookie)];
	const actions = new FolderActions(form.dataset.folder, ...fetchCsrf);
	const toolbar = document.querySelector('.toolbar');
	const opens = id => toolbar.querySelector(`[data-opens="${id}"]`);
	const forms = panels(toolbar);
	upload(document.getElementById('upload'), actions, toolbar.querySelector('.upload'));
	drop(document.querySelector('.drop'), document.getElementById('upload'), actions);
	document.querySelectorAll('li[data-file], p.title[data-file]')
		.forEach(item => itemActions(item, actions, form.dataset.folder, false));
	document.querySelectorAll('li[data-folder]').forEach(item => itemActions(item, actions, form.dataset.folder, true));
	showChanged();
	newFolder(document.getElementById('new-folder'), actions);
	forms.onOpen('phone-upload', phoneUpload(document.getElementById('phone-upload'), actions));
	const description = document.getElementById('add-description');
	if (description) {
		addDescription(description, actions);
	}
	const inbox = document.getElementById('from-inbox');
	if (inbox) {
		forms.onOpen('from-inbox', fromInbox(inbox, actions, form.dataset.folder, fetchCsrf));
	}
	toolbar.hidden = false;
	opens('tags').hidden = !await tags(document.querySelector('p.tags'), document.getElementById('tags'), actions);
	const formats = await textFormats();
	if (formats) {
		newFile(form, actions, formats, opens('new-file'));
	}
}
