// The folder page's "⋯" at each file and subfolder (steps 73, 36c, 36d, 93): Rename, Move, Delete, Unpack.
import { ask } from './dialog.js';
import { button, icon, message } from './elements.js';
import { itemHere, moveCheck, reloads, renameCheck, unpacks } from './folder.js';
import { reloadAt } from './reload.js';

/** f17 step 5, f28 step 3: what unpacking makes, by what is unpacked. */
const UNPACKED = {
	mail: 'A folder of the same name is made beside it, with the text, the attachments and the mail itself.',
	picture: 'A folder of the same name is made beside it, with the picture and its facts in meta.yaml: when, where '
		+ 'and with what it was taken.',
	pdf: 'A folder of the same name is made beside it, with the PDF and its facts in meta.yaml: its title, author and '
		+ 'pages.',
};

/**
 * Steps 73, 36c, 36d, 93: Rename, Move and Delete for each file and subfolder, behind one "⋯" (on the phone too),
 * each in the page's dialog; the page reloads at the item after a change.
 */
export function itemActions(item, actions, folderUrl, folder) {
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
	const kind = folder ? null : unpacks(name);
	if (kind) {
		menu.append(button('fa-box-open', 'Unpack', closing(() => askUnpack(name, kind, actions))));
	}
	// a preview (steps 84–85): in its title line, not after its text
	(item.querySelector(':scope > .title') ?? item).append(' ', menu);
}

/** f17 step 5 (D1), f28 step 3 (D10): a mail, picture or PDF becomes a folder beside it, which then opens. */
function askUnpack(name, kind, actions) {
	ask({
		heading: `Unpack ${name}?`,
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
	});
}
