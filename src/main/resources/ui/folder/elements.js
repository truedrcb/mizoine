// The folder page's small parts that its features share: the notice, buttons with icons, and handlers that keep
// their button busy.
import { whileBusy } from './folder.js';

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

export function message(result) {
	if (result.state === 'refused') {
		return result.error;
	}
	const detail = result.status === 0 ? ' (no answer from the server)' : result.status ? ` (${result.status})` : '';
	return (MESSAGES[result.state] ?? MESSAGES.error) + detail;
}

/** Step 90: the page's one notice: what the last action said; empty, it is not shown. */
const notice = document.querySelector('p.notice');

export function say(text, kind = '') {
	notice.textContent = text;
	notice.className = kind ? `notice ${kind}` : 'notice';
}

/** A form's submit: its button is busy while the handler runs (D131); the page does not leave. */
export function onSubmit(form, handler) {
	form.addEventListener('submit', event => {
		event.preventDefault();
		whileBusy(event.submitter ?? form.querySelector('button[type="submit"]'), handler);
	});
}

/** A button's click: the button is busy while the handler runs (D131). */
export function onClick(element, handler) {
	element.addEventListener('click', () => whileBusy(element, handler));
}

/** An icon (Font Awesome, solid) for a button or menu; hidden from screen readers, which read the label. */
export function icon(name) {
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
export function button(iconName, label, handler) {
	const text = document.createElement('span');
	text.className = 'label';
	text.textContent = label;
	return titledButton(label, handler, icon(iconName), text);
}

/** Step 91 (D119): a button inside a line of a list: its icon alone, its name for screen readers and as tooltip. */
export function iconButton(iconName, label, handler) {
	const element = titledButton(label, handler, icon(iconName));
	element.setAttribute('aria-label', label);
	return element;
}
