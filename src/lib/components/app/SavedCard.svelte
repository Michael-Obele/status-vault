<script lang="ts">
    import type { SavedItem } from "#lib/types";
    import { formatBytes } from "#lib/format";
    import { kindLabel } from "#lib/media";
    import { longPress } from "#lib/actions/longpress";
    import CheckIcon from "@lucide/svelte/icons/check";
    import { kindIcon } from "./kind-icon";

    interface Props {
        item: SavedItem;
        selected?: boolean;
        manageMode?: boolean;
        onopen: (item: SavedItem) => void;
        ontoggle: (item: SavedItem) => void;
    }

    let {
        item,
        selected = false,
        manageMode = false,
        onopen,
        ontoggle,
    }: Props = $props();

    const Icon = $derived(kindIcon(item.kind));

    function activate(): void {
        if (manageMode) ontoggle(item);
        else onopen(item);
    }
</script>

<button
    type="button"
    class={[
        "group bg-muted focus-visible:ring-ring relative aspect-square overflow-hidden rounded-lg border text-left focus-visible:ring-2 focus-visible:ring-offset-2 focus-visible:outline-none active:scale-[0.98]",
        selected
            ? "ring-primary ring-2 ring-offset-2 ring-offset-background"
            : "border-border/60",
    ]}
    aria-label="{kindLabel(item.kind)}, {formatBytes(item.size)}, saved"
    aria-pressed={manageMode ? selected : undefined}
    onclick={activate}
    use:longPress={{ onlongpress: () => ontoggle(item) }}
    oncontextmenu={(event) => event.preventDefault()}
>
    {#if item.thumbUrl}
        <img
            src={item.thumbUrl}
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

    {#if selected}
        <span
            class="bg-primary text-primary-foreground absolute top-1.5 right-1.5 flex size-6 items-center justify-center rounded-full"
        >
            <CheckIcon class="size-3.5" aria-hidden="true" />
        </span>
    {/if}

    <span
        class="bg-foreground/70 text-background absolute bottom-1.5 left-1.5 rounded-full px-1.5 py-0.5 text-[10px] font-medium backdrop-blur"
    >
        {kindLabel(item.kind)}
    </span>
</button>
