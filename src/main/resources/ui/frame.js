// Step 36a (D90): Copy link of the frame: the URL of the object on screen, as it is (the permalink). Shown only
// where the browser can copy; without JavaScript the address bar has the same URL.
const button = document.querySelector('header.frame .copy-link');
if (button && navigator.clipboard) {
	button.addEventListener('click', async () => {
		// the button is its icon (fa-link); for two seconds it says how it went: fa-check or fa-xmark
		const shown = button.querySelector('i');
		const show = (name, label) => {
			shown.className = `fa-solid ${name}`;
			button.title = label;
			button.setAttribute('aria-label', label);
		};
		try {
			await navigator.clipboard.writeText(window.location.href);
			show('fa-check', 'Copied');
		} catch {
			show('fa-xmark', 'Not copied');
		}
		setTimeout(() => show('fa-link', 'Copy link'), 2000);
	});
	button.hidden = false;
}
