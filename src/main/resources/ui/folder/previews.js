// Update previews on the folder page (DEV.md step 103): connects folder.js to the button. All decisions are in
// folder.js (tested); this file only shows them. Apart from page.js: a user who may not write here gets this alone.
import { makePreviews, previewsSaid, whileBusy } from './folder.js';

const button = document.querySelector('button.previews');
if (button) {
	const notice = document.querySelector('p.notice');
	const tell = job => {
		const said = previewsSaid(job);
		notice.textContent = said.text;
		notice.className = said.kind ? `notice ${said.kind}` : 'notice';
	};
	button.addEventListener('click', () => whileBusy(button, async () => {
		const last = await makePreviews((url, options) => fetch(url, options), button.dataset.url,
			ms => new Promise(resolve => setTimeout(resolve, ms)), tell);
		// the new previews, and on each card what could not be made; the browser keeps the place on the page
		if (last.state === 'done') {
			window.location.reload();
		}
	}));
	button.closest('.toolbar').hidden = false;
}
