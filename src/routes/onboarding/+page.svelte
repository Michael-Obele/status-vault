<script lang="ts">
    import { goto } from "$app/navigation";
    import { onDestroy } from "svelte";
    import BellIcon from "@lucide/svelte/icons/bell";
    import CheckIcon from "@lucide/svelte/icons/check";
    import CopyIcon from "@lucide/svelte/icons/copy";
    import FolderIcon from "@lucide/svelte/icons/folder";
    import LoaderIcon from "@lucide/svelte/icons/loader-circle";
    import ShieldCheckIcon from "@lucide/svelte/icons/shield-check";
    import {
        Alert,
        AlertDescription,
        AlertTitle,
    } from "#lib/components/ui/alert";
    import { Button } from "#lib/components/ui/button";
    import {
        Sheet,
        SheetContent,
        SheetDescription,
        SheetHeader,
        SheetTitle,
    } from "#lib/components/ui/sheet";
    import { toAppError } from "#lib/native/errors";
    import { getSession } from "#lib/state/session.svelte";
    import type { AppError, FolderFlavor } from "#lib/types";

    const session = getSession();
    let shownFlavor = $state<FolderFlavor>("whatsapp");
    const STATUS_PATH = $derived(
        `Android/media/${shownFlavor === "business" ? "com.whatsapp.w4b" : "com.whatsapp"}/WhatsApp/Media/.Statuses`,
    );
    const pathParts = $derived(STATUS_PATH.split("/"));

    let step = $state<"welcome" | "pick" | "save" | "notifications">("welcome");
    let whyOpen = $state(false);
    let picking = $state<FolderFlavor | null>(null);
    let error = $state<AppError | null>(null);
    let copied = $state(false);
    let copyTimer: ReturnType<typeof setTimeout> | undefined;
    let permissionNote = $state(false);

    onDestroy(() => clearTimeout(copyTimer));

    async function choose(flavor: FolderFlavor): Promise<void> {
        // Show the flavour being picked before Android's picker opens.
        shownFlavor = flavor;
        picking = flavor;
        error = null;
        try {
            await session.grantFolder(flavor);
            step = "save";
        } catch (caught) {
            const appError = toAppError(caught);
            // Backing out of Android's picker is not an error worth showing.
            if (appError.code !== "JOB_CANCELLED") error = appError;
        } finally {
            picking = null;
        }
    }

    async function copyPath(): Promise<void> {
        try {
            await navigator.clipboard.writeText(STATUS_PATH);
            copied = true;
            clearTimeout(copyTimer);
            copyTimer = setTimeout(() => (copied = false), 1500);
        } catch {
            // Clipboard access can be denied; the path is still readable on screen.
        }
    }

    async function chooseSaveFolder(): Promise<void> {
        error = null;
        try {
            await session.chooseSaveFolder();
        } catch (caught) {
            const appError = toAppError(caught);
            if (appError.code !== "JOB_CANCELLED") error = appError;
        }
    }

    async function useGallery(): Promise<void> {
        error = null;
        try {
            await session.useGalleryForSaves();
        } catch (caught) {
            error = toAppError(caught);
        }
    }

    async function enableNotifications(): Promise<void> {
        const granted = await session.requestNotifications();
        if (granted) await goto("/statuses");
        else permissionNote = true;
    }
</script>

<main
    class="inset-top-header mx-auto flex min-h-dvh w-full max-w-md flex-col px-4 pb-[calc(env(safe-area-inset-bottom)+1rem)]"
>
    {#if step === "welcome"}
        <div class="flex flex-1 flex-col justify-center gap-6 py-8">
            <div
                class="bg-accent text-accent-foreground flex size-16 items-center justify-center rounded-2xl"
            >
                <ShieldCheckIcon class="size-8" aria-hidden="true" />
            </div>
            <div class="space-y-3">
                <h1 class="text-3xl font-semibold tracking-tight">
                    Keep the statuses you've already seen.
                </h1>
                <p class="text-muted-foreground">
                    WhatsApp keeps a copy of each status after you view it, then
                    deletes it after about a day. Status Saver shows those
                    copies and saves the ones you like wherever you choose.
                </p>
            </div>
            <p class="text-muted-foreground flex items-center gap-2 text-sm">
                <ShieldCheckIcon class="size-4" aria-hidden="true" />
                Nothing leaves your phone.
            </p>
        </div>
        <div class="space-y-1">
            <Button
                size="lg"
                class="h-12 w-full"
                onclick={() => (step = "pick")}
            >
                Get started
            </Button>
            <Button
                variant="link"
                class="h-11 w-full"
                onclick={() => (whyOpen = true)}
            >
                Why do I need to pick a folder?
            </Button>
        </div>
    {:else if step === "pick"}
        <div class="flex flex-1 flex-col gap-6 py-8">
            <div class="space-y-2">
                <h1 class="text-2xl font-semibold tracking-tight">
                    Find your status folder
                </h1>
                <p class="text-muted-foreground">
                    Pick WhatsApp's hidden status folder. Android remembers your
                    choice.
                </p>
            </div>

            <div class="bg-muted rounded-xl border p-3">
                <p class="text-muted-foreground text-xs">Look for</p>
                <code
                    class="mt-1 block font-mono text-sm [overflow-wrap:anywhere]"
                >
                    {#each pathParts as part, index}{#if index > 0}<wbr
                            />/{/if}{part}{/each}
                </code>
                <Button
                    variant="ghost"
                    size="sm"
                    class="mt-2 -ml-2 h-11"
                    onclick={copyPath}
                >
                    {#if copied}
                        <CheckIcon class="size-4" aria-hidden="true" />
                        Copied
                    {:else}
                        <CopyIcon class="size-4" aria-hidden="true" />
                        Copy path
                    {/if}
                </Button>
            </div>

            {#if error}
                <Alert variant="destructive">
                    <AlertTitle>{error.title}</AlertTitle>
                    <AlertDescription>{error.body}</AlertDescription>
                </Alert>
            {/if}

            <div class="space-y-2">
                <Button
                    size="lg"
                    class="h-12 w-full"
                    onclick={() => choose("whatsapp")}
                    disabled={picking !== null}
                >
                    {#if picking === "whatsapp"}
                        <LoaderIcon
                            class="size-4 animate-spin"
                            aria-hidden="true"
                        />
                        Opening Android's picker...
                    {:else}
                        <FolderIcon class="size-4" aria-hidden="true" />
                        Choose folder
                    {/if}
                </Button>
                <Button
                    variant="outline"
                    size="lg"
                    class="h-12 w-full"
                    onclick={() => choose("business")}
                    disabled={picking !== null}
                >
                    {#if picking === "business"}
                        <LoaderIcon
                            class="size-4 animate-spin"
                            aria-hidden="true"
                        />
                        Opening Android's picker...
                    {:else}
                        Choose the Business folder instead
                    {/if}
                </Button>
            </div>

            <p class="text-muted-foreground text-xs">
                Can't see <code class="font-mono">.Statuses</code>? In the
                picker menu, turn on
                <strong>Show hidden files</strong>.
            </p>
        </div>
    {:else if step === "save"}
        <div class="flex flex-1 flex-col justify-center gap-6 py-8">
            <div
                class="bg-accent text-accent-foreground flex size-16 items-center justify-center rounded-2xl"
            >
                <FolderIcon class="size-8" aria-hidden="true" />
            </div>
            <div class="space-y-2">
                <h1 class="text-2xl font-semibold tracking-tight">
                    Where should saved statuses go?
                </h1>
                <p class="text-muted-foreground">
                    They go to Pictures/Status Saver by default. Pick another
                    folder if you keep media somewhere else.
                </p>
            </div>
            <div class="rounded-xl border p-3">
                <p class="text-muted-foreground text-xs">Saving to</p>
                <p class="mt-1 text-sm font-medium [overflow-wrap:anywhere]">
                    {session.saveDestination}
                </p>
            </div>
            {#if error}
                <Alert variant="destructive">
                    <AlertTitle>{error.title}</AlertTitle>
                    <AlertDescription>{error.body}</AlertDescription>
                </Alert>
            {/if}
        </div>
        <div class="space-y-1">
            <Button
                size="lg"
                class="h-12 w-full"
                onclick={() => (step = "notifications")}
            >
                Continue
            </Button>
            <Button
                variant="outline"
                class="h-12 w-full"
                onclick={chooseSaveFolder}
            >
                Choose a folder
            </Button>
            {#if session.saveFolder}
                <Button
                    variant="ghost"
                    class="h-11 w-full"
                    onclick={useGallery}
                >
                    Use the gallery instead
                </Button>
            {/if}
        </div>
    {:else}
        <div class="flex flex-1 flex-col justify-center gap-6 py-8">
            <div
                class="bg-accent text-accent-foreground flex size-16 items-center justify-center rounded-2xl"
            >
                <BellIcon class="size-8" aria-hidden="true" />
            </div>
            <div class="space-y-2">
                <h1 class="text-2xl font-semibold tracking-tight">
                    Tell me when new statuses arrive?
                </h1>
                <p class="text-muted-foreground">
                    Status Saver checks as soon as a status notification
                    arrives, with a periodic check as a backup. Android may
                    delay a check to save battery.
                </p>
            </div>
            {#if permissionNote}
                <Alert>
                    <AlertTitle>Notifications are off</AlertTitle>
                    <AlertDescription>
                        You can turn them on later in Settings. The app still
                        works without them.
                    </AlertDescription>
                </Alert>
            {/if}
        </div>
        <div class="space-y-1">
            {#if permissionNote}
                <Button
                    size="lg"
                    class="h-12 w-full"
                    onclick={() => goto("/statuses")}
                >
                    Continue
                </Button>
            {:else}
                <Button
                    size="lg"
                    class="h-12 w-full"
                    onclick={enableNotifications}
                >
                    Turn on notifications
                </Button>
                <Button
                    variant="ghost"
                    class="h-12 w-full"
                    onclick={() => goto("/statuses")}
                >
                    Not now
                </Button>
            {/if}
        </div>
    {/if}
</main>

<Sheet bind:open={whyOpen}>
    <SheetContent
        side="bottom"
        class="rounded-t-3xl pb-[calc(env(safe-area-inset-bottom)+1rem)]"
    >
        <SheetHeader>
            <SheetTitle>Why pick a folder?</SheetTitle>
            <SheetDescription>
                Android does not let one app read another app's files on its
                own. You choose the folder once in Android's file picker, and
                the app can read only that folder. It cannot see your photos,
                chats or anything else.
            </SheetDescription>
        </SheetHeader>
    </SheetContent>
</Sheet>
