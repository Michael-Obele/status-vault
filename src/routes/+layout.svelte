<script lang="ts">
	import './layout.css';
	import favicon from '#lib/assets/favicon.svg';
	import { ModeWatcher } from 'mode-watcher';
	import { Toaster } from '$lib/components/ui/sonner';
	import type { LayoutProps } from './$types';

	let { children }: LayoutProps = $props();
</script>

<ModeWatcher defaultMode="system" />

<svelte:head>
	<link rel="icon" href={favicon} />
	<meta name="theme-color" content="#FAF9F6" media="(prefers-color-scheme: light)" />
	<meta name="theme-color" content="#121212" media="(prefers-color-scheme: dark)" />
</svelte:head>

{@render children()}
<Toaster />
