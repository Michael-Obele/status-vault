<script lang="ts">
    import { goto } from "$app/navigation";
    import { page } from "$app/state";
    import ArrowLeftIcon from "@lucide/svelte/icons/arrow-left";
    import EllipsisIcon from "@lucide/svelte/icons/ellipsis";
    import LoaderIcon from "@lucide/svelte/icons/loader-circle";
    import MicIcon from "@lucide/svelte/icons/mic";
    import ShareIcon from "@lucide/svelte/icons/share";
    import DownloadIcon from "@lucide/svelte/icons/download";
    import InfoIcon from "@lucide/svelte/icons/info";
    import TriangleAlertIcon from "@lucide/svelte/icons/triangle-alert";
    import { untrack } from "svelte";
    import { onMount } from "svelte";
    import { Button } from "#lib/components/ui/button";
    import ZoomableImage from "#lib/components/app/ZoomableImage.svelte";
    import {
        DropdownMenu,
        DropdownMenuContent,
        DropdownMenuItem,
        DropdownMenuTrigger,
    } from "#lib/components/ui/dropdown-menu";
    import {
        Sheet,
        SheetContent,
        SheetHeader,
        SheetTitle,
    } from "#lib/components/ui/sheet";
    import { formatBytes, formatDateTime, formatExpiry } from "#lib/format";
    import { kindArticle, kindLabel } from "#lib/media";
    import { toAppError } from "#lib/native/errors";
    import { getLibrary } from "#lib/state/library.svelte";
    import { getSession } from "#lib/state/session.svelte";

    const library = getLibrary();
    const session = getSession();

    // SvelteKit already decodes route params; decoding again throws on a stray "%".
    const key = $derived(page.params.key ?? "");
    const item = $derived(library.byKey(key));
    const index = $derived(library.indexOf(key));
    const total = $derived(library.filtered.length);

    let previewUrl = $state<string | null>(null);
    let previewToken = $state<string | null>(null);
    let mediaError = $state<string | null>(null);
    let infoOpen = $state(false);
    let imageZoomed = $state(false);
    let dialogEl = $state<HTMLElement | null>(null);

    const saved = $derived(item ? library.savedKeys.has(item.key) : false);

    onMount(async () => {
        dialogEl?.focus();
        await session.refresh();
        if (!library.byKey(key)) await library.load();
        else await library.refreshSavedKeys().catch(() => {});
    });

    $effect(() => {
        const current = item;
        if (!current) return;
        let cancelled = false;
        mediaError = null;
        imageZoomed = false;
        void session.bridge
            .preparePreview({ key: current.key })
            .then(({ url, token }) => {
                if (cancelled) {
                    void session.bridge.releasePreview({ token });
                    return;
                }
                previewUrl = url;
                previewToken = token;
            })
            .catch((error) => {
                if (!cancelled) mediaError = toAppError(error).title;
            });
        return () => {
            cancelled = true;
            if (previewToken) {
                void session.bridge.releasePreview({ token: previewToken });
                previewToken = null;
            }
            previewUrl = null;
        };
    });

    $effect(() => {
        const currentKey = item?.key;
        if (currentKey) untrack(() => void library.markOpened(currentKey));
    });

    const label = $derived(
        item
            ? `${kindArticle(item.kind)}, ${formatBytes(item.size)}, ${formatExpiry(item.expiresAt) ?? "expires soon"}`
            : "Status",
    );

    let start: { x: number; y: number; width: number } | null = null;
    const activePointers = new Set<number>();

    function onZoomChange(next: boolean): void {
        imageZoomed = next;
        if (next) start = null;
    }

    function pointerDown(event: PointerEvent): void {
        activePointers.add(event.pointerId);
        if (!event.isPrimary || imageZoomed || activePointers.size > 1) {
            start = null;
            return;
        }
        const rect = (
            event.currentTarget as HTMLElement
        ).getBoundingClientRect();
        // Leave the screen edges to Android's back gesture.
        const x = event.clientX - rect.left;
        if (x < rect.width * 0.15 || x > rect.width * 0.85) {
            start = null;
            return;
        }
        start = { x: event.clientX, y: event.clientY, width: rect.width };
    }

    function pointerUp(event: PointerEvent): void {
        activePointers.delete(event.pointerId);
        if (!event.isPrimary || imageZoomed) {
            start = null;
            return;
        }
        if (!start) return;
        const dx = event.clientX - start.x;
        const dy = event.clientY - start.y;
        const threshold = Math.min(80, start.width * 0.2);
        if (Math.abs(dx) > threshold && Math.abs(dx) > Math.abs(dy) * 1.5)
            move(dx < 0 ? 1 : -1);
        start = null;
    }

    function pointerCancel(event: PointerEvent): void {
        activePointers.delete(event.pointerId);
        start = null;
    }

    function move(direction: -1 | 1): void {
        const nextKey = library.neighbour(key, direction);
        if (!nextKey) return;
        void goto(`/viewer/${encodeURIComponent(nextKey)}`, {
            replaceState: true,
        });
    }

    async function save(): Promise<void> {
        if (!item) return;
        await library.save([item.key]);
    }

    const FOCUSABLE =
        'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

    function onKeydown(event: KeyboardEvent): void {
        if (event.key === "Escape") {
            event.preventDefault();
            event.stopPropagation();
            void goto("/statuses");
            return;
        }
        if (event.key !== "Tab" || !dialogEl) return;
        const nodes = [
            ...dialogEl.querySelectorAll<HTMLElement>(FOCUSABLE),
        ].filter((node) => node.getClientRects().length > 0);
        if (nodes.length === 0) {
            event.preventDefault();
            dialogEl.focus();
            return;
        }
        const first = nodes[0];
        const last = nodes[nodes.length - 1];
        const active = document.activeElement;
        if (event.shiftKey && (active === first || active === dialogEl)) {
            event.preventDefault();
            last.focus();
        } else if (!event.shiftKey && active === last) {
            event.preventDefault();
            first.focus();
        }
    }
</script>

<div
    class="bg-background flex h-dvh flex-col"
    role="dialog"
    aria-modal="true"
    aria-label="Status viewer"
    tabindex="-1"
    bind:this={dialogEl}
    onkeydown={onKeydown}
>
    <header class="inset-top-header flex items-center gap-1 px-2 pb-1">
        <Button
            variant="ghost"
            size="icon"
            class="size-12"
            aria-label="Back to statuses"
            onclick={() => goto("/statuses")}
        >
            <ArrowLeftIcon class="size-5" aria-hidden="true" />
        </Button>
        <p class="flex-1 text-sm font-medium tabular-nums" aria-live="polite">
            {#if item}
                {index + 1} of {total}
            {:else}
                Status
            {/if}
        </p>
        {#if item}
            <DropdownMenu>
                <DropdownMenuTrigger
                    class="focus-visible:ring-ring hover:bg-muted inline-flex size-12 items-center justify-center rounded-lg outline-none focus-visible:ring-2"
                    aria-label="More actions"
                >
                    <EllipsisIcon class="size-5" aria-hidden="true" />
                </DropdownMenuTrigger>
                <DropdownMenuContent align="end">
                    <DropdownMenuItem onSelect={() => (infoOpen = true)}>
                        Info
                    </DropdownMenuItem>
                    <DropdownMenuItem onSelect={() => library.share(item)}>
                        Share
                    </DropdownMenuItem>
                </DropdownMenuContent>
            </DropdownMenu>
        {/if}
    </header>

    <div
        class="relative flex min-h-0 flex-1 items-center justify-center overflow-hidden px-4"
        style="touch-action: pan-y; -webkit-user-select: none; user-select: none;"
        role="group"
        aria-label="Status media"
        onpointerdown={pointerDown}
        onpointerup={pointerUp}
        onpointercancel={pointerCancel}
    >
        {#if item}
            {#if mediaError}
                <div class="flex flex-col items-center gap-3 text-center">
                    <TriangleAlertIcon
                        class="text-warning size-10"
                        aria-hidden="true"
                    />
                    <p class="text-sm font-medium">{mediaError}</p>
                    <p class="text-muted-foreground max-w-xs text-xs">
                        This format can't be played here. You can still save or
                        share it.
                    </p>
                </div>
            {:else if !previewUrl}
                <LoaderIcon
                    class="text-muted-foreground size-6 animate-spin"
                    aria-label="Loading media"
                />
            {:else if item.kind === "video"}
                <!-- svelte-ignore a11y_media_has_caption -->
                <!-- Status videos have no caption track; the app does not pretend to have one. -->
                <video
                    src={previewUrl}
                    poster={item.thumbUrl ?? undefined}
                    controls
                    playsinline
                    preload="metadata"
                    class="max-h-full w-full rounded-lg"
                    aria-label={label}
                    onerror={() => (mediaError = "Can't play this video")}
                ></video>
            {:else if item.kind === "audio"}
                <div class="flex w-full max-w-sm flex-col items-center gap-6">
                    <div
                        class="bg-accent text-accent-foreground flex size-24 items-center justify-center rounded-full"
                    >
                        <MicIcon class="size-10" aria-hidden="true" />
                    </div>
                    <audio
                        src={previewUrl}
                        controls
                        class="w-full"
                        aria-label={label}
                        onerror={() =>
                            (mediaError = "Can't play this voice note")}
                    ></audio>
                </div>
            {:else if item.kind === "image"}
                {#key item.key}
                    <ZoomableImage
                        src={previewUrl}
                        alt={label}
                        onzoomchange={onZoomChange}
                    />
                {/key}
            {:else}
                <p class="text-muted-foreground text-sm">
                    This file can't be previewed here.
                </p>
            {/if}
        {:else if library.loading}
            <LoaderIcon
                class="text-muted-foreground size-6 animate-spin"
                aria-label="Loading"
            />
        {:else}
            <div class="flex flex-col items-center gap-3 text-center">
                <TriangleAlertIcon
                    class="text-muted-foreground size-10"
                    aria-hidden="true"
                />
                <h1 class="text-lg font-semibold">This status expired</h1>
                <p class="text-muted-foreground max-w-xs text-sm">
                    WhatsApp deleted it. Try the next one.
                </p>
                <Button class="h-11" onclick={() => goto("/statuses")}>
                    Back to statuses
                </Button>
            </div>
        {/if}
    </div>

    {#if item}
        <footer class="px-4 pb-[max(1rem,env(safe-area-inset-bottom))]">
            <p class="text-muted-foreground text-center text-xs">
                {[
                    kindLabel(item.kind),
                    formatBytes(item.size),
                    formatExpiry(item.expiresAt),
                ]
                    .filter(Boolean)
                    .join(" · ")}
            </p>
            <div class="mt-3 grid grid-cols-3 gap-2">
                <Button
                    variant="outline"
                    class="h-12"
                    onclick={save}
                    disabled={library.saving || saved}
                >
                    <DownloadIcon class="size-4" aria-hidden="true" />
                    {library.saving ? "Saving..." : saved ? "Saved" : "Save"}
                </Button>
                <Button
                    variant="outline"
                    class="h-12"
                    onclick={() => library.share(item)}
                >
                    <ShareIcon class="size-4" aria-hidden="true" />
                    Share
                </Button>
                <Button
                    variant="outline"
                    class="h-12"
                    onclick={() => (infoOpen = true)}
                >
                    <InfoIcon class="size-4" aria-hidden="true" />
                    Info
                </Button>
            </div>
        </footer>
    {/if}
</div>

<Sheet bind:open={infoOpen}>
    <SheetContent
        side="bottom"
        class="rounded-t-3xl pb-[calc(env(safe-area-inset-bottom)+1rem)]"
    >
        <SheetHeader>
            <SheetTitle>Status details</SheetTitle>
        </SheetHeader>
        {#if item}
            <dl class="divide-border divide-y px-4 text-sm">
                <div class="flex items-center justify-between py-2">
                    <dt class="text-muted-foreground">Type</dt>
                    <dd>{kindLabel(item.kind)}</dd>
                </div>
                <div class="flex items-center justify-between py-2">
                    <dt class="text-muted-foreground">Size</dt>
                    <dd class="tabular-nums">{formatBytes(item.size)}</dd>
                </div>
                <div class="flex items-center justify-between py-2">
                    <dt class="text-muted-foreground">Added</dt>
                    <dd>{formatDateTime(item.modifiedAt)}</dd>
                </div>
                <div class="flex items-center justify-between py-2">
                    <dt class="text-muted-foreground">Expires</dt>
                    <dd>{formatExpiry(item.expiresAt) ?? "Unknown"}</dd>
                </div>
                <div class="flex items-center justify-between py-2">
                    <dt class="text-muted-foreground">From</dt>
                    <dd>
                        {item.flavor === "business"
                            ? "WhatsApp Business"
                            : "WhatsApp"}
                    </dd>
                </div>
            </dl>
        {/if}
    </SheetContent>
</Sheet>
