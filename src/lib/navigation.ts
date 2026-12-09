import { goto } from "$app/navigation";

// True when the viewer was pushed from the statuses grid, so back restores its scroll.
let openedFromStatuses = false;
let closing = false;

export function markViewerFromStatuses(): void {
    openedFromStatuses = true;
    closing = false;
}

export function clearViewerFromStatuses(): void {
    openedFromStatuses = false;
    closing = false;
}

export function backToStatuses(): void {
    if (closing) return;
    closing = true;
    if (openedFromStatuses) {
        openedFromStatuses = false;
        history.back();
    } else {
        void goto("/statuses", { replace: true }).catch(() => {
            closing = false;
        });
    }
}
