<script lang="ts">
    import { onDestroy, onMount } from "svelte";
    import { afterNavigate, goto } from "$app/navigation";
    import ImagesIcon from "@lucide/svelte/icons/images";
    import ListChecksIcon from "@lucide/svelte/icons/list-checks";
    import CheckIcon from "@lucide/svelte/icons/check";
    import RefreshCwIcon from "@lucide/svelte/icons/refresh-cw";
    import TriangleAlertIcon from "@lucide/svelte/icons/triangle-alert";
    import { toast } from "#lib/toast.svelte";
    import Banner from "#lib/components/app/Banner.svelte";
    import EmptyState from "#lib/components/app/EmptyState.svelte";
    import FilterChips from "#lib/components/app/FilterChips.svelte";
    import PullToRefresh from "#lib/components/app/PullToRefresh.svelte";
    import SelectionBar from "#lib/components/app/SelectionBar.svelte";
    import StatusCard from "#lib/components/app/StatusCard.svelte";
    import BottomNav from "#lib/components/layout/BottomNav.svelte";
    import ScreenHeader from "#lib/components/layout/ScreenHeader.svelte";
    import { Button } from "#lib/components/ui/button";
    import { Skeleton } from "#lib/components/ui/skeleton";
    import { formatAge, formatCount } from "#lib/format";
    import { getLibrary } from "#lib/state/library.svelte";
    import { getSession } from "#lib/state/session.svelte";
    import type { StatusItem } from "#lib/types";
    import {
        consumePendingScrollKey,
        markViewerFromStatuses,
    } from "#lib/navigation";

    const session = getSession();
    const library = getLibrary();

    let selectMode = $state(false);
    let saveNotice = $state<string | null>(null);
    let justChecked = $state(false);
    let noticeTimer: ReturnType<typeof setTimeout> | null = null;
    let checkTimer: ReturnType<typeof setTimeout> | null = null;
    const selecting = $derived(selectMode || library.selecting);

    afterNavigate(() => {
        const key = consumePendingScrollKey();
        if (!key) return;
        document
            .querySelector(`[data-status-key="${CSS.escape(key)}"]`)
            ?.scrollIntoView({ block: "center" });
    });

    onMount(async () => {
        await session.refresh();
        if (!session.hasFolder) {
            await goto("/onboarding");
            return;
        }
        // Returning from the viewer must not blank the grid or re-read the folder,
        // but the saved badges may have changed there.
        if (library.items.length === 0) await library.load();
        else await library.refreshSavedKeys().catch(() => {});
        void session.bridge.prefetchThumbnails({
            keys: library.items.slice(0, 12).map((item) => item.key),
        });
    });

    onDestroy(() => {
        if (noticeTimer) clearTimeout(noticeTimer);
        if (checkTimer) clearTimeout(checkTimer);
    });

    function open(item: StatusItem): void {
        void library.markOpened(item.key);
        markViewerFromStatuses();
        void goto(`/viewer/${encodeURIComponent(item.key)}`);
    }

    function toggle(item: StatusItem): void {
        selectMode = true;
        library.toggle(item.key);
    }

    function cancelSelection(): void {
        selectMode = false;
        library.clearSelection();
    }

    function toggleSelectMode(): void {
        if (selecting) cancelSelection();
        else selectMode = true;
    }

    function showNotice(text: string): void {
        saveNotice = text;
        if (noticeTimer) clearTimeout(noticeTimer);
        noticeTimer = setTimeout(() => (saveNotice = null), 5000);
    }

    async function saveSelection(): Promise<void> {
        const result = await library.saveSelected();
        selectMode = false;
        if (!result) return;
        const parts: string[] = [];
        if (result.saved > 0)
            parts.push(`Saved ${formatCount(result.saved, "status")}`);
        if ((result.skipped ?? 0) > 0) {
            parts.push(
                `${formatCount(result.skipped ?? 0, "status")} already saved`,
            );
        }
        if (result.failed > 0) parts.push(`${result.failed} failed`);
        if (parts.length > 0)
            showNotice(`${parts.join(" · ")} · ${session.saveDestination}`);
    }

    async function shareSelected(): Promise<void> {
        const first = library.selectedItems[0];
        if (!first) return;
        if (library.selectedItems.length > 1) {
            toast("Sharing the first selected status", {
                description: "Android shares one file at a time here.",
            });
        }
        await library.share(first);
    }

    async function refresh(): Promise<void> {
        await library.load({ silent: true });
        justChecked = true;
        if (checkTimer) clearTimeout(checkTimer);
        checkTimer = setTimeout(() => (justChecked = false), 5000);
    }
</script>

<main
    class="inset-top-header mx-auto flex min-h-dvh w-full max-w-md flex-col gap-4 px-4 pb-[calc(5.5rem_+_env(safe-area-inset-bottom))]"
>
    <ScreenHeader
        title="Statuses"
        subtitle="Newest first. WhatsApp deletes them after a day."
    >
        {#snippet actions()}
            <Button
                variant="ghost"
                size="icon"
                class="size-12"
                aria-label="Refresh"
                onclick={refresh}
                disabled={library.refreshing}
            >
                <RefreshCwIcon
                    class={["size-5", library.refreshing && "animate-spin"]}
                    aria-hidden="true"
                />
            </Button>
            <Button
                variant={selecting ? "secondary" : "ghost"}
                size="sm"
                class="h-11 gap-1.5 rounded-full px-3"
                aria-label={selecting ? "Done selecting" : "Select statuses"}
                aria-pressed={selecting}
                onclick={toggleSelectMode}
                disabled={library.items.length === 0}
            >
                {#if selecting}
                    <CheckIcon class="size-4" aria-hidden="true" />
                    Done
                {:else}
                    <ListChecksIcon class="size-5" aria-hidden="true" />
                    <span>Select</span>
                {/if}
            </Button>
        {/snippet}
    </ScreenHeader>

    {#if saveNotice}
        <div
            class="bg-primary/10 text-primary flex items-center gap-2 rounded-xl px-3 py-2 text-sm"
            role="status"
        >
            <CheckIcon class="size-4 shrink-0" aria-hidden="true" />
            <span class="min-w-0 flex-1">{saveNotice}</span>
            <Button
                variant="link"
                size="sm"
                class="h-11"
                onclick={() => void session.openSaveFolder()}
            >
                Open
            </Button>
        </div>
    {/if}

    {#if session.error?.code === "FOLDER_NOT_GRANTED" || library.error?.code === "FOLDER_NOT_GRANTED"}
        <Banner
            message="Folder access was lost. Reconnect to keep seeing statuses."
            actionLabel="Reconnect"
            onaction={() => goto("/onboarding")}
        />
    {/if}

    {#if library.items.length > 0}
        <FilterChips
            value={library.filter}
            counts={library.counts}
            onchange={(value) => library.setFilter(value)}
        />
        {#if selecting}
            <p class="text-primary -mt-2 text-xs font-medium">
                Tap statuses to select them{library.selected.size > 0
                    ? ` · ${formatCount(library.selected.size, "selected")}`
                    : ""}
            </p>
        {:else}
            <p class="text-muted-foreground -mt-2 text-xs" aria-live="polite">
                {#if justChecked}
                    Just checked
                {:else if session.monitoring.lastRunAt}
                    Last checked {formatAge(session.monitoring.lastRunAt)}
                {:else}
                    Not checked yet
                {/if}
            </p>
        {/if}
    {/if}

    {#if library.loading}
        <div
            class="grid grid-cols-3 gap-2 sm:grid-cols-4"
            aria-busy="true"
            aria-label="Loading statuses"
        >
            {#each Array(9) as _, index (index)}
                <Skeleton class="aspect-square rounded-lg" />
            {/each}
        </div>
    {:else if library.error}
        <EmptyState
            Icon={TriangleAlertIcon}
            title={library.error.title}
            body={library.error.body}
        >
            <Button class="h-11" onclick={() => library.load()}>
                Try again
            </Button>
        </EmptyState>
    {:else if library.items.length === 0}
        <EmptyState
            Icon={ImagesIcon}
            title="No statuses yet"
            body="View a status in WhatsApp, then come back. Only statuses you have opened appear here."
        >
            <Button variant="outline" class="h-11" onclick={refresh}>
                Check folder
            </Button>
        </EmptyState>
    {:else if library.filtered.length === 0}
        <EmptyState
            Icon={ImagesIcon}
            title="Nothing in this filter"
            body="Try another filter."
        />
    {:else}
        <PullToRefresh onrefresh={refresh}>
            <div class="grid grid-cols-3 gap-2 sm:grid-cols-4">
                {#each library.filtered as item (item.key)}
                    <StatusCard
                        {item}
                        isNew={library.newKeys.has(item.key)}
                        saved={library.savedKeys.has(item.key)}
                        selected={library.selected.has(item.key)}
                        selectionMode={selecting}
                        onopen={open}
                        ontoggle={toggle}
                    />
                {/each}
            </div>
        </PullToRefresh>
    {/if}
</main>

{#if library.selecting}
    <SelectionBar
        count={library.selected.size}
        bytes={library.selectedBytes}
        saving={library.saving || library.stopping}
        progress={library.saveProgress}
        onsave={saveSelection}
        onshare={shareSelected}
        oncancel={cancelSelection}
        onstop={() => library.cancelSave()}
    />
{:else}
    <BottomNav />
{/if}
