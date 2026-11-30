// The editor page (DEV.md step 37): connects editor.js to /ui/editor.html. All decisions are in editor.js
// (tested); this file only shows them.
import { parseFileParam, csrfToken, FileSession, textFormat, crumbs, isSaveKey, titleFor } from './editor.js';

/** The editing part, behind a small interface: step 39 replaces the textarea with CodeMirror. */
export function textareaField(textarea) {
	return {
		getText: () => textarea.value,
		setText: text => { textarea.value = text; },
		onChange: listener => textarea.addEventListener('input', listener),
	};
}

/**
 * Step 39: CodeMirror with syntax highlighting, in place of the textarea. If the bundle cannot be loaded,
 * the textarea stays: editing still works, without highlighting.
 */
async function editingField(textarea, language) {
	try {
		const { codeMirrorField } = await import('../vendor/codemirror.js');
		const host = document.createElement('div');
		host.id = 'code';
		textarea.replaceWith(host);
		return codeMirrorField(host, language);
	} catch (error) {
		console.error('Syntax highlighting not available, plain text field:', error);
		return textareaField(textarea);
	}
}

const MESSAGES = {
	loaded: '',
	missing: 'This file does not exist. The editor does not create files.',
	'not-text': 'This file does not hold text: open it from its folder.',
	'not-loaded': 'Nothing loaded: nothing to save.',
	saved: 'Saved.',
	login: 'Not logged in. Log in (opens a new tab), then press Save again, or Reload if nothing was loaded. Your text stays here.',
	conflict: 'Changed elsewhere since you opened it: not saved. Your text stays here; Reload shows the other version.',
	'too-large': 'Too large to save.',
	error: 'Error, not saved.',
};

const element = id => document.getElementById(id);

function show(result) {
	const detail = result.status === 0 ? ' (no answer from the server)' : result.status ? ` (${result.status})` : '';
	element('status').textContent = MESSAGES[result.state] + detail;
	element('login-link').hidden = result.state !== 'login';
	element('reload').hidden = result.state !== 'conflict' && result.state !== 'login';
	// step 66: nothing to edit at a path that does not exist (the text field is CodeMirror's or the textarea)
	(element('code') ?? element('text')).hidden = result.state === 'missing' || result.state === 'not-text';
}

/** Step 36h: the way to the file, as on the server pages. */
function showCrumbs(file) {
	const way = crumbs(file.url);
	element('crumbs').replaceChildren(...way.flatMap((crumb, index) => {
		const link = document.createElement('a');
		link.href = crumb.href;
		link.textContent = crumb.name;
		return index < way.length - 1 ? [link, ' / '] : [link];
	}));
}

async function start(file, field, maxBytes) {
	element('file-name').textContent = file.name;
	const session = new FileSession(file.url, (url, options) => fetch(url, options), maxBytes);
	const changed = () => session.isChanged(field.getText());
	const update = () => {
		element('save').disabled = !changed();
		document.title = titleFor(file.name, changed());
	};

	const load = async () => {
		const result = await session.load();
		if ('text' in result) {
			field.setText(result.text);
		}
		show(result);
		update();
	};
	field.onChange(update);
	element('save').addEventListener('click', async () => {
		element('save').disabled = true;
		show(await session.save(field.getText(), csrfToken(document.cookie)));
		update();
	});
	element('reload').addEventListener('click', load);
	// step 36h (D96): Ctrl+S / ⌘S is the same Save (If-Match); the browser's own "save page" never comes up here
	document.addEventListener('keydown', event => {
		if (isSaveKey(event)) {
			event.preventDefault();
			if (!element('save').disabled) {
				element('save').click();
			}
		}
	});
	window.addEventListener('beforeunload', event => {
		if (changed()) {
			event.preventDefault();
		}
	});
	await load();
}

/** Step 69: the one list of text formats (D73), also read by the server; without it, nothing is opened. */
async function textFormats() {
	try {
		const response = await fetch('editor/text-formats.json');
		return response.ok ? await response.json() : null;
	} catch {
		return null;
	}
}

function refuse(message) {
	element('status').textContent = message;
	element('text').hidden = true;
}

const file = parseFileParam(window.location.search);
const formats = file ? await textFormats() : null;
const language = formats ? textFormat(formats, file.name) : null;
if (!file) {
	refuse('No file given: open the editor from a folder (Edit).');
} else if (!formats) {
	refuse('The list of text formats could not be loaded: reload the page.');
} else if (language === null) {
	showCrumbs(file);
	refuse(`Not a text format: ${file.name} is not opened in the editor. Open it from its folder.`);
} else {
	showCrumbs(file);
	start(file, await editingField(element('text'), language), formats.maxBytes);
}
