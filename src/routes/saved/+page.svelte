<script lang="ts">
    import { onMount } from "svelte";
    import { goto } from "$app/navigation";
    import BookmarkIcon from "@lucide/svelte/icons/bookmark";
    import FolderOpenIcon from "@lucide/svelte/icons/folder-open";
    import TrashIcon from "@lucide/svelte/icons/trash";
    import TriangleAlertIcon from "@lucide/svelte/icons/triangle-alert";
    import { toast } from "#lib/toast.svelte";
    import EmptyState from "#lib/components/app/EmptyState.svelte";
    import FilterChips from "#lib/components/app/FilterChips.svelte";
    import SavedCard from "#lib/components/app/SavedCard.svelte";
    import BottomNav from "#lib/components/layout/BottomNav.svelte";
    import ScreenHeader from "#lib/components/layout/ScreenHeader.svelte";
    import {
        AlertDialog,
        AlertDialogContent,
        AlertDialogDescription,
        AlertDialogFooter,
        AlertDialogHeader,
        AlertDialogTitle,
    } from "#lib/components/ui/alert-dialog";
    import { Button } from "#lib/components/ui/button";
    import { Skeleton } from "#lib/components/ui/skeleton";
    import { formatBytes, formatCount } from "#lib/format";
    import { toAppError } from "#lib/native/errors";
    import { getLibrary } from "#lib/state/library.svelte";
    import { getSession } from "#lib/state/session.svelte";
    import type { AppError, FilterKind, SavedItem } from "#lib/types";

    const session = getSession();
    const library = getLibrary();

    let items = $state.raw<SavedItem[]>([]);
    let loading = $state(true);
    let error = $state<AppError | null>(null);
    let filter = $state<FilterKind>("all");
    let selected = $state<Set<string>>(new Set());
    let manageMode = $state(false);
    let confirmOpen = $state(false);

    const counts = $derived.by(() => {
        const counts = { all: items.length, image: 0, video: 0, audio: 0 };
        for (const item of items) {
            if (item.kind === "image") counts.image++;
            else if (item.kind === "video") counts.video++;
            else if (item.kind === "audio") counts.audio++;
        }
        return counts;
    });

    const filtered = $derived(
        filter === "all" ? items : items.filter((item) => item.kind === filter),
    );
    const totalBytes = $derived(
        items.reduce((total, item) => total + item.size, 0),
    );
    const destination = $derived(session.saveDestination);

    onMount(async () => {
        await session.refresh();
        await load();
    });

    async function load(): Promise<void> {
        loading = true;
        try {
            items = await session.bridge.listSaved();
            error = null;
        } catch (caught) {
            error = toAppError(caught);
        } finally {
            loading = false;
        }
    }

    function exitManageMode(): void {
        manageMode = false;
        selected = new Set();
    }

    function toggleManageMode(): void {
        if (manageMode) exitManageMode();
        else manageMode = true;
    }

    function toggle(item: SavedItem): void {
        manageMode = true;
        const next = new Set(selected);
        if (next.has(item.uri)) next.delete(item.uri);
        else next.add(item.uri);
        selected = next;
    }

    function open(item: SavedItem): void {
        void session.bridge.openSaved({ uri: item.uri }).catch((caught) => {
            const appError = toAppError(caught);
            toast.error(appError.title, { description: appError.body });
        });
    }

    async function openFolder(): Promise<void> {
        try {
            await session.openSaveFolder();
        } catch (caught) {
            const appError = toAppError(caught);
            toast.error(appError.title, { description: appError.body });
        }
    }

    async function deleteSelected(): Promise<void> {
        // Close first: the dialog must never linger over an empty selection.
        confirmOpen = false;
        const uris = [...selected];
        if (uris.length === 0) return;
        try {
            await session.bridge.deleteSaved({ uris });
            toast.success(`Deleted ${formatCount(uris.length, "item")}`);
            exitManageMode();
            await load();
            await library.refreshSavedKeys().catch(() => {});
        } catch (caught) {
            const appError = toAppError(caught);
            toast.error(appError.title, { description: appError.body });
        }
    }

    function cancelDelete(): void {
        confirmOpen = false;
    }
</script>

<main
    class="inset-top-header mx-auto flex min-h-dvh w-full max-w-md flex-col gap-4 px-4 pb-[calc(5.5rem_+_env(safe-area-inset-bottom))]"
>
    <ScreenHeader
        title="Saved"
        subtitle="Files you saved. They stay if you uninstall the app."
    >
        {#snippet actions()}
            {#if items.length > 0}
                <Button
                    variant={manageMode ? "secondary" : "ghost"}
                    size="sm"
                    class="h-11 rounded-full px-3"
                    aria-pressed={manageMode}
                    aria-label={manageMode
                        ? "Done selecting"
                        : "Select saved files"}
                    onclick={toggleManageMode}
                >
                    {manageMode ? "Done" : "Select"}
                </Button>
            {/if}
        {/snippet}
    </ScreenHeader>

    {#if items.length > 0}
        <div
            class="bg-card flex items-center justify-between rounded-xl border px-3 py-2.5"
        >
            <div class="min-w-0">
                <p class="text-sm font-medium tabular-nums">
                    {formatBytes(totalBytes)} · {formatCount(
                        items.length,
                        "file",
                    )}
                </p>
                <p class="text-muted-foreground truncate text-xs">
                    {destination}
                </p>
            </div>
            <Button
                variant="ghost"
                size="sm"
                class="h-11 shrink-0"
                onclick={openFolder}
            >
                <FolderOpenIcon class="size-4" aria-hidden="true" />
                Open
            </Button>
        </div>
        <FilterChips
            value={filter}
            {counts}
            onchange={(value) => (filter = value)}
        />
    {/if}

    {#if loading}
        <div
            class="grid grid-cols-3 gap-2 sm:grid-cols-4"
            aria-busy="true"
            aria-label="Loading saved statuses"
        >
            {#each Array(6) as _, index (index)}
                <Skeleton class="aspect-square rounded-lg" />
            {/each}
        </div>
    {:else if error}
        <EmptyState
            Icon={TriangleAlertIcon}
            title={error.title}
            body={error.body}
        >
            <Button class="h-11" onclick={load}>Try again</Button>
        </EmptyState>
    {:else if items.length === 0}
        <EmptyState
            Icon={BookmarkIcon}
            title="Nothing saved yet"
            body="Tap Save on a status and it lands in {destination}."
        >
            <Button class="h-11" onclick={() => goto("/statuses")}>
                Browse statuses
            </Button>
        </EmptyState>
    {:else if filtered.length === 0}
        <EmptyState
            Icon={BookmarkIcon}
            title="Nothing in this filter"
            body="Try another filter."
        />
    {:else}
        <div class="grid grid-cols-3 gap-2 sm:grid-cols-4">
            {#each filtered as item (item.uri)}
                <SavedCard
                    {item}
                    selected={selected.has(item.uri)}
                    {manageMode}
                    onopen={open}
                    ontoggle={toggle}
                />
            {/each}
        </div>
    {/if}
</main>

{#if manageMode && selected.size > 0}
    <div
        class="bg-popover text-popover-foreground fixed inset-x-0 bottom-0 z-50 border-t shadow-lg"
        style="padding-bottom: max(0.5rem, env(safe-area-inset-bottom));"
    >
        <div class="mx-auto flex max-w-md items-center gap-2 px-4 pt-2">
            <p class="flex-1 text-sm font-medium">
                {formatCount(selected.size, "selected", "selected")}
            </p>
            <Button
                variant="ghost"
                size="sm"
                class="h-11"
                onclick={exitManageMode}
            >
                Cancel
            </Button>
            <Button
                variant="destructive"
                size="sm"
                class="h-11"
                disabled={selected.size === 0}
                onclick={() => (confirmOpen = true)}
            >
                <TrashIcon class="size-4" aria-hidden="true" />
                Delete
            </Button>
        </div>
    </div>
{:else}
    <BottomNav />
{/if}

<AlertDialog bind:open={confirmOpen}>
    <AlertDialogContent>
        <AlertDialogHeader>
            <AlertDialogTitle>
                Delete {formatCount(selected.size, "item")}?
            </AlertDialogTitle>
            <AlertDialogDescription>
                This removes them from {destination}. It cannot be undone.
            </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
            <Button variant="outline" class="h-11" onclick={cancelDelete}>
                Cancel
            </Button>
            <Button variant="destructive" class="h-11" onclick={deleteSelected}>
                <TrashIcon class="size-4" aria-hidden="true" />
                Delete
            </Button>
        </AlertDialogFooter>
    </AlertDialogContent>
</AlertDialog>
