// The mail page (f15 step 112, its own page since f20): connects mail.js to the page. All decisions are in mail.js
// (tested); this file only shows them.
import { whileBusy } from '../folder/folder.js';
import { showSelected } from '../select-all.js';
import { listMail, importMail, line, listSaid, failedSaid, resultSaid, errorSaid, backToInbox } from './mail.js';

const page = document.getElementById('mail');
if (page) {
	const url = page.dataset.url;
	const send = (address, options) => fetch(address, options);
	const search = page.querySelector('form.search');
	const list = page.querySelector('ul.mails');
	const all = page.querySelector('.select-all');
	const said = page.querySelector('p.said');
	const failed = page.querySelector('p.failed');
	const importer = page.querySelector('button.import');
	let listed = [];
	const boxes = () => [...list.querySelectorAll('input[type="checkbox"]')];
	const chosen = () => listed.filter((mail, index) => boxes()[index].checked);
	const onChange = () => {
		showSelected(all, chosen().length, listed.length);
		importer.disabled = chosen().length === 0;
	};
	const shown = mail => {
		const parts = line(mail);
		const item = document.createElement('li');
		const label = item.appendChild(document.createElement('label'));
		const box = label.appendChild(document.createElement('input'));
		box.type = 'checkbox';
		box.addEventListener('change', onChange);
		for (const [part, text] of [['when', parts.when], ['from', parts.from], ['subject', parts.subject],
			['details', parts.details]]) {
			label.appendChild(Object.assign(document.createElement('span'), { className: part, textContent: text }));
		}
		item.appendChild(Object.assign(document.createElement('p'), { className: 'result' })).hidden = true;
		return item;
	};
	const load = () => whileBusy(search.querySelector('button'), async () => {
		said.textContent = 'Searching …';
		const answer = await listMail(send, url, search.elements.q.value);
		listed = answer.state === 'listed' ? answer.mails : [];
		list.replaceChildren(...listed.map(shown));
		failed.textContent = answer.state === 'listed' ? failedSaid(answer.failed) : '';
		said.textContent = answer.state === 'listed' ? listSaid(answer) : errorSaid(answer);
		onChange();
	});
	search.addEventListener('submit', event => {
		event.preventDefault();
		load();
	});
	all.addEventListener('change', () => {
		boxes().forEach(box => {
			box.checked = all.checked;
		});
		onChange();
	});
	importer.addEventListener('click', () => whileBusy(importer, async () => {
		const mails = chosen();
		const lines = boxes().filter(box => box.checked).map(box => box.closest('li'));
		said.textContent = mails.length === 1 ? 'Importing 1 mail …' : `Importing ${mails.length} mails …`;
		const answer = await importMail(send, url, mails);
		if (answer.state !== 'imported') {
			said.textContent = errorSaid(answer);
			return;
		}
		answer.results.forEach((result, index) => {
			const told = resultSaid(result);
			const shownResult = lines[index].querySelector('.result');
			shownResult.textContent = told.text;
			shownResult.className = `result ${told.kind}`;
			shownResult.hidden = false;
			lines[index].querySelector('input').checked = false;
		});
		said.textContent = '';
		if (backToInbox(answer.results)) {
			window.location.assign(page.dataset.inbox);
		}
	}).then(onChange));
	load();
}
