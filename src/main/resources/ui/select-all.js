/**
 * f24 (D3): the "Select all" box of a list, from how many of its items are selected: all, none, or some (mixed).
 * A click on a mixed box selects all: the browser does that by itself.
 */
export function showSelected(box, selected, listed) {
	box.checked = listed > 0 && selected === listed;
	box.indeterminate = selected > 0 && selected < listed;
}
