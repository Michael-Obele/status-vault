<script lang="ts">
	import type { Snippet } from 'svelte';

	interface Props {
		onrefresh: () => Promise<void>;
		children: Snippet;
	}

	let { onrefresh, children }: Props = $props();

	const threshold = 64;
	let pulling = $state(0);
	let refreshing = $state(false);
	let startY: number | null = null;

	function touchStart(event: TouchEvent): void {
		if (window.scrollY > 0 || refreshing) return;
		startY = event.touches[0].clientY;
	}

	function touchMove(event: TouchEvent): void {
		if (startY === null) return;
		const delta = event.touches[0].clientY - startY;
		pulling = delta > 0 ? Math.min(96, delta * 0.5) : 0;
	}

	async function touchEnd(): Promise<void> {
		if (startY === null) return;
		startY = null;
		if (pulling >= threshold) {
			refreshing = true;
			pulling = 0;
			try {
				await onrefresh();
			} finally {
				refreshing = false;
			}
		} else {
			pulling = 0;
		}
	}

	const hint = $derived(
		refreshing ? 'Checking...' : pulling >= threshold ? 'Release to check' : pulling > 0 ? 'Pull to check' : ''
	);
</script>

<div
	role="group"
	ontouchstart={touchStart}
	ontouchmove={touchMove}
	ontouchend={touchEnd}
	ontouchcancel={touchEnd}
>
	<div
		class="text-muted-foreground flex items-center justify-center overflow-hidden text-xs"
		style="height: {refreshing ? 40 : pulling}px"
		aria-live="polite"
	>
		{hint}
	</div>
	{@render children()}
</div>
