<script lang="ts">
    /**
     * Pinch, pan and double-tap zoom for one image.
     * At 1x it stays out of the way so the viewer's swipe still changes status.
     */
    interface Props {
        src: string;
        alt: string;
        onzoomchange?: (zoomed: boolean) => void;
    }

    let { src, alt, onzoomchange }: Props = $props();

    const MIN = 1;
    const MAX = 4;

    let scale = $state(1);
    let tx = $state(0);
    let ty = $state(0);
    let dragging = $state(false);

    let pointers = new Map<number, { x: number; y: number }>();
    let pinchDistance = 0;
    let pinchStart = 1;
    let dragStart = { x: 0, y: 0, tx: 0, ty: 0 };
    let lastTap = 0;

    const zoomed = $derived(scale > 1.01);

    // Pinch and pan change scale, not just double-tap: report every transition.
    $effect(() => {
        onzoomchange?.(zoomed);
    });

    function distance(): number {
        const [a, b] = [...pointers.values()];
        return Math.hypot(a.x - b.x, a.y - b.y);
    }

    function clamp(): void {
        const limit = 400 * (scale - 1);
        tx = Math.max(-limit, Math.min(limit, tx));
        ty = Math.max(-limit, Math.min(limit, ty));
    }

    function pointerDown(event: PointerEvent): void {
        if (event.pointerType === "mouse" && event.button !== 0) return;
        pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });
        const surface = event.currentTarget as HTMLElement;
        // At 1x the carousel owns the drag; only capture once we zoom or pinch.
        if (
            (pointers.size > 1 || zoomed) &&
            surface.hasPointerCapture(event.pointerId) === false
        ) {
            try {
                surface.setPointerCapture(event.pointerId);
            } catch {
                // Synthetic or already-captured pointers do not need another capture.
            }
        }

        if (pointers.size === 2) {
            pinchDistance = distance();
            pinchStart = scale;
            event.stopPropagation();
            return;
        }
        if (pointers.size === 1) {
            dragStart = { x: event.clientX, y: event.clientY, tx, ty };
            dragging = true;
            if (zoomed) event.stopPropagation();
        }
    }

    function pointerMove(event: PointerEvent): void {
        if (!pointers.has(event.pointerId)) return;
        pointers.set(event.pointerId, { x: event.clientX, y: event.clientY });

        if (pointers.size === 2 && pinchDistance > 0) {
            const next = Math.min(
                MAX,
                Math.max(MIN, pinchStart * (distance() / pinchDistance)),
            );
            scale = next;
            clamp();
            event.stopPropagation();
            return;
        }

        if (pointers.size === 1 && zoomed) {
            tx = dragStart.tx + (event.clientX - dragStart.x);
            ty = dragStart.ty + (event.clientY - dragStart.y);
            clamp();
            event.stopPropagation();
        }
    }

    function pointerUp(event: PointerEvent): void {
        pointers.delete(event.pointerId);
        if (pointers.size < 2) pinchDistance = 0;

        const moved =
            Math.abs(event.clientX - dragStart.x) > 8 ||
            Math.abs(event.clientY - dragStart.y) > 8;
        if (pointers.size === 0) {
            dragging = false;
            if (!moved) {
                const now = Date.now();
                if (now - lastTap < 300) {
                    scale = zoomed ? 1 : 2.5;
                    if (scale === 1) {
                        tx = 0;
                        ty = 0;
                    }
                    lastTap = 0;
                    event.stopPropagation();
                } else {
                    lastTap = now;
                }
            }
        }
    }
</script>

<div
    class="flex size-full items-center justify-center overflow-hidden"
    role="group"
    aria-label="Zoomable status image"
    style="touch-action: {zoomed ? 'none' : 'pan-y'}; cursor: {zoomed
        ? 'grab'
        : 'zoom-in'};"
    onpointerdown={pointerDown}
    onpointermove={pointerMove}
    onpointerup={pointerUp}
    onpointercancel={pointerUp}
    ondblclick={(event) => {
        if (!window.matchMedia("(pointer: fine)").matches) return;
        event.preventDefault();
        scale = zoomed ? 1 : 2.5;
        if (scale === 1) {
            tx = 0;
            ty = 0;
        }
    }}
>
    <img
        {src}
        {alt}
        class="max-h-full max-w-full rounded-lg object-contain will-change-transform"
        style="transform: translate({tx}px, {ty}px) scale({scale}); transition: {dragging
            ? 'none'
            : 'transform 160ms cubic-bezier(0.2, 0, 0, 1)'}; pointer-events: none;"
        draggable="false"
    />
</div>
