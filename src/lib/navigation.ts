import { goto } from "$app/navigation";

// True when the viewer was pushed from the statuses grid, so back restores its scroll.
let openedFromStatuses = false;
let closing = false;
let viewerEntryKey: string | null = null;
let viewerLastKey: string | null = null;
let pendingScrollKey: string | null = null;

export function markViewerFromStatuses(): void {
    openedFromStatuses = true;
    closing = false;
    viewerEntryKey = null;
    viewerLastKey = null;
    pendingScrollKey = null;
}

export function clearViewerFromStatuses(): void {
    openedFromStatuses = false;
    closing = false;
    viewerEntryKey = null;
    viewerLastKey = null;
}

export function noteViewerKey(key: string): void {
    if (viewerEntryKey === null) viewerEntryKey = key;
    viewerLastKey = key;
}

export function consumePendingScrollKey(): string | null {
    const key = pendingScrollKey;
    pendingScrollKey = null;
    return key;
}

export function backToStatuses(): void {
    if (closing) return;
    pendingScrollKey =
        viewerLastKey && viewerLastKey !== viewerEntryKey ? viewerLastKey : null;
    closing = true;
    if (openedFromStatuses) {
        openedFromStatuses = false;
        history.back();
    } else {
        void goto("/statuses", { replace: true }).catch(() => {
            closing = false;
            pendingScrollKey = null;
        });
    }
}
