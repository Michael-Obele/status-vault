<script lang="ts">
	import { toggleMode } from 'mode-watcher';
	import { Badge } from '$lib/components/ui/badge';
	import { Button } from '$lib/components/ui/button';
	import {
		Card,
		CardContent,
		CardDescription,
		CardHeader,
		CardTitle
	} from '$lib/components/ui/card';

	let checked = $state(false);
</script>

<main
	class="mx-auto flex min-h-dvh max-w-md flex-col gap-6 p-4 pt-[max(1rem,env(safe-area-inset-top))] pb-[max(1rem,env(safe-area-inset-bottom))]"
>
	<header class="flex items-center justify-between">
		<div>
			<h1 class="text-2xl font-semibold">Status Vault</h1>
			<p class="text-sm text-muted-foreground">Android scaffold</p>
		</div>
		<Badge variant="secondary">Svelte 5</Badge>
	</header>

	<Card>
		<CardHeader>
			<CardTitle>The stack is wired</CardTitle>
			<CardDescription>SvelteKit, Tailwind, shadcn-svelte and Capacitor Android.</CardDescription>
		</CardHeader>
		<CardContent class="flex flex-col gap-3">
			<p class="text-sm">
				The plan lives in <code class="text-xs">plan/</code> and is gitignored.
			</p>
			<Button onclick={() => (checked = !checked)}>
				{checked ? 'Checked' : 'Check the scaffold'}
			</Button>
			<Button variant="outline" onclick={toggleMode}>Toggle theme</Button>
		</CardContent>
	</Card>

	<footer class="mt-auto text-xs text-muted-foreground">
		Local only. Not affiliated with WhatsApp or Meta.
	</footer>
</main>
