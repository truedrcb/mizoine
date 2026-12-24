// The folder page's ways to upload: the file picker (step 72), files dropped on the page (f16), and a link for the
// phone (step 36g).
import { yesAsked } from './dialog.js';
import { asksFirst, dropPlan, readDropped, uploadDropped } from './drop.js';
import { message, say } from './elements.js';
import { qrPath, uploadOne, uploadsEnd } from './folder.js';
import { reloadAt } from './reload.js';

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

/**
 * Step 72 (D77): Upload opens the file picker at once; the picked files go one after the other, each with a line
 * saying how it went. A name that exists is replaced only after the user said yes.
 */
export function upload(form, actions, opener) {
	const input = form.elements.files;
	const lines = form.querySelector('.uploads');
	opener.addEventListener('click', () => input.click());
	input.addEventListener('change', async () => {
		lines.replaceChildren();
		form.hidden = false;
		const results = [];
		for (const file of input.files) {
			const line = lines.appendChild(document.createElement('li'));
			line.textContent = `${file.name}: uploading …`;
			const { name, result } = await uploadOne(actions, file.name, file, replaceAsked);
			line.textContent = `${name}: ${message(result)}`;
			results.push({ name, result });
		}
		input.value = '';
		showEnd(lines, { ...uploadsEnd(results), results }, results.map(({ name }) => name));
	});
}

/**
 * f16 (D1–D5): files and folders dragged from the computer. The field is highlighted while files are over the window;
 * dropped on it, they are uploaded into this folder as Upload does, each with a line in Upload's list. Dropped
 * anywhere else, nothing happens: the browser never opens a file in place of the page.
 */
export function drop(field, form, actions) {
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

async function uploadPlan(form, actions, plan) {
	const lines = form.querySelector('.uploads');
	form.hidden = false;
	const done = await uploadDropped(actions, plan, replaceAsked,
		(name, index, total) => lines.replaceChildren(line(`${name}: uploading … (${index} of ${total})`)));
	showEnd(lines, done, plan.top);
}

function line(text) {
	return Object.assign(document.createElement('li'), { textContent: text });
}

/**
 * All went in: the folder is shown anew at once, at the item if it is one; else the lines stay to be read, with a way
 * to the folder.
 */
function showEnd(lines, done, names) {
	if (done.complete) {
		reloadAt(names.length === 1 ? names[0] : '');
		return;
	}
	lines.replaceChildren(...done.results.map(({ name, result }) => line(`${name}: ${message(result)}`)));
	if (done.changed) {
		const show = lines.appendChild(document.createElement('li')).appendChild(document.createElement('a'));
		show.href = '';
		show.textContent = 'Show the folder';
	}
}

/** Step 36g (D95): an upload link for this folder, as a QR code to scan with the phone, and to copy; made on opening. */
export function phoneUpload(section, actions) {
	const box = section.querySelector('.link');
	let expires = 0;
	return async () => {
		// one link per page: opened again, the same one shows, until it expires
		if (Date.now() < expires) {
			return;
		}
		box.hidden = true;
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
		expires = new Date(link.expires).getTime();
		section.querySelector('.expires').textContent = `Valid until ${new Date(expires).toLocaleTimeString()}, `
			+ 'for up to 10 files; no login needed.';
		box.hidden = false;
	};
}
