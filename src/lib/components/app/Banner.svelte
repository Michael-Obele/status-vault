<script lang="ts">
    import InfoIcon from "@lucide/svelte/icons/info";
    import TriangleAlertIcon from "@lucide/svelte/icons/triangle-alert";
    import XIcon from "@lucide/svelte/icons/x";
    import { Button } from "#lib/components/ui/button";

    interface Props {
        message: string;
        tone?: "info" | "warning" | "error";
        actionLabel?: string;
        onaction?: () => void;
        dismissible?: boolean;
        ondismiss?: () => void;
    }

    let {
        message,
        tone = "warning",
        actionLabel,
        onaction,
        dismissible = false,
        ondismiss,
    }: Props = $props();
</script>

<div
    role="status"
    class={[
        "flex items-center gap-2 rounded-xl border px-3 py-2 text-sm",
        tone === "error"
            ? "border-destructive/30 bg-destructive/10 text-destructive"
            : tone === "info"
              ? "bg-muted border-border"
              : "border-warning/30 bg-warning/10",
    ]}
>
    {#if tone === "info"}
        <InfoIcon class="size-4 shrink-0" aria-hidden="true" />
    {:else}
        <TriangleAlertIcon class="size-4 shrink-0" aria-hidden="true" />
    {/if}
    <p class="min-w-0 flex-1">{message}</p>
    {#if actionLabel}
        <Button
            size="sm"
            variant="outline"
            class="h-11 shrink-0"
            onclick={() => onaction?.()}
        >
            {actionLabel}
        </Button>
    {/if}
    {#if dismissible}
        <Button
            size="icon"
            variant="ghost"
            class="size-11 shrink-0"
            aria-label="Dismiss"
            onclick={() => ondismiss?.()}
        >
            <XIcon class="size-4" aria-hidden="true" />
        </Button>
    {/if}
</div>
