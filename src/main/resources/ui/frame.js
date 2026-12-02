// Step 36a (D90): Copy link of the frame: the URL of the object on screen, as it is (the permalink). Shown only
// where the browser can copy; without JavaScript the address bar has the same URL. Step 94: on a phone (a coarse
// pointer, the browser can share) it is Share: the phone's share sheet.
const button = document.querySelector('header.frame .copy-link');
const sharing = Boolean(navigator.share) && window.matchMedia('(pointer: coarse)').matches;
if (button && (sharing || navigator.clipboard)) {
	const shown = button.querySelector('i');
	const text = button.querySelector('.label');
	const show = (name, label) => {
		shown.className = `fa-solid ${name}`;
		button.title = label;
		text.textContent = label;
	};
	if (sharing) {
		show('fa-share-nodes', 'Share');
		button.addEventListener('click', () => navigator.share({ title: document.title, url: window.location.href })
			.catch(() => {}));
	} else {
		button.addEventListener('click', async () => {
			// for two seconds its icon and label say how it went: fa-check or fa-xmark
			try {
				await navigator.clipboard.writeText(window.location.href);
				show('fa-check', 'Copied');
			} catch {
				show('fa-xmark', 'Not copied');
			}
			setTimeout(() => show('fa-link', 'Copy link'), 2000);
		});
	}
	button.hidden = false;
}
