<script lang="ts">
    import { getSession } from "#lib/state/session.svelte";
    import type { StatusItem } from "#lib/types";
    import { kindIcon } from "./kind-icon";

    interface Props {
        item: StatusItem;
    }

    let { item }: Props = $props();

    const session = getSession();
    let fetched = $state<{ key: string; url: string } | null>(null);
    let failedKey = $state<string | null>(null);

    const url = $derived(
        item.thumbUrl ?? (fetched?.key === item.key ? fetched.url : null),
    );
    const failed = $derived(failedKey === item.key);

    const Icon = $derived(kindIcon(item.kind));

    $effect(() => {
        if (url || failed) return;
        const key = item.key;
        let cancelled = false;
        void session.bridge
            .getThumbnail({ key })
            .then((result) => {
                if (!cancelled) fetched = { key, url: result.url };
            })
            .catch(() => {
                if (!cancelled) failedKey = key;
            });
        return () => {
            cancelled = true;
        };
    });
</script>

{#if url}
    <img
        src={url}
        alt=""
        class="absolute inset-0 size-full object-cover transition-transform duration-200 group-hover:scale-[1.03]"
        loading="lazy"
        decoding="async"
    />
{:else}
    <span
        class="text-muted-foreground absolute inset-0 flex items-center justify-center"
    >
        <Icon class="size-8" aria-hidden="true" />
    </span>
{/if}
