<script lang="ts">
    import {
        ToggleGroup,
        ToggleGroupItem,
    } from "#lib/components/ui/toggle-group";
    import type { FilterKind } from "#lib/types";

    interface Props {
        value: FilterKind;
        counts: { all: number; image: number; video: number; audio: number };
        onchange: (value: FilterKind) => void;
    }

    let { value, counts, onchange }: Props = $props();

    const filters = [
        { value: "all", label: "All" },
        { value: "image", label: "Photos" },
        { value: "video", label: "Videos" },
        { value: "audio", label: "Voice" },
    ] as const;

    function countOf(filter: FilterKind): number {
        return filter === "all" ? counts.all : counts[filter];
    }
</script>

<div
    class="-mx-4 overflow-x-auto px-4 scrollbar-none [&::-webkit-scrollbar]:hidden"
>
    <ToggleGroup
        type="single"
        {value}
        spacing={1}
        class="w-max"
        onValueChange={(next) => {
            if (next) onchange(next as FilterKind);
        }}
    >
        {#each filters as filter (filter.value)}
            <ToggleGroupItem
                value={filter.value}
                variant="outline"
                class="h-11 gap-1.5 rounded-full px-3 text-sm data-[state=on]:border-primary data-[state=on]:bg-primary data-[state=on]:text-primary-foreground"
                aria-label="{filter.label}, {countOf(filter.value)} items"
            >
                {filter.label}
                <span class="text-xs tabular-nums opacity-70">
                    {countOf(filter.value)}
                </span>
            </ToggleGroupItem>
        {/each}
    </ToggleGroup>
</div>
