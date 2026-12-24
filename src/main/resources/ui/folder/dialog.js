// The folder page's one dialog (step 93, D126): a question about an item, or yes or no.
import { dialogState, whileBusy } from './folder.js';

/**
 * Step 93 (D126): the page's one dialog: a question about an item, with a field checked while typing where there is
 * one. OK runs the action (busy); a refusal is said in the dialog, which stays open; Esc or Cancel closes it, and the
 * focus goes back where it was.
 * @param check what the field says while typing: {error} (OK disabled), {unchanged} (OK disabled), or {hint}
 * @param run the action with the field's value; a text it returns is a refusal
 */
export function ask(question) {
	const { value = null, check, run, onClose } = question;
	const dialog = document.getElementById('ask');
	const { form, field, hint, go } = fill(dialog, question);
	const back = document.activeElement;
	const show = refusal => {
		const state = dialogState(value === null ? {} : check(field.value), refusal);
		hint.textContent = state.text;
		hint.className = state.refused ? 'hint refused' : 'hint';
		go.disabled = !state.ready;
	};
	field.oninput = () => show();
	form.onsubmit = event => {
		event.preventDefault();
		// after the button is no longer busy, as that enables it
		whileBusy(go, () => run(field.value)).then(show);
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

/** A yes-or-no question in the page's dialog: yes by its button, no by closing it. */
export function yesAsked(question) {
	return new Promise(answer => ask({
		...question,
		run: async () => {
			answer(true);
			document.getElementById('ask').close();
		},
		onClose: () => answer(false),
	}));
}
