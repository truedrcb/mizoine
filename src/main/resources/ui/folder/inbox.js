// "From inbox" on the folder page (step 80, D105–D107).
import { showSelected } from '../select-all.js';
import { message, onSubmit, say } from './elements.js';
import { describe, FolderActions, moveFromInbox } from './folder.js';

/**
 * Step 80 (D105–D107): "From inbox": the inbox's items with checkboxes; the selected ones move here, or into a new
 * folder here; one alone may get a new name. Each result is said; then this folder (or the new one) opens.
 * @returns what opening it does: the inbox as it is now
 */
export function fromInbox(section, here, folderUrl, fetchCsrf) {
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
