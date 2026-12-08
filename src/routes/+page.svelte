<script lang="ts">
	import { onMount } from 'svelte';
	import { goto } from '$app/navigation';
	import { Capacitor } from '@capacitor/core';
	import LoaderIcon from '@lucide/svelte/icons/loader-circle';
	import { deepLinkTarget } from '#lib/native/links';
	import { getSession } from '#lib/state/session.svelte';

	const session = getSession();

	onMount(async () => {
		await session.refresh();
		let target = session.hasFolder ? '/statuses' : '/onboarding';
		if (Capacitor.isNativePlatform() && session.hasFolder) {
			// A cold-start notification tap arrives through getLaunchUrl, not appUrlOpen.
			const { App } = await import('@capacitor/app');
			const launch = await App.getLaunchUrl();
			target = (launch?.url && deepLinkTarget(launch.url)) || target;
		}
		await goto(target, { replaceState: true });
	});
</script>

<main class="flex min-h-dvh items-center justify-center">
	<LoaderIcon class="text-muted-foreground size-6 animate-spin" aria-label="Loading" />
</main>
