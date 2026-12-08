<script lang="ts">
	import { page } from '$app/state';
	import BookmarkIcon from '@lucide/svelte/icons/bookmark';
	import ImagesIcon from '@lucide/svelte/icons/images';
	import SettingsIcon from '@lucide/svelte/icons/settings';
	import { getSession } from '#lib/state/session.svelte';

	const session = getSession();

	const tabs = [
		{ href: '/statuses', label: 'Statuses', Icon: ImagesIcon },
		{ href: '/saved', label: 'Saved', Icon: BookmarkIcon },
		{ href: '/settings', label: 'Settings', Icon: SettingsIcon }
	] as const;

	function isActive(href: string): boolean {
		return page.url.pathname === href || page.url.pathname.startsWith(`${href}/`);
	}
</script>

<nav
	aria-label="Main"
	class="bg-background/95 border-border fixed inset-x-0 bottom-0 z-40 border-t backdrop-blur"
	style="padding-bottom: max(0.5rem, env(safe-area-inset-bottom));"
>
	<ul class="mx-auto flex min-h-14 max-w-md items-stretch justify-around px-2">
		{#each tabs as tab (tab.href)}
			{@const active = isActive(tab.href)}
			<li class="flex-1">
				<a
					href={tab.href}
					aria-current={active ? 'page' : undefined}
					class="focus-visible:ring-ring group flex h-full min-h-14 flex-col items-center justify-center gap-1 rounded-xl text-[11px] font-medium transition-colors focus-visible:ring-2 focus-visible:outline-none"
				>
					<span
						class={[
							'relative flex h-7 w-12 items-center justify-center rounded-full transition-colors',
							active ? 'bg-accent text-accent-foreground' : 'text-muted-foreground group-hover:bg-muted'
						]}
					>
						<tab.Icon class="size-5" aria-hidden="true" />
						{#if tab.href === '/statuses' && session.newCount > 0}
							<span
								class="bg-primary absolute top-1 right-3 size-2 rounded-full"
								aria-hidden="true"
							></span>
							<span class="sr-only">{session.newCount} new</span>
						{/if}
					</span>
					<span class={active ? 'text-foreground' : 'text-muted-foreground'}>{tab.label}</span>
				</a>
			</li>
		{/each}
	</ul>
</nav>
