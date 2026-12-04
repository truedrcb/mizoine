// f21 step 3: a page shown large from its preview, on the folder page. All decisions are in folder.js (tested); this
// file only shows them. Apart from page.js: a user who may not write here gets this too.
import { opensLightbox, lightboxPages, steppedPage, pageSaid, lightboxKey, swiped } from './folder.js';

const dialog = document.getElementById('lightbox');
const documents = document.querySelector('ul.documents');
if (dialog && documents) {
	const image = dialog.querySelector('img');
	const status = dialog.querySelector('[role=status]');
	const previous = dialog.querySelector('[data-go=previous]');
	const next = dialog.querySelector('[data-go=next]');
	const open = dialog.querySelector('[data-open]');
	let pages = [];
	let index = 0;
	let loading = null;

	const show = shown => {
		index = shown;
		const page = pages[index];
		// the thumbnail at once, enlarged; the large image when it has arrived (D4: made with the previews)
		image.src = page.small;
		image.alt = page.alt;
		open.href = page.file;
		previous.disabled = index === 0;
		next.disabled = index === pages.length - 1;
		previous.hidden = next.hidden = pages.length < 2;
		status.textContent = pageSaid(index, pages.length, false);
		const large = new Image();
		loading = large;
		large.addEventListener('load', () => {
			if (loading === large) {
				image.src = page.large;
			}
		});
		large.addEventListener('error', () => {
			if (loading === large) {
				status.textContent = pageSaid(index, pages.length, true);
			}
		});
		large.src = page.large;
	};
	const step = by => {
		if (by !== 0) {
			show(steppedPage(index, pages.length, by));
		}
	};

	documents.addEventListener('click', event => {
		const link = event.target.closest('.pages a');
		if (!link || !link.querySelector('img[data-large]') || !opensLightbox(event)) {
			return;
		}
		event.preventDefault();
		const links = [...link.closest('.pages').querySelectorAll('a')];
		pages = lightboxPages(links.map(each => ({ href: each.href, image: each.querySelector('img') })));
		show(pages.findIndex(page => page.file === link.href));
		dialog.showModal();
	});
	previous.addEventListener('click', () => step(-1));
	next.addEventListener('click', () => step(1));
	dialog.querySelector('[data-go=close]').addEventListener('click', () => dialog.close());
	// a click beside the page (on the dark around it) closes it
	dialog.addEventListener('click', event => {
		if (event.target === dialog) {
			dialog.close();
		}
	});
	dialog.addEventListener('keydown', event => step(lightboxKey(event.key)));
	let touch = null;
	dialog.addEventListener('touchstart', event => {
		touch = { x: event.changedTouches[0].clientX, y: event.changedTouches[0].clientY };
	}, { passive: true });
	dialog.addEventListener('touchend', event => {
		if (touch) {
			step(swiped(touch, { x: event.changedTouches[0].clientX, y: event.changedTouches[0].clientY }));
			touch = null;
		}
	});
	dialog.addEventListener('close', () => {
		loading = null;
		image.removeAttribute('src');
	});
}
