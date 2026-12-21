// The mail page (f15 step 112, its own page since f20): connects mail.js to the page. All decisions are in mail.js
// (tested); this file only shows them.
import { whileBusy } from '../folder/folder.js';
import { showSelected } from '../select-all.js';
import { readList, importMail, line, listSaid, failedSaid, resultSaid, errorSaid, backToInbox, Progress, placed } from './mail.js';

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
	const accounts = page.querySelector('ul.progress');
	/** Each mail shown and its line. */
	let lines = new Map();
	const boxOf = mail => lines.get(mail)?.querySelector('input');
	const isTicked = mail => Boolean(boxOf(mail)?.checked);
	const chosen = () => [...lines.keys()].filter(isTicked);
	const onChange = () => {
		showSelected(all, chosen().length, lines.size);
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
	/** f25 (D3): the lines of these mails; those already there stay where they are, with their ticks. */
	const showMails = mails => {
		const { gone, added } = placed([...lines.keys()], mails);
		gone.forEach(mail => lines.get(mail).remove());
		added.forEach(({ line: mail, before }) => {
			const item = shown(mail);
			lines.set(mail, item);
			list.insertBefore(item, before && lines.get(before));
		});
		lines = new Map(mails.map(mail => [mail, lines.get(mail)]));
		onChange();
	};
	const showAccounts = texts => {
		accounts.replaceChildren(...texts.map(text => Object.assign(document.createElement('li'), { textContent: text })));
		accounts.hidden = texts.length === 0;
	};
	const button = search.querySelector('button');
	const icon = button.querySelector('i');
	const idle = icon.className;
	/** The button only shows that a search runs: it stays in use, for a new search in place of this one. */
	const showBusy = busy => {
		button.classList.toggle('busy', busy);
		icon.className = busy ? 'fa-solid fa-spinner' : idle;
	};
	let running;
	/** f25: the list as it comes; a search that still runs is stopped. */
	const load = async () => {
		running?.abort();
		const mine = new AbortController();
		running = mine;
		showBusy(true);
		showMails([]);
		failed.textContent = '';
		said.textContent = 'Searching …';
		const progress = new Progress();
		const answer = await readList(send, url, search.elements.q.value, step => {
			progress.take(step, isTicked);
			showMails(progress.mails);
			showAccounts(progress.said());
		}, mine.signal);
		if (answer.state === 'stopped') {
			return;
		}
		showBusy(false);
		showAccounts([]);
		failed.textContent = failedSaid(progress.failed());
		if (answer.state === 'ended') {
			said.textContent = progress.complete() ? listSaid({ mails: progress.mails, total: progress.total() })
				: errorSaid({ state: 'broken' });
		} else {
			said.textContent = errorSaid(answer);
		}
	};
	search.addEventListener('submit', event => {
		event.preventDefault();
		load();
	});
	all.addEventListener('change', () => {
		[...lines.keys()].forEach(mail => {
			boxOf(mail).checked = all.checked;
		});
		onChange();
	});
	importer.addEventListener('click', () => whileBusy(importer, async () => {
		const mails = chosen();
		const items = mails.map(mail => lines.get(mail));
		said.textContent = mails.length === 1 ? 'Importing 1 mail …' : `Importing ${mails.length} mails …`;
		const answer = await importMail(send, url, mails);
		if (answer.state !== 'imported') {
			said.textContent = errorSaid(answer);
			return;
		}
		answer.results.forEach((result, index) => {
			const told = resultSaid(result);
			const shownResult = items[index].querySelector('.result');
			shownResult.textContent = told.text;
			shownResult.className = `result ${told.kind}`;
			shownResult.hidden = false;
			items[index].querySelector('input').checked = false;
		});
		said.textContent = '';
		if (backToInbox(answer.results)) {
			window.location.assign(page.dataset.inbox);
		}
	}).then(onChange));
	load();
}
