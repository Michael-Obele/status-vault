<script lang="ts">
    import { formatBytes, formatCount } from "#lib/format";
    import { Button } from "#lib/components/ui/button";
    import { Progress } from "#lib/components/ui/progress";
    import type { SaveProgress } from "#lib/types";
    import ShareIcon from "@lucide/svelte/icons/share";
    import DownloadIcon from "@lucide/svelte/icons/download";
    import XIcon from "@lucide/svelte/icons/x";

    interface Props {
        count: number;
        bytes: number;
        saving?: boolean;
        progress?: SaveProgress | null;
        onsave: () => void;
        onshare: () => void;
        oncancel: () => void;
        onstop?: () => void;
    }

    let {
        count,
        bytes,
        saving = false,
        progress,
        onsave,
        onshare,
        oncancel,
        onstop,
    }: Props = $props();
</script>

<div
    class="bg-popover text-popover-foreground fixed inset-x-0 bottom-0 z-50 border-t shadow-lg"
    style="padding-bottom: max(0.5rem, env(safe-area-inset-bottom));"
>
    <div class="mx-auto flex max-w-md flex-col gap-2 px-4 pt-2">
        {#if saving && progress}
            <div class="flex items-center gap-2">
                <Progress
                    value={(progress.completed / Math.max(1, progress.total)) *
                        100}
                    class="h-1.5 flex-1"
                />
                <span class="text-muted-foreground text-xs tabular-nums">
                    {progress.completed}/{progress.total}
                </span>
            </div>
        {/if}
        <div class="flex items-center gap-2">
            <div class="min-w-0 flex-1">
                <p class="text-sm font-medium">
                    {formatCount(count, "selected", "selected")}
                </p>
                <p class="text-muted-foreground text-xs">
                    {formatBytes(bytes)}
                </p>
            </div>
            <Button
                variant="ghost"
                size="sm"
                class="h-11 min-w-11"
                onclick={saving ? () => onstop?.() : oncancel}
                aria-label={saving ? "Stop saving" : "Cancel selection"}
            >
                <XIcon class="size-4" aria-hidden="true" />
            </Button>
            <Button
                variant="outline"
                size="sm"
                class="h-11"
                onclick={onshare}
                disabled={saving}
            >
                <ShareIcon class="size-4" aria-hidden="true" />
                Share
            </Button>
            <Button size="sm" class="h-11" onclick={onsave} disabled={saving}>
                <DownloadIcon class="size-4" aria-hidden="true" />
                {saving ? "Saving..." : "Save"}
            </Button>
        </div>
    </div>
</div>
