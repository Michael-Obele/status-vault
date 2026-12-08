<script lang="ts">
	import type { Snippet } from 'svelte';

	interface Props {
		label: string;
		description?: string;
		onclick?: () => void;
		children?: Snippet;
	}

	let { label, description, onclick, children }: Props = $props();
</script>

{#if onclick}
	<button
		type="button"
		class="focus-visible:ring-ring flex min-h-12 w-full items-center justify-between gap-3 py-2.5 text-left focus-visible:ring-2 focus-visible:outline-none"
		{onclick}
	>
		<span class="min-w-0">
			<span class="block text-sm font-medium">{label}</span>
			{#if description}
				<span class="text-muted-foreground block text-xs">{description}</span>
			{/if}
		</span>
		{#if children}
			{@render children()}
		{/if}
	</button>
{:else}
	<div class="flex min-h-12 items-center justify-between gap-3 py-2.5">
		<div class="min-w-0">
			<p class="text-sm font-medium">{label}</p>
			{#if description}
				<p class="text-muted-foreground text-xs">{description}</p>
			{/if}
		</div>
		{#if children}
			<div class="shrink-0">{@render children()}</div>
		{/if}
	</div>
{/if}
