<script lang="ts">
	import type { Snippet } from 'svelte';

	interface Props {
		title: string;
		children: Snippet;
	}

	let { title, children }: Props = $props();
</script>

<section class="space-y-1.5">
	<h2 class="text-muted-foreground px-1 text-xs font-semibold tracking-wide uppercase">{title}</h2>
	<div class="bg-card divide-border divide-y rounded-xl border px-3">
		{@render children()}
	</div>
</section>
