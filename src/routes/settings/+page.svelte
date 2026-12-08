<script lang="ts">
    import { onMount } from "svelte";
    import { version } from "$app/env";
    import ChevronRightIcon from "@lucide/svelte/icons/chevron-right";
    import { setMode, userPrefersMode } from "mode-watcher";
    import { toast } from "#lib/toast.svelte";
    import BottomNav from "#lib/components/layout/BottomNav.svelte";
    import ScreenHeader from "#lib/components/layout/ScreenHeader.svelte";
    import SettingsRow from "#lib/components/app/SettingsRow.svelte";
    import SettingsSection from "#lib/components/app/SettingsSection.svelte";
    import {
        AlertDialog,
        AlertDialogAction,
        AlertDialogCancel,
        AlertDialogContent,
        AlertDialogDescription,
        AlertDialogFooter,
        AlertDialogHeader,
        AlertDialogTitle,
    } from "#lib/components/ui/alert-dialog";
    import { Button } from "#lib/components/ui/button";
    import {
        Select,
        SelectContent,
        SelectItem,
        SelectTrigger,
    } from "#lib/components/ui/select";
    import {
        Sheet,
        SheetContent,
        SheetDescription,
        SheetHeader,
        SheetTitle,
    } from "#lib/components/ui/sheet";
    import { Switch } from "#lib/components/ui/switch";
    import {
        ToggleGroup,
        ToggleGroupItem,
    } from "#lib/components/ui/toggle-group";
    import { formatBytes } from "#lib/format";
    import { toAppError } from "#lib/native/errors";
    import { getSession } from "#lib/state/session.svelte";
    import type { FolderFlavor } from "#lib/types";

    const session = getSession();

    let cacheBytes = $state(0);
    let notificationAccess = $state(false);
    let clearCacheOpen = $state(false);
    let clearSeenOpen = $state(false);
    let privacyOpen = $state(false);
    let policyOpen = $state(false);
    let licencesOpen = $state(false);
    let instantExplainOpen = $state(false);
    let busy = $state(false);

    onMount(async () => {
        await session.refresh();
        // Guard each probe: one rejection must not skip the other or leave stale state.
        cacheBytes = await session.bridge
            .getCacheInfo()
            .then((info) => info.bytes)
            .catch(() => 0);
        notificationAccess = await session.bridge
            .hasNotificationAccess()
            .catch(() => false);
    });

    async function guard(action: () => Promise<void>): Promise<void> {
        try {
            await action();
        } catch (error) {
            const appError = toAppError(error);
            toast.error(appError.title, { description: appError.body });
        }
    }

    async function toggleNotifications(checked: boolean): Promise<void> {
        if (checked) {
            const granted = await session.requestNotifications();
            if (!granted) {
                toast.error("Notifications are off", {
                    description:
                        "Turn them on in Android settings to get new-status alerts.",
                });
            }
        } else {
            await guard(() => session.updateSettings({ enabled: false }));
        }
    }

    async function toggleInstant(checked: boolean): Promise<void> {
        if (!checked) {
            await guard(() => session.updateSettings({ mode: "periodic" }));
            return;
        }
        notificationAccess = await session.bridge.hasNotificationAccess();
        if (!notificationAccess) {
            instantExplainOpen = true;
            return;
        }
        await guard(() => session.updateSettings({ mode: "instant" }));
    }

    async function openNotificationAccess(): Promise<void> {
        await session.bridge.openNotificationAccessSettings();
        instantExplainOpen = false;
    }

    async function updateQuietTime(
        which: "start" | "end",
        value: string,
    ): Promise<void> {
        const next = { ...session.settings.quietHours, [which]: value };
        if (next.start === next.end) {
            toast.error("Quiet hours need different start and end times");
            return;
        }
        await guard(() => session.updateSettings({ quietHours: next }));
    }

    async function connectFolder(flavor: FolderFlavor): Promise<void> {
        try {
            await session.grantFolder(flavor);
            toast.success(
                flavor === "whatsapp"
                    ? "WhatsApp folder connected"
                    : "Business folder connected",
            );
        } catch (error) {
            const appError = toAppError(error);
            // Backing out of Android's picker is not an error worth showing.
            if (appError.code !== "JOB_CANCELLED")
                toast.error(appError.title, { description: appError.body });
        }
    }

    async function chooseSaveFolder(): Promise<void> {
        try {
            const folder = await session.chooseSaveFolder();
            if (folder) toast.success("Saving to " + folder.displayPath);
        } catch (error) {
            const appError = toAppError(error);
            if (appError.code !== "JOB_CANCELLED") {
                toast.error(appError.title, { description: appError.body });
            }
        }
    }

    async function useGallery(): Promise<void> {
        await guard(async () => {
            await session.useGalleryForSaves();
            toast.success("Saving to the gallery again");
        });
    }

    async function openSaveFolder(): Promise<void> {
        await guard(() => session.openSaveFolder());
    }

    async function clearCache(): Promise<void> {
        busy = true;
        try {
            const { freedBytes } = await session.bridge.clearPreviewCache();
            cacheBytes = (await session.bridge.getCacheInfo()).bytes;
            toast.success(`Freed ${formatBytes(freedBytes)}`);
        } catch (error) {
            const appError = toAppError(error);
            toast.error(appError.title, { description: appError.body });
        } finally {
            busy = false;
            clearCacheOpen = false;
        }
    }

    async function clearSeen(): Promise<void> {
        await guard(async () => {
            await session.clearSeen();
            toast.success("Seen history cleared");
        });
        clearSeenOpen = false;
    }
</script>

<main
    class="inset-top-header mx-auto flex min-h-dvh w-full max-w-md flex-col gap-5 px-4 pb-[calc(5.5rem_+_env(safe-area-inset-bottom))]"
>
    <ScreenHeader title="Settings" />

    <SettingsSection title="Appearance">
        <SettingsRow label="Theme" description="Follow Android, or pick one">
            <ToggleGroup
                type="single"
                value={userPrefersMode.current}
                spacing={0}
                onValueChange={(next) => {
                    if (next) setMode(next as "system" | "light" | "dark");
                }}
            >
                <ToggleGroupItem value="system" class="h-11 px-2 text-xs">
                    System
                </ToggleGroupItem>
                <ToggleGroupItem value="light" class="h-11 px-2 text-xs">
                    Light
                </ToggleGroupItem>
                <ToggleGroupItem value="dark" class="h-11 px-2 text-xs">
                    Dark
                </ToggleGroupItem>
            </ToggleGroup>
        </SettingsRow>
    </SettingsSection>

    <SettingsSection title="Notifications">
        <SettingsRow
            label="New statuses"
            description="An alert when new status files appear"
        >
            <Switch
                checked={session.settings.enabled}
                onCheckedChange={toggleNotifications}
                aria-label="New status notifications"
            />
        </SettingsRow>
        <SettingsRow
            label="Check every"
            description={!session.settings.enabled
                ? "Turn notifications on first"
                : session.settings.mode === "instant"
                  ? "Backup check if instant detection misses one"
                  : "Android can delay a check"}
        >
            <Select
                type="single"
                value={String(session.settings.intervalMinutes)}
                disabled={!session.settings.enabled}
                onValueChange={(value) => {
                    if (value)
                        void guard(() =>
                            session.updateSettings({
                                intervalMinutes: Number(value),
                            }),
                        );
                }}
            >
                <SelectTrigger class="h-11 w-32" aria-label="Check interval">
                    <span>{session.settings.intervalMinutes} minutes</span>
                </SelectTrigger>
                <SelectContent>
                    <SelectItem value="15">15 minutes</SelectItem>
                    <SelectItem value="30">30 minutes</SelectItem>
                    <SelectItem value="60">60 minutes</SelectItem>
                </SelectContent>
            </Select>
        </SettingsRow>
        <SettingsRow
            label="Quiet hours"
            description="No alerts during this window"
        >
            <Switch
                checked={session.settings.quietHours.enabled}
                onCheckedChange={(checked) =>
                    guard(() =>
                        session.updateSettings({
                            quietHours: {
                                ...session.settings.quietHours,
                                enabled: checked,
                            },
                        }),
                    )}
                aria-label="Quiet hours"
            />
        </SettingsRow>
        {#if session.settings.quietHours.enabled}
            <SettingsRow label="From and to">
                <div class="flex items-center gap-2">
                    <input
                        type="time"
                        class="bg-background h-11 rounded-md border px-2 text-sm tabular-nums"
                        aria-label="Quiet hours start"
                        value={session.settings.quietHours.start}
                        onchange={(event) =>
                            updateQuietTime("start", event.currentTarget.value)}
                    />
                    <span class="text-muted-foreground text-xs">to</span>
                    <input
                        type="time"
                        class="bg-background h-11 rounded-md border px-2 text-sm tabular-nums"
                        aria-label="Quiet hours end"
                        value={session.settings.quietHours.end}
                        onchange={(event) =>
                            updateQuietTime("end", event.currentTarget.value)}
                    />
                </div>
            </SettingsRow>
        {/if}
        <SettingsRow
            label="Only after I've seen the last batch"
            description="Hold the alert while older new statuses are unseen"
        >
            <Switch
                checked={session.settings.onlyAfterSeen}
                onCheckedChange={(checked) =>
                    guard(() =>
                        session.updateSettings({ onlyAfterSeen: checked }),
                    )}
                aria-label="Only notify after the last batch is seen"
            />
        </SettingsRow>
        <SettingsRow
            label="Instant background detection"
            description={notificationAccess
                ? "Scans as soon as WhatsApp posts a status notification"
                : "Needs notification access to scan instantly"}
        >
            <Switch
                checked={session.settings.mode === "instant"}
                onCheckedChange={toggleInstant}
                aria-label="Instant background detection"
            />
        </SettingsRow>
    </SettingsSection>

    <SettingsSection title="Saving">
        <SettingsRow label="Save to" description={session.saveDestination}>
            <Button
                variant="outline"
                size="sm"
                class="h-11"
                onclick={chooseSaveFolder}
            >
                Change
            </Button>
        </SettingsRow>
        <SettingsRow
            label="Open the save folder"
            description="See the files in your gallery"
        >
            <Button
                variant="outline"
                size="sm"
                class="h-11"
                onclick={openSaveFolder}
            >
                Open
            </Button>
        </SettingsRow>
        {#if session.saveFolder}
            <SettingsRow
                label="Use the gallery instead"
                description="Files land in Pictures/Status Saver"
            >
                <Button
                    variant="ghost"
                    size="sm"
                    class="h-11"
                    onclick={useGallery}
                >
                    Reset
                </Button>
            </SettingsRow>
        {/if}
    </SettingsSection>

    <SettingsSection title="Folders">
        <SettingsRow
            label="WhatsApp"
            description={session.whatsapp ? "Connected" : "Not connected"}
        >
            <Button
                variant="outline"
                size="sm"
                class="h-11"
                onclick={() => connectFolder("whatsapp")}
            >
                {session.whatsapp ? "Change" : "Connect"}
            </Button>
        </SettingsRow>
        <SettingsRow
            label="WhatsApp Business"
            description={session.business ? "Connected" : "Not connected"}
        >
            <Button
                variant="outline"
                size="sm"
                class="h-11"
                onclick={() => connectFolder("business")}
            >
                {session.business ? "Change" : "Connect"}
            </Button>
        </SettingsRow>
    </SettingsSection>

    <SettingsSection title="Privacy">
        <SettingsRow
            label="Preview cache"
            description={formatBytes(cacheBytes)}
        >
            <Button
                variant="outline"
                size="sm"
                class="h-11"
                onclick={() => (clearCacheOpen = true)}
            >
                Clear
            </Button>
        </SettingsRow>
        <SettingsRow
            label="Seen history"
            description="Which statuses were already opened"
        >
            <Button
                variant="outline"
                size="sm"
                class="h-11"
                onclick={() => (clearSeenOpen = true)}
            >
                Clear
            </Button>
        </SettingsRow>
        <SettingsRow
            label="What leaves this phone"
            description="Nothing."
            onclick={() => (privacyOpen = true)}
        >
            <ChevronRightIcon
                class="text-muted-foreground size-4"
                aria-hidden="true"
            />
        </SettingsRow>
    </SettingsSection>

    <SettingsSection title="About">
        <SettingsRow label="Version">
            <span class="text-muted-foreground text-sm tabular-nums">
                {version}
            </span>
        </SettingsRow>
        <SettingsRow label="Privacy policy" onclick={() => (policyOpen = true)}>
            <ChevronRightIcon
                class="text-muted-foreground size-4"
                aria-hidden="true"
            />
        </SettingsRow>
        <SettingsRow
            label="Open-source licences"
            onclick={() => (licencesOpen = true)}
        >
            <ChevronRightIcon
                class="text-muted-foreground size-4"
                aria-hidden="true"
            />
        </SettingsRow>
        <SettingsRow
            label="Affiliation"
            description="Not affiliated with WhatsApp or Meta."
        />
    </SettingsSection>
</main>

<BottomNav />

<AlertDialog bind:open={clearCacheOpen}>
    <AlertDialogContent>
        <AlertDialogHeader>
            <AlertDialogTitle>Clear the preview cache?</AlertDialogTitle>
            <AlertDialogDescription>
                Thumbnails and previews are rebuilt when you need them. Your
                saved statuses are not touched.
            </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
            <AlertDialogCancel class="h-11">Cancel</AlertDialogCancel>
            <AlertDialogAction
                class="h-11"
                onclick={clearCache}
                disabled={busy}
            >
                Clear
            </AlertDialogAction>
        </AlertDialogFooter>
    </AlertDialogContent>
</AlertDialog>

<AlertDialog bind:open={clearSeenOpen}>
    <AlertDialogContent>
        <AlertDialogHeader>
            <AlertDialogTitle>Clear seen history?</AlertDialogTitle>
            <AlertDialogDescription>
                Every status will look new again, and notifications may announce
                the whole folder once.
            </AlertDialogDescription>
        </AlertDialogHeader>
        <AlertDialogFooter>
            <AlertDialogCancel class="h-11">Cancel</AlertDialogCancel>
            <AlertDialogAction class="h-11" onclick={clearSeen}>
                Clear
            </AlertDialogAction>
        </AlertDialogFooter>
    </AlertDialogContent>
</AlertDialog>

<Sheet bind:open={privacyOpen}>
    <SheetContent
        side="bottom"
        class="rounded-t-3xl px-4 pb-[calc(env(safe-area-inset-bottom)+1rem)]"
    >
        <SheetHeader>
            <SheetTitle>What leaves this phone</SheetTitle>
            <SheetDescription>Nothing.</SheetDescription>
        </SheetHeader>
        <div class="text-muted-foreground space-y-2 text-sm">
            <p>
                Status Saver has no server, no account and no analytics. The
                release build has no internet permission, so it cannot send
                anything anywhere.
            </p>
            <p>
                The only data it touches is the status folder you grant. Files
                leave only when you save them to your gallery or share them
                yourself.
            </p>
            <p>No WhatsApp messages, chats or contacts are read.</p>
        </div>
    </SheetContent>
</Sheet>

<Sheet bind:open={policyOpen}>
    <SheetContent
        side="bottom"
        class="rounded-t-3xl px-4 pb-[calc(env(safe-area-inset-bottom)+1rem)]"
    >
        <SheetHeader>
            <SheetTitle>Privacy policy</SheetTitle>
            <SheetDescription>
                What this app stores, reads and shares.
            </SheetDescription>
        </SheetHeader>
        <div class="text-muted-foreground space-y-2 text-sm">
            <p>
                There is no server, no account and no analytics. The release
                build has no internet permission, so the app cannot send data
                anywhere.
            </p>
            <p>
                On your phone it keeps the folder grants you choose, which
                statuses you opened, your settings, and cached thumbnails and
                previews. None of that leaves the device.
            </p>
            <p>
                If you allow notification access, the service reads only the
                sending package name and the time, to start a scan. It never
                reads or stores notification text or attachments.
            </p>
            <p>
                Files leave the phone only when you tap Share and pick a
                destination yourself. WhatsApp messages, chats and contacts are
                never read.
            </p>
            <p>
                Settings can clear the preview cache and seen history. Android
                settings can revoke folder access. Uninstalling removes the
                app's private data; files you saved to your gallery stay until
                you delete them.
            </p>
        </div>
    </SheetContent>
</Sheet>

<Sheet bind:open={licencesOpen}>
    <SheetContent
        side="bottom"
        class="rounded-t-3xl px-4 pb-[calc(env(safe-area-inset-bottom)+1rem)]"
    >
        <SheetHeader>
            <SheetTitle>Open-source licences</SheetTitle>
            <SheetDescription>
                The app is built on these projects.
            </SheetDescription>
        </SheetHeader>
        <ul class="text-muted-foreground space-y-1.5 text-sm">
            <li class="flex justify-between gap-3">
                <span>Svelte and SvelteKit</span><span>MIT</span>
            </li>
            <li class="flex justify-between gap-3">
                <span>Tailwind CSS</span><span>MIT</span>
            </li>
            <li class="flex justify-between gap-3">
                <span>shadcn-svelte</span><span>MIT</span>
            </li>
            <li class="flex justify-between gap-3">
                <span>bits-ui</span><span>MIT</span>
            </li>
            <li class="flex justify-between gap-3">
                <span>Lucide icons</span><span>ISC</span>
            </li>
            <li class="flex justify-between gap-3">
                <span>mode-watcher</span><span>MIT</span>
            </li>
            <li class="flex justify-between gap-3">
                <span>Capacitor</span><span>MIT</span>
            </li>
            <li class="flex justify-between gap-3">
                <span>Kotlin</span><span>Apache-2.0</span>
            </li>
            <li class="flex justify-between gap-3">
                <span>AndroidX and WorkManager</span><span>Apache-2.0</span>
            </li>
        </ul>
    </SheetContent>
</Sheet>

<Sheet bind:open={instantExplainOpen}>
    <SheetContent
        side="bottom"
        class="rounded-t-3xl pb-[calc(env(safe-area-inset-bottom)+1rem)]"
    >
        <SheetHeader>
            <SheetTitle>Instant detection needs extra access</SheetTitle>
            <SheetDescription>
                Android grants notification access to all notifications, not
                just WhatsApp's. Status Saver for WhatsApp only reads the
                package name and the time, never the text, and only while this
                is on.
            </SheetDescription>
        </SheetHeader>
        <div class="flex gap-2">
            <Button class="h-11 flex-1" onclick={openNotificationAccess}>
                Open Android settings
            </Button>
            <Button
                variant="ghost"
                class="h-11"
                onclick={() => (instantExplainOpen = false)}
            >
                Not now
            </Button>
        </div>
    </SheetContent>
</Sheet>
