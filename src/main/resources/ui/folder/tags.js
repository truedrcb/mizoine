// The folder's tags on its page (step 36f, D94): shown, added and removed.
import { iconButton, message, onSubmit, say } from './elements.js';
import { tagSearchUrl, withTag, withoutTag } from './folder.js';

/**
 * Step 36f (D94), step 92: the folder's tags under the heading, each a link to its search with its ×; the form under
 * the toolbar adds one (suggestions from the tags in use). Every change is saved at once with the version read, so
 * a change elsewhere is never overwritten.
 * @returns whether the tags could be loaded (else they cannot be changed here)
 */
export async function tags(shown, form, actions) {
	const loaded = await actions.loadTags();
	if (loaded.state !== 'loaded') {
		return false;
	}
	let current = { tags: loaded.tags, version: loaded.version };
	// whether the folder now has these tags
	const save = async next => {
		// nothing new (an empty field, a tag it has): no write, so the version stays as other windows know it
		if (next === current.tags) {
			return true;
		}
		const saved = await actions.saveTags(next, current.version);
		if (saved.state !== 'saved') {
			say(message(saved), 'refused');
			return false;
		}
		current = saved;
		say('');
		show();
		return true;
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
		if (await save(withTag(current.tags, form.elements.tag.value))) {
			form.elements.tag.value = '';
		}
	});
	show();
	form.querySelector('datalist').replaceChildren(...(await actions.tagsInUse()).map(tag => new Option(tag)));
	return true;
}
