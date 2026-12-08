/**
 * A tiny in-repo toast store. svelte-sonner's Toaster never painted reliably in
 * the Capacitor WebView, so the app owns this instead: plain runes state that
 * `Snackbar.svelte` renders, with no animation or measured layout to get stuck.
 */

export type ToastKind = "success" | "info" | "error" | "warning" | "message";

export interface ToastOptions {
  description?: string;
  action?: { label: string; onClick: () => void };
  duration?: number;
}

export interface ToastItem extends ToastOptions {
  id: number;
  kind: ToastKind;
  message: string;
}

const MAX_VISIBLE = 3;
const DEFAULT_DURATION = 4000;
const ACTION_DURATION = 6000;

class ToastStore {
  items = $state<ToastItem[]>([]);
  #nextId = 1;
  #timers = new Map<number, ReturnType<typeof setTimeout>>();

  push(kind: ToastKind, message: string, options: ToastOptions = {}): number {
    const id = this.#nextId++;
    this.items.push({ ...options, id, kind, message });
    while (this.items.length > MAX_VISIBLE) this.dismiss(this.items[0].id);
    const duration =
      options.duration ?? (options.action ? ACTION_DURATION : DEFAULT_DURATION);
    if (duration > 0) {
      this.#timers.set(
        id,
        setTimeout(() => this.dismiss(id), duration),
      );
    }
    return id;
  }

  dismiss(id: number): void {
    const timer = this.#timers.get(id);
    if (timer !== undefined) clearTimeout(timer);
    this.#timers.delete(id);
    this.items = this.items.filter((item) => item.id !== id);
  }
}

export const toastStore = new ToastStore();

function basic(message: string, options?: ToastOptions): number {
  return toastStore.push("message", message, options);
}

/** Same surface as svelte-sonner's `toast`, so call sites did not change shape. */
export const toast = Object.assign(basic, {
  success: (message: string, options?: ToastOptions) =>
    toastStore.push("success", message, options),
  info: (message: string, options?: ToastOptions) =>
    toastStore.push("info", message, options),
  warning: (message: string, options?: ToastOptions) =>
    toastStore.push("warning", message, options),
  error: (message: string, options?: ToastOptions) =>
    toastStore.push("error", message, options),
  message: basic,
  dismiss: (id: number) => toastStore.dismiss(id),
});
