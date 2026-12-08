<script lang="ts">
	import type { Snippet } from 'svelte';
	import { goto } from '$app/navigation';
	import ArrowLeftIcon from '@lucide/svelte/icons/arrow-left';
	import { Button } from '#lib/components/ui/button';

	interface Props {
		title: string;
		subtitle?: string;
		back?: string;
		actions?: Snippet;
	}

	let { title, subtitle, back, actions }: Props = $props();
</script>

<header class="flex items-start gap-3">
	{#if back}
		<Button
			variant="ghost"
			size="icon"
			class="-ml-2 size-12 shrink-0"
			aria-label="Back"
			onclick={() => goto(back)}
		>
			<ArrowLeftIcon class="size-5" aria-hidden="true" />
		</Button>
	{/if}
	<div class="min-w-0 flex-1">
		<h1 class="text-2xl leading-tight font-semibold tracking-tight">{title}</h1>
		{#if subtitle}
			<p class="text-muted-foreground mt-0.5 text-sm">{subtitle}</p>
		{/if}
	</div>
	{#if actions}
		<div class="flex shrink-0 items-center gap-1">
			{@render actions()}
		</div>
	{/if}
</header>
