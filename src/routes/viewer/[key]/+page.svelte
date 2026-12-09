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
    import { onDestroy, onMount } from "svelte";
    import { Button } from "#lib/components/ui/button";
    import ZoomableImage from "#lib/components/app/ZoomableImage.svelte";
    import * as Carousel from "#lib/components/ui/carousel/index.js";
    import type {
        CarouselAPI,
        CarouselOptions,
    } from "#lib/components/ui/carousel/context.js";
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
    import {
        backToStatuses,
        clearViewerFromStatuses,
        noteViewerKey,
    } from "#lib/navigation";
    import { kindArticle, kindLabel } from "#lib/media";
    import { toAppError } from "#lib/native/errors";
    import { getLibrary } from "#lib/state/library.svelte";
    import { getSession } from "#lib/state/session.svelte";

    const library = getLibrary();
    const session = getSession();

    // SvelteKit already decodes route params; decoding again throws on a stray "%".
    const key = $derived(page.params.key ?? "");
    const item = $derived(library.byKey(key));

    // The carousel pages through the same list the grid showed, and the route is
    // kept in step with it so back, deep links and saves always see one item.
    const slides = $derived.by(() => {
        const list = library.filtered;
        const open = library.byKey(key);
        // A deep link may point outside the current filter; keep it paged anyway.
        if (open && !list.some((slide) => slide.key === open.key))
            return [open, ...list];
        return list;
    });
    const routeIndex = $derived(slides.findIndex((slide) => slide.key === key));
    const total = $derived(slides.length);

    let api = $state<CarouselAPI>();
    let current = $state(0);
    let previewUrl = $state<string | null>(null);
    let previewToken = $state<string | null>(null);
    let mediaError = $state<string | null>(null);
    let infoOpen = $state(false);
    let imageZoomed = $state(false);
    let dialogEl = $state<HTMLElement | null>(null);

    const saved = $derived(item ? library.savedKeys.has(item.key) : false);

    // Only read when embla initialises; later route changes are followed below.
    // svelte-ignore state_referenced_locally
    const startIndex = Math.max(
        0,
        slides.findIndex((slide) => slide.key === key),
    );

    const carouselOptions: CarouselOptions = {
        align: "center",
        containScroll: "trimSnaps",
        startIndex,
        // Read at gesture time: while zoomed, the image owns the pointer.
        watchDrag: () => !imageZoomed,
    };

    // Keep `current` in step with embla; reInit drops listeners, so re-register.
    $effect(() => {
        if (!api) return;
        slides.length;
        api.reInit();
        const onSelect = () => {
            current = api!.selectedScrollSnap();
        };
        onSelect();
        api.on("select", onSelect);
        api.on("reInit", onSelect);
        return () => {
            api?.off("select", onSelect);
            api?.off("reInit", onSelect);
        };
    });

    // Route changed from outside (deep link, back into the viewer) -> page there.
    $effect(() => {
        if (!api) return;
        const target = slides.findIndex((slide) => slide.key === key);
        if (target >= 0 && target !== api.selectedScrollSnap())
            api.scrollTo(target, true);
    });

    // Swiped or paged -> update the route without pushing history entries.
    $effect(() => {
        const keyAt = slides[current]?.key;
        if (!api || !keyAt || keyAt === key) return;
        void goto(`/viewer/${encodeURIComponent(keyAt)}`, {
            replace: true,
        });
    });

    onDestroy(() => clearViewerFromStatuses());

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
        if (currentKey) {
            noteViewerKey(currentKey);
            untrack(() => void library.markOpened(currentKey));
        }
    });

    const label = $derived(
        item
            ? `${kindArticle(item.kind)}, ${formatBytes(item.size)}, ${formatExpiry(item.expiresAt) ?? "expires soon"}`
            : "Status",
    );

    const FOCUSABLE =
        'a[href], button:not([disabled]), input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])';

    function onKeydown(event: KeyboardEvent): void {
        if (event.key === "Escape") {
            event.preventDefault();
            event.stopPropagation();
            backToStatuses();
            return;
        }
        if (event.key === "ArrowLeft") {
            event.preventDefault();
            api?.scrollPrev();
            return;
        }
        if (event.key === "ArrowRight") {
            event.preventDefault();
            api?.scrollNext();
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
            onclick={() => backToStatuses()}
        >
            <ArrowLeftIcon class="size-5" aria-hidden="true" />
        </Button>
        <p class="flex-1 text-sm font-medium tabular-nums" aria-live="polite">
            {#if item && routeIndex >= 0}
                {routeIndex + 1} of {total}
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
        class="relative flex min-h-0 flex-1 flex-col overflow-hidden"
        role="group"
        aria-label="Status media"
    >
        {#if slides.length > 0}
            <Carousel.Root
                opts={carouselOptions}
                setApi={(next) => (api = next)}
                class="min-h-0 flex-1 [&>div]:h-full"
            >
                <Carousel.Content class="-ms-0 h-full">
                    {#each slides as slide, i (slide.key)}
                        <Carousel.Item
                            class="flex h-full items-center justify-center px-4 ps-0"
                            aria-label="{i + 1} of {slides.length}"
                        >
                            {#if slide.key === item?.key}
                                {#if mediaError}
                                    <div
                                        class="flex flex-col items-center gap-3 text-center"
                                    >
                                        <TriangleAlertIcon
                                            class="text-warning size-10"
                                            aria-hidden="true"
                                        />
                                        <p class="text-sm font-medium">
                                            {mediaError}
                                        </p>
                                        <p
                                            class="text-muted-foreground max-w-xs text-xs"
                                        >
                                            This format can't be played here.
                                            You can still save or share it.
                                        </p>
                                    </div>
                                {:else if !previewUrl}
                                    <LoaderIcon
                                        class="text-muted-foreground size-6 animate-spin"
                                        aria-label="Loading media"
                                    />
                                {:else if slide.kind === "video"}
                                    <!-- svelte-ignore a11y_media_has_caption -->
                                    <!-- Status videos have no caption track; the app does not pretend to have one. -->
                                    <video
                                        src={previewUrl}
                                        poster={slide.thumbUrl ?? undefined}
                                        controls
                                        playsinline
                                        preload="metadata"
                                        class="max-h-full w-full rounded-lg"
                                        aria-label={label}
                                        onerror={() =>
                                            (mediaError =
                                                "Can't play this video")}
                                    ></video>
                                {:else if slide.kind === "audio"}
                                    <div
                                        class="flex w-full max-w-sm flex-col items-center gap-6"
                                    >
                                        <div
                                            class="bg-accent text-accent-foreground flex size-24 items-center justify-center rounded-full"
                                        >
                                            <MicIcon
                                                class="size-10"
                                                aria-hidden="true"
                                            />
                                        </div>
                                        <audio
                                            src={previewUrl}
                                            controls
                                            class="w-full"
                                            aria-label={label}
                                            onerror={() =>
                                                (mediaError =
                                                    "Can't play this voice note")}
                                        ></audio>
                                    </div>
                                {:else if slide.kind === "image"}
                                    {#key slide.key}
                                        <ZoomableImage
                                            src={previewUrl}
                                            alt={label}
                                            onzoomchange={(next) =>
                                                (imageZoomed = next)}
                                        />
                                    {/key}
                                {:else}
                                    <p class="text-muted-foreground text-sm">
                                        This file can't be previewed here.
                                    </p>
                                {/if}
                            {:else}
                                <div
                                    class="flex size-full items-center justify-center"
                                >
                                    {#if slide.thumbUrl}
                                        <img
                                            src={slide.thumbUrl}
                                            alt=""
                                            class="max-h-full max-w-full rounded-lg object-contain opacity-50"
                                            draggable="false"
                                        />
                                    {:else}
                                        <span
                                            class="text-muted-foreground text-xs"
                                        >
                                            {kindLabel(slide.kind)}
                                        </span>
                                    {/if}
                                </div>
                            {/if}
                        </Carousel.Item>
                    {/each}
                </Carousel.Content>
            </Carousel.Root>
        {:else if library.loading}
            <div class="flex flex-1 items-center justify-center">
                <LoaderIcon
                    class="text-muted-foreground size-6 animate-spin"
                    aria-label="Loading"
                />
            </div>
        {:else}
            <div
                class="flex flex-1 flex-col items-center justify-center gap-3 text-center"
            >
                <TriangleAlertIcon
                    class="text-muted-foreground size-10"
                    aria-hidden="true"
                />
                <h1 class="text-lg font-semibold">This status expired</h1>
                <p class="text-muted-foreground max-w-xs text-sm">
                    WhatsApp deleted it. Try the next one.
                </p>
                <Button class="h-11" onclick={() => backToStatuses()}>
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
                    onclick={() => library.save([item.key])}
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
