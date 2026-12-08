<script lang="ts">
	import type { Component, Snippet } from 'svelte';

	interface Props {
		Icon?: Component<{ class?: string }>;
		title: string;
		body: string;
		children?: Snippet;
	}

	let { Icon, title, body, children }: Props = $props();
</script>

<div class="flex flex-col items-center gap-4 px-6 py-12 text-center">
	{#if Icon}
		<div class="bg-muted text-muted-foreground flex size-14 items-center justify-center rounded-2xl">
			<span aria-hidden="true"><Icon class="size-7" /></span>
		</div>
	{/if}
	<div class="space-y-1">
		<h2 class="text-lg font-semibold">{title}</h2>
		<p class="text-muted-foreground mx-auto max-w-xs text-sm">{body}</p>
	</div>
	{#if children}
		{@render children()}
	{/if}
</div>
