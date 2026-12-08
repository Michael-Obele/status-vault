<script lang="ts">
	import CircleCheckIcon from '@lucide/svelte/icons/circle-check';
	import InfoIcon from '@lucide/svelte/icons/info';
	import OctagonXIcon from '@lucide/svelte/icons/octagon-x';
	import TriangleAlertIcon from '@lucide/svelte/icons/triangle-alert';
	import XIcon from '@lucide/svelte/icons/x';
	import { toastStore, type ToastKind } from '#lib/toast.svelte';

	const ICONS = {
		success: CircleCheckIcon,
		info: InfoIcon,
		error: OctagonXIcon,
		warning: TriangleAlertIcon,
		message: InfoIcon
	} satisfies Record<ToastKind, typeof InfoIcon>;

	const COLORS: Record<ToastKind, string> = {
		success: 'text-success',
		info: 'text-primary',
		error: 'text-destructive',
		warning: 'text-warning',
		message: 'text-muted-foreground'
	};
</script>

<!-- Sits above the bottom nav and never blocks the screen underneath. -->
<div
	class="pointer-events-none fixed inset-x-0 bottom-[calc(env(safe-area-inset-bottom)_+_4.5rem)] z-[100] flex flex-col items-center gap-2 px-4"
	aria-live="polite"
	aria-atomic="false"
>
	{#each toastStore.items as item (item.id)}
		{@const Icon = ICONS[item.kind]}
		<div
			class="bg-popover text-popover-foreground border-border pointer-events-auto flex w-full max-w-md items-start gap-3 rounded-xl border px-3 py-2.5 shadow-lg"
			role="status"
		>
			<Icon class={['mt-0.5 size-4 shrink-0', COLORS[item.kind]]} aria-hidden="true" />
			<div class="min-w-0 flex-1">
				<p class="text-sm font-medium">{item.message}</p>
				{#if item.description}
					<p class="text-muted-foreground text-xs">{item.description}</p>
				{/if}
			</div>
			{#if item.action}
				<button
					type="button"
					class="text-primary h-8 shrink-0 px-1 text-xs font-semibold"
					onclick={() => {
						item.action?.onClick();
						toastStore.dismiss(item.id);
					}}
				>
					{item.action.label}
				</button>
			{/if}
			<button
				type="button"
				aria-label="Dismiss"
				class="text-muted-foreground -mr-1 flex size-8 shrink-0 items-center justify-center"
				onclick={() => toastStore.dismiss(item.id)}
			>
				<XIcon class="size-4" aria-hidden="true" />
			</button>
		</div>
	{/each}
</div>
