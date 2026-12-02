// Step 96 (D128): every <time datetime> of a server page in the reader's time zone; without JavaScript the server's
// UTC form stays. The logic: dates.js (tested).
import { localTime } from './dates.js';

document.querySelectorAll('time[datetime]').forEach(time => {
	time.textContent = localTime(time.dateTime);
	time.title = `${time.dateTime} (UTC)`;
});
