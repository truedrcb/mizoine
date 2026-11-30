// Step 36a (D90): Copy link of the frame: the URL of the object on screen, as it is (the permalink). Shown only
// where the browser can copy; without JavaScript the address bar has the same URL.
const button = document.querySelector('header.frame .copy-link');
if (button && navigator.clipboard) {
	button.addEventListener('click', async () => {
		try {
			await navigator.clipboard.writeText(window.location.href);
			button.textContent = 'Copied';
		} catch {
			button.textContent = 'Not copied';
		}
		setTimeout(() => { button.textContent = 'Copy link'; }, 2000);
	});
	button.hidden = false;
}
