/**
 * Long-press as a Svelte action: fires once after `duration` while the primary
 * pointer is held down, and swallows the click that follows so the card does not
 * also open.
 */
export interface LongPressOptions {
	onlongpress: () => void;
	duration?: number;
}

export function longPress(node: HTMLElement, options: LongPressOptions) {
	let opts = options;
	let timer: ReturnType<typeof setTimeout> | null = null;
	let fired = false;

	function clear(): void {
		if (timer) clearTimeout(timer);
		timer = null;
	}

	function start(event: PointerEvent): void {
		if (!event.isPrimary) return;
		fired = false;
		clear();
		timer = setTimeout(() => {
			fired = true;
			opts.onlongpress();
		}, opts.duration ?? 500);
	}

	function cancel(): void {
		clear();
	}

	function click(event: MouseEvent): void {
		if (!fired) return;
		fired = false;
		event.preventDefault();
		event.stopImmediatePropagation();
	}

	node.addEventListener('pointerdown', start);
	node.addEventListener('pointerup', cancel);
	node.addEventListener('pointerleave', cancel);
	node.addEventListener('pointercancel', cancel);
	node.addEventListener('click', click, true);

	return {
		update(next: LongPressOptions): void {
			opts = next;
		},
		destroy(): void {
			clear();
			node.removeEventListener('pointerdown', start);
			node.removeEventListener('pointerup', cancel);
			node.removeEventListener('pointerleave', cancel);
			node.removeEventListener('pointercancel', cancel);
			node.removeEventListener('click', click, true);
		}
	};
}
