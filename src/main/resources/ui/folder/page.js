// The folder page (DEV.md steps 71–73): connects folder.js to the server's folder page. All decisions are in
// folder.js (tested); this file only shows them. Without JavaScript the page still lists and links everything.
import { csrfToken } from '../editor/editor.js';
import { showSelected } from '../select-all.js';
import { readDropped, dropPlan, uploadDropped, asksFirst } from './drop.js';
import { checkNewFileName, editorUrl, FolderActions, renameCheck, moveCheck, itemHere, dialogState, checkFolderName, reloads, uploadOne, withTag, withoutTag, qrPath, moveFromInbox, describe, whileBusy, opened, tagSearchUrl, unpacks } from './folder.js';

/** f17 step 5, f28 step 3: what unpacking makes, by what is unpacked. */
const UNPACKED = {
	mail: 'A folder of the same name is made beside it, with the text, the attachments and the mail itself.',
	picture: 'A folder of the same name is made beside it, with the picture and its facts in meta.yaml: when, where '
		+ 'and with what it was taken.',
	pdf: 'A folder of the same name is made beside it, with the PDF and its facts in meta.yaml: its title, author and '
		+ 'pages.',
};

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

/** Step 90: the page's one notice: what the last action said; empty, it is not shown. */
const notice = document.querySelector('p.notice');

function say(text, kind = '') {
	notice.textContent = text;
	notice.className = kind ? `notice ${kind}` : 'notice';
}

/** A form's submit: its button is busy while the handler runs (D131); the page does not leave. */
function onSubmit(form, handler) {
	form.addEventListener('submit', event => {
		event.preventDefault();
		whileBusy(event.submitter ?? form.querySelector('button[type="submit"]'), handler);
	});
}

/** A button's click: the button is busy while the handler runs (D131). */
function onClick(element, handler) {
	element.addEventListener('click', () => whileBusy(element, handler));
}

async function textFormats() {
	try {
		const response = await fetch('/ui/editor/text-formats.json');
		return response.ok ? await response.json() : null;
	} catch {
		return null;
	}
}

/** An icon (Font Awesome, solid) for a button or menu; hidden from screen readers, which read the label. */
function icon(name) {
	const element = document.createElement('i');
	element.className = `fa-solid ${name}`;
	element.setAttribute('aria-hidden', 'true');
	return element;
}

/** A button with its name as tooltip, showing the given content. */
function titledButton(label, handler, ...content) {
	const element = document.createElement('button');
	element.type = 'button';
	element.title = label;
	element.append(...content);
	onClick(element, handler);
	return element;
}

/** Step 91: a button with its icon and its name as label (shown or hidden by the room there is), and tooltip. */
function button(iconName, label, handler) {
	const text = document.createElement('span');
	text.className = 'label';
	text.textContent = label;
	return titledButton(label, handler, icon(iconName), text);
}

/** Step 91 (D119): a button inside a line of a list: its icon alone, its name for screen readers and as tooltip. */
function iconButton(iconName, label, handler) {
	const element = titledButton(label, handler, icon(iconName));
	element.setAttribute('aria-label', label);
	return element;
}

/**
 * Step 93 (D126): the page's one dialog: a question about an item, with a field checked while typing where there is
 * one. OK runs the action (busy); a refusal is said in the dialog, which stays open; Esc or Cancel closes it, and the
 * focus goes back where it was.
 * @param check what the field says while typing: {error} (OK disabled), {unchanged} (OK disabled), or {hint}
 * @param run the action with the field's value; a text it returns is a refusal
 */
function ask(question) {
	const { value = null, check, run, onClose } = question;
	const dialog = document.getElementById('ask');
	const { form, field, hint, go } = fill(dialog, question);
	const back = document.activeElement;
	const tell = (said, kind) => {
		hint.textContent = said;
		hint.className = `hint ${kind}`;
	};
	const show = () => {
		const state = dialogState(value === null ? {} : check(field.value));
		tell(state.text, state.refused ? 'refused' : '');
		go.disabled = !state.ready;
	};
	field.oninput = show;
	form.onsubmit = event => {
		event.preventDefault();
		whileBusy(go, async () => {
			const refused = await run(field.value);
			if (refused) {
				tell(refused, 'refused');
			}
		}).then(show);
	};
	dialog.onclose = () => {
		onClose?.();
		back?.focus();
	};
	show();
	dialog.showModal();
	if (value !== null) {
		field.focus();
		field.select();
	}
}

/** Step 93: the dialog's words for one question: heading, text, the field (or none), and its OK button. */
function fill(dialog, { heading, text = '', value = null, ok, okIcon, danger = false }) {
	const form = dialog.querySelector('form');
	const field = form.elements.value;
	const go = form.querySelector('button[type="submit"]');
	dialog.querySelector('h2').textContent = heading;
	dialog.querySelector('.text').textContent = text;
	field.hidden = value === null;
	field.value = value ?? '';
	go.querySelector('.label').textContent = ok;
	go.querySelector('i').className = `fa-solid ${okIcon}`;
	go.title = ok;
	go.classList.toggle('danger', danger);
	dialog.querySelector('.cancel').onclick = () => dialog.close();
	return { form, field, hint: dialog.querySelector('.hint'), go };
}

/** Step 93: after a change the page reloads at the changed item (its name as fragment), when it is still here. */
function reloadAt(name) {
	window.location.hash = name ? encodeURIComponent(name) : '';
	window.location.reload();
}

/** Step 93: the item the page was reloaded at, scrolled to and briefly marked. */
function showChanged() {
	const name = decodeURIComponent(window.location.hash.slice(1));
	const item = [...document.querySelectorAll('[data-file], [data-folder]')]
		.find(element => (element.dataset.file ?? element.dataset.folder) === name);
	if (name && item) {
		item.classList.add('changed');
		item.scrollIntoView({ block: 'center' });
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

/** Step 93: whether to replace the file of that name, asked in the dialog (danger: the file there is lost). */
function replaceAsked(name) {
	return yesAsked({
		heading: `Replace ${name}?`,
		text: 'A file of that name is here already; it would be replaced by the one picked.',
		ok: 'Replace',
		okIcon: 'fa-file-arrow-up',
		danger: true,
	});
}

/** A yes-or-no question in the page's dialog: yes by its button, no by closing it. */
function yesAsked(question) {
	return new Promise(answer => ask({
		...question,
		run: async () => {
			answer(true);
			document.getElementById('ask').close();
		},
		onClose: () => answer(false),
	}));
}

/**
 * Step 72 (D77): Upload opens the file picker at once; the picked files go one after the other, each with a line
 * saying how it went. A name that exists is replaced only after the user said yes; when all are done, the listing
 * reloads.
 */
function upload(form, actions, opener) {
	const input = form.elements.files;
	const lines = form.querySelector('.uploads');
	opener.addEventListener('click', () => input.click());
	input.addEventListener('change', async () => {
		lines.replaceChildren();
		form.hidden = false;
		const done = [];
		for (const file of input.files) {
			const line = lines.appendChild(document.createElement('li'));
			line.textContent = `${file.name}: uploading …`;
			const { name, result } = await uploadOne(actions, file.name, file, replaceAsked);
			line.textContent = `${name}: ${message(result)}`;
			done.push({ name, result });
		}
		input.value = '';
		if (done.some(({ result }) => reloads(result))) {
			reloadAt(done.length === 1 ? done[0].name : '');
		}
	});
}

/**
 * f16 (D1–D5): files and folders dragged from the computer. The field is highlighted while files are over the window;
 * dropped on it, they are uploaded into this folder as Upload does, each with a line in Upload's list. Dropped
 * anywhere else, nothing happens: the browser never opens a file in place of the page.
 */
function drop(field, form, actions) {
	watchDrags(field, async event => {
		// the entries are only there during the event: taken before anything is awaited
		const entries = [...event.dataTransfer.items].map(item => item.webkitGetAsEntry?.()).filter(Boolean);
		const plan = dropPlan(await readDropped(entries));
		if (!asksFirst(plan) || await manyAsked(plan.files.length)) {
			await uploadPlan(form, actions, plan);
		}
	});
	field.hidden = false;
}

/** Highlights the field while files are dragged over the window; a drop of files on it goes to {@code dropped}. */
function watchDrags(field, dropped) {
	const dragsFiles = event => event.dataTransfer?.types.includes('Files');
	// enter and leave come for every element passed over: the field stays highlighted until the window is left
	let inside = 0;
	const over = on => field.classList.toggle('over', on);
	window.addEventListener('dragenter', event => {
		inside += dragsFiles(event) ? 1 : 0;
		over(inside > 0);
	});
	window.addEventListener('dragleave', event => {
		inside = Math.max(0, inside - (dragsFiles(event) ? 1 : 0));
		over(inside > 0);
	});
	window.addEventListener('dragover', event => {
		if (dragsFiles(event)) {
			event.preventDefault();
			event.dataTransfer.dropEffect = field.contains(event.target) ? 'copy' : 'none';
		}
	});
	window.addEventListener('drop', event => {
		if (dragsFiles(event)) {
			event.preventDefault();
			inside = 0;
			over(false);
		}
		if (dragsFiles(event) && field.contains(event.target)) {
			dropped(event);
		}
	});
}

function manyAsked(count) {
	return yesAsked({
		heading: `Upload ${count} files?`,
		text: `They go into ${document.querySelector('h1').textContent}, one after the other.`,
		ok: 'Upload',
		okIcon: 'fa-upload',
	});
}

/** All went in: the folder is shown anew at once; else the lines stay to be read, with a way to the folder. */
async function uploadPlan(form, actions, plan) {
	const lines = form.querySelector('.uploads');
	const line = text => Object.assign(document.createElement('li'), { textContent: text });
	form.hidden = false;
	const done = await uploadDropped(actions, plan, replaceAsked,
		(name, index, total) => lines.replaceChildren(line(`${name}: uploading … (${index} of ${total})`)));
	if (done.complete) {
		reloadAt(plan.top.length === 1 ? plan.top[0] : '');
		return;
	}
	lines.replaceChildren(...done.results.map(({ name, result }) => line(`${name}: ${message(result)}`)));
	if (done.changed) {
		const show = lines.appendChild(document.createElement('li')).appendChild(document.createElement('a'));
		show.href = '';
		show.textContent = 'Show the folder';
	}
}

/**
 * Steps 73, 36c, 36d, 93: Rename, Move and Delete for each file and subfolder, behind one "⋯" (on the phone too),
 * each in the page's dialog; the page reloads at the item after a change.
 */
function itemActions(item, actions, folderUrl, folder) {
	const name = folder ? item.dataset.folder : item.dataset.file;
	const shown = name + (folder ? '/' : '');
	const moveTo = async destination => {
		const result = await actions.rename(name, destination, folder);
		if (reloads(result)) {
			reloadAt(itemHere(folderUrl, destination));
			return '';
		}
		return message(result);
	};
	const menu = document.createElement('details');
	menu.className = 'actions';
	const summary = menu.appendChild(document.createElement('summary'));
	summary.append(icon('fa-ellipsis'));
	summary.setAttribute('aria-label', `Actions for ${shown}`);
	summary.title = 'Actions';
	const closing = handler => async () => {
		menu.open = false;
		handler();
	};
	menu.append(button('fa-pen', 'Rename', closing(() => ask({
		heading: `Rename ${shown}`,
		value: name.split('/').at(-1),
		check: typed => renameCheck(folderUrl, name, typed, folder),
		ok: 'Rename',
		okIcon: 'fa-pen',
		run: typed => moveTo(renameCheck(folderUrl, name, typed, folder).destination),
	}))), button('fa-folder-tree', 'Move', closing(() => ask({
		heading: `Move ${shown}`,
		text: 'Where to: a path from this folder (../ goes up), or from the repository\'s top with /.',
		value: name,
		check: typed => moveCheck(folderUrl, name, typed, folder),
		ok: 'Move',
		okIcon: 'fa-folder-tree',
		run: typed => moveTo(moveCheck(folderUrl, name, typed, folder).destination),
	}))), button('fa-trash-can', 'Delete', closing(() => ask({
		heading: `Delete ${shown}?`,
		text: folder ? 'Only an empty folder is deleted.' : 'The file is deleted; Git still has it if it was committed.',
		ok: 'Delete',
		okIcon: 'fa-trash-can',
		danger: true,
		run: async () => {
			const result = await actions.remove(name, folder);
			if (reloads(result)) {
				reloadAt('');
				return '';
			}
			return message(result);
		},
	}))));
	// f17 step 5 (D1), f28 step 3 (D10): a mail, picture or PDF becomes a folder beside it, which then opens
	const kind = folder ? null : unpacks(name);
	if (kind) {
		menu.append(button('fa-box-open', 'Unpack', closing(() => ask({
			heading: `Unpack ${shown}?`,
			text: UNPACKED[kind],
			ok: 'Unpack',
			okIcon: 'fa-box-open',
			run: async () => {
				const result = await actions.unpack(name);
				if (result.state === 'unpacked') {
					window.location.assign(result.url);
					return '';
				}
				return message(result);
			},
		}))));
	}
	// a preview (steps 84–85): in its title line, not after its text
	(item.querySelector(':scope > .title') ?? item).append(' ', menu);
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

/**
 * Step 36f (D94), step 92: the folder's tags under the heading, each a link to its search with its ×; the form under
 * the toolbar adds one (suggestions from the tags in use). Every change is saved at once with the version read, so
 * a change elsewhere is never overwritten.
 * @returns whether the tags could be loaded (else they cannot be changed here)
 */
async function tags(shown, form, actions) {
	const loaded = await actions.loadTags();
	if (loaded.state !== 'loaded') {
		return false;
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
			say('');
			show();
		} else {
			say(message(saved), 'refused');
		}
	};
	const show = () => {
		shown.replaceChildren('Tags: ', ...current.tags.flatMap(tag => {
			const link = document.createElement('a');
			link.className = 'tag';
			link.href = tagSearchUrl(shown.dataset.search, tag);
			link.textContent = tag;
			return [link, iconButton('fa-xmark', `Remove tag ${tag}`, () => save(withoutTag(current.tags, tag))), ' '];
		}));
		shown.hidden = current.tags.length === 0;
	};
	onSubmit(form, async () => {
		await save(withTag(current.tags, form.elements.tag.value));
		form.elements.tag.value = '';
	});
	show();
	form.querySelector('datalist').replaceChildren(...(await actions.tagsInUse()).map(tag => new Option(tag)));
	return true;
}

/** Step 36g (D95): an upload link for this folder, as a QR code to scan with the phone, and to copy; made on opening. */
function phoneUpload(section, actions) {
	const box = section.querySelector('.link');
	return async () => {
		// one link per page: opened again, the same one shows
		if (!box.hidden) {
			return;
		}
		const link = await actions.createUploadLink();
		if (link.state !== 'created') {
			say(message(link), 'refused');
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
		box.hidden = false;
	};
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

/**
 * Step 80 (D105–D107): "From inbox": the inbox's items with checkboxes; the selected ones move here, or into a new
 * folder here; one alone may get a new name. Each result is said; then this folder (or the new one) opens.
 * @returns what opening it does: the inbox as it is now
 */
function fromInbox(section, here, folderUrl, fetchCsrf) {
	const inbox = new FolderActions(section.dataset.inbox, ...fetchCsrf);
	const dialog = section.querySelector('.dialog');
	const items = dialog.querySelector('.items');
	const results = dialog.querySelector('.results');
	const rename = dialog.querySelector('.rename');
	const all = dialog.querySelector('.select-all');
	let listed = [];
	const selected = () => listed.filter((item, index) => items.children[index].querySelector('input').checked);
	const onChange = () => {
		const chosen = selected();
		showSelected(all, chosen.length, listed.length);
		rename.hidden = chosen.length !== 1;
		if (chosen.length === 1) {
			dialog.elements.rename.value = chosen[0].name;
		}
	};
	// the inbox as it is now: on opening, and after a move that left items there (the moved ones are gone)
	const load = async () => {
		const loaded = await inbox.list();
		if (loaded.state !== 'loaded') {
			say(message(loaded), 'refused');
			dialog.hidden = true;
			return;
		}
		if (loaded.items.length === 0) {
			say('The inbox is empty.');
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
		onChange();
		dialog.hidden = false;
	};
	// step 95: all at once, as often everything in the inbox belongs to one place
	all.addEventListener('change', () => {
		[...items.querySelectorAll('input')].forEach(box => {
			box.checked = all.checked;
		});
		onChange();
	});
	onSubmit(dialog, async () => {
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
	return async () => {
		results.replaceChildren();
		await load();
	};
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
