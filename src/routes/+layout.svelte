<script lang="ts">
    import "./layout.css";
    import favicon from "#lib/assets/favicon.svg";
    import { ModeWatcher, mode } from "mode-watcher";
    import Snackbar from "#lib/components/ui/snackbar/Snackbar.svelte";
    import type { LayoutProps } from "./$types";
    import { Library, setLibrary } from "#lib/state/library.svelte";
    import { Session, setSession } from "#lib/state/session.svelte";
    import { onMount } from "svelte";
    import { Capacitor } from "@capacitor/core";
    import { goto } from "$app/navigation";
    import { page } from "$app/state";
    import { toast } from "#lib/toast.svelte";
    import { deepLinkTarget } from "#lib/native/links";
    import {
        backToStatuses,
        clearViewerFromStatuses,
        markViewerFromStatuses,
    } from "#lib/navigation";

    let { children }: LayoutProps = $props();

    const session = new Session();
    setSession(session);
    const library = new Library(session);
    setLibrary(library);

    onMount(() => {
        void session.refresh();
    });

    $effect(() => {
        if (!page.url.pathname.startsWith("/viewer/"))
            clearViewerFromStatuses();
    });

    // Re-read the native source of truth after every resume.
    $effect(() => {
        function onVisibility(): void {
            if (document.visibilityState === "visible") void session.refresh();
        }
        document.addEventListener("visibilitychange", onVisibility);
        return () =>
            document.removeEventListener("visibilitychange", onVisibility);
    });

    // Sync Svelte's theme with the Android window. A legitimate effect: an external system.
    $effect(() => {
        const dark = mode.current === "dark";
        void session.bridge.setSystemBars({ dark }).catch(() => {});
    });

    // One save-progress listener for the app's lifetime.
    $effect(() => library.startListening());

    // Android back handling and deep links (notification taps).
    $effect(() => {
        if (!Capacitor.isNativePlatform()) return;
        let disposed = false;
        let handles: { remove: () => Promise<void> }[] = [];
        let lastBackAt = 0;
        // Every dismissible surface bits-ui can put over the page, including
        // alert dialogs (role="alertdialog") and menus.
        const OVERLAY_SELECTOR = [
            '[role="dialog"][data-state="open"]',
            '[role="alertdialog"][data-state="open"]',
            '[role="menu"][data-state="open"]',
            '[role="listbox"][data-state="open"]',
            '[data-slot="sheet-content"][data-state="open"]',
            '[data-slot="dropdown-menu-content"][data-state="open"]',
        ].join(", ");

        void import("@capacitor/app").then(async ({ App }) => {
            const back = await App.addListener("backButton", () => {
                const overlay =
                    document.querySelector<HTMLElement>(OVERLAY_SELECTOR);
                if (overlay) {
                    if (overlay.matches('[role="alertdialog"]')) {
                        // bits-ui alert dialogs ignore Escape by design, so back
                        // means "cancel": click the cancel button (or the first one).
                        const cancel =
                            overlay.querySelector<HTMLElement>(
                                'button[data-slot="alert-dialog-cancel"]',
                            ) ?? overlay.querySelector<HTMLElement>("button");
                        cancel?.click();
                    } else {
                        overlay.dispatchEvent(
                            new KeyboardEvent("keydown", {
                                key: "Escape",
                                bubbles: true,
                            }),
                        );
                    }
                    return;
                }
                const path = page.url.pathname;
                if (path.startsWith("/viewer/")) {
                    backToStatuses();
                    return;
                }
                const isTabRoot =
                    path === "/" ||
                    path === "/statuses" ||
                    path === "/saved" ||
                    path === "/settings";
                if (!isTabRoot) {
                    history.back();
                    return;
                }
                const now = Date.now();
                if (now - lastBackAt < 2000) void App.exitApp();
                else {
                    lastBackAt = now;
                    toast("Press back again to exit");
                }
            });

            const links = await App.addListener("appUrlOpen", ({ url }) => {
                const target = deepLinkTarget(url);
                if (!target) return;
                if (
                    target.startsWith("/viewer/") &&
                    page.url.pathname.startsWith("/viewer/")
                ) {
                    void goto(target, { replace: true });
                    return;
                }
                if (page.url.pathname === "/statuses" && target.startsWith("/viewer/"))
                    markViewerFromStatuses();
                void goto(target);
            });

            if (disposed) {
                void back.remove();
                void links.remove();
            } else {
                handles = [back, links];
            }
        });

        return () => {
            disposed = true;
            for (const handle of handles) void handle.remove();
        };
    });
</script>

<ModeWatcher defaultMode="system" />

<svelte:head>
    <link rel="icon" href={favicon} />
    <meta
        name="theme-color"
        content="#FAF9F6"
        media="(prefers-color-scheme: light)"
    />
    <meta
        name="theme-color"
        content="#121212"
        media="(prefers-color-scheme: dark)"
    />
</svelte:head>

<div class="status-bar-scrim" aria-hidden="true"></div>

{@render children()}
<Snackbar />
