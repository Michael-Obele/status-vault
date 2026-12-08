import { getContext, setContext } from "svelte";
import { toast } from "#lib/toast.svelte";
import { toAppError } from "#lib/native/errors";
import { formatCount } from "#lib/format";
import type {
  AppError,
  FilterKind,
  ListenerHandle,
  SaveProgress,
  SaveResult,
  StatusItem,
} from "#lib/types";
import type { Session } from "./session.svelte";

const LIBRARY_KEY = Symbol("status-vault:library");

/**
 * The status library: the loaded items, the active filter, selection and viewer position.
 * One instance per context, provided by the root layout so the viewer and the grid share it.
 */
export class Library {
  private session: Session;
  private progressHandle: ListenerHandle | null = null;
  private disposed = false;
  private saveInFlight: Promise<SaveResult | null> | null = null;

  items = $state.raw<StatusItem[]>([]);
  newKeys = $state<Set<string>>(new Set());
  savedKeys = $state<Set<string>>(new Set());
  filter = $state<FilterKind>("all");
  selected = $state<Set<string>>(new Set());
  loading = $state(true);
  refreshing = $state(false);
  error = $state<AppError | null>(null);
  saving = $state(false);
  stopping = $state(false);
  saveProgress = $state<SaveProgress | null>(null);

  counts = $derived.by(() => {
    const counts = { all: this.items.length, image: 0, video: 0, audio: 0 };
    for (const item of this.items) {
      if (item.kind === "image") counts.image++;
      else if (item.kind === "video") counts.video++;
      else if (item.kind === "audio") counts.audio++;
    }
    return counts;
  });

  filtered = $derived(
    this.filter === "all"
      ? this.items
      : this.items.filter((item) => item.kind === this.filter),
  );

  selectedItems = $derived(
    this.items.filter((item) => this.selected.has(item.key)),
  );
  selectedBytes = $derived(
    this.selectedItems.reduce((total, item) => total + item.size, 0),
  );
  selecting = $derived(this.selected.size > 0);

  constructor(session: Session) {
    this.session = session;
  }

  async load(options: { silent?: boolean } = {}): Promise<void> {
    if (options.silent) this.refreshing = true;
    else this.loading = true;
    try {
      const folders = this.session.folders;
      const lists = await Promise.all(
        folders.map((folder) =>
          this.session.bridge.listStatuses({ uri: folder.uri }),
        ),
      );
      const byKey = new Map<string, StatusItem>();
      for (const item of lists.flat()) byKey.set(item.key, item);
      this.items = [...byKey.values()].sort(
        (a, b) => b.modifiedAt - a.modifiedAt,
      );
      this.newKeys = new Set(await this.session.bridge.getNewKeys());
      this.savedKeys = new Set(
        await this.session.bridge.getSavedKeys({
          keys: this.items.map((item) => item.key),
        }),
      );
      this.error = null;
      // Opening the statuses screen counts as seeing the library; the New
      // pills keep the snapshot above.
      await this.session.markSeen(this.items.map((item) => item.key));
    } catch (error) {
      this.error = toAppError(error);
    } finally {
      this.loading = false;
      this.refreshing = false;
    }
  }

  setFilter(filter: FilterKind): void {
    this.filter = filter;
  }

  toggle(key: string): void {
    const next = new Set(this.selected);
    if (next.has(key)) next.delete(key);
    else next.add(key);
    this.selected = next;
  }

  selectAll(): void {
    this.selected = new Set(this.filtered.map((item) => item.key));
  }

  clearSelection(): void {
    this.selected = new Set();
  }

  async refreshSavedKeys(
    keys: string[] = this.items.map((item) => item.key),
  ): Promise<void> {
    const saved = new Set(await this.session.bridge.getSavedKeys({ keys }));
    const next = new Set(this.savedKeys);
    for (const key of keys) {
      if (saved.has(key)) next.add(key);
      else next.delete(key);
    }
    this.savedKeys = next;
  }

  /**
   * Save a batch of keys with one toast and one saved-key refresh.
   * Returns null when a save is already running or the batch is empty.
   */
  async save(keys: string[]): Promise<SaveResult | null> {
    if (keys.length === 0 || this.saving || this.stopping) return null;
    this.saving = true;
    this.saveProgress = { completed: 0, total: keys.length, failed: 0 };
    const run = async (): Promise<SaveResult | null> => {
      try {
        const result = await this.session.bridge.saveMany({ keys });
        if (result.saved > 0) {
          toast.success(`Saved ${formatCount(result.saved, "status")}`, {
            description: this.session.saveDestination,
            action: {
              label: "Open",
              onClick: () => void this.session.openSaveFolder(),
            },
          });
        } else if ((result.skipped ?? 0) > 0) {
          toast.info("Already saved", {
            description: this.session.saveDestination,
          });
        }
        if (result.failed > 0) {
          toast.error(
            `${formatCount(result.failed, "status")} could not be saved`,
          );
        }
        try {
          await this.refreshSavedKeys();
        } catch {
          // The save succeeded; a failed saved-key refresh must not hide that.
        }
        return result;
      } catch (error) {
        const appError = toAppError(error);
        if (appError.code !== "JOB_CANCELLED") {
          toast.error(appError.title, { description: appError.body });
        }
      } finally {
        this.saving = false;
        this.saveProgress = null;
      }
      return null;
    };
    const inFlight = run();
    this.saveInFlight = inFlight;
    try {
      return await inFlight;
    } finally {
      if (this.saveInFlight === inFlight) this.saveInFlight = null;
    }
  }

  async saveSelected(): Promise<SaveResult | null> {
    if (this.selected.size === 0) return null;
    const result = await this.save([...this.selected]);
    if (result) this.clearSelection();
    return result;
  }

  async cancelSave(): Promise<void> {
    if (this.stopping) return;
    this.stopping = true;
    try {
      await this.session.bridge.cancelSave();
      // Keep the UI busy until the native job is actually inactive.
      await this.saveInFlight;
    } finally {
      this.stopping = false;
    }
  }

  async share(item: StatusItem): Promise<void> {
    try {
      await this.session.bridge.share({ key: item.key });
    } catch (error) {
      const appError = toAppError(error);
      toast.error(appError.title, { description: appError.body });
    }
  }

  async markOpened(key: string): Promise<void> {
    if (!this.newKeys.has(key)) return;
    const next = new Set(this.newKeys);
    next.delete(key);
    this.newKeys = next;
    await this.session.markSeen([key]);
  }

  indexOf(key: string): number {
    return this.filtered.findIndex((item) => item.key === key);
  }

  byKey(key: string): StatusItem | undefined {
    return this.items.find((item) => item.key === key);
  }

  neighbour(key: string, direction: -1 | 1): string | null {
    const index = this.indexOf(key);
    if (index < 0) return null;
    return this.filtered[index + direction]?.key ?? null;
  }

  /**
   * Register the save-progress listener once. Returns a cleanup for the component
   * that owns this library.
   */
  startListening(): () => void {
    this.disposed = false;
    void this.session.bridge
      .addListener("saveProgress", (progress) => {
        this.saveProgress = progress;
      })
      .then((handle) => {
        if (this.disposed) void handle.remove();
        else this.progressHandle = handle;
      });
    return () => {
      this.disposed = true;
      void this.progressHandle?.remove();
      this.progressHandle = null;
    };
  }
}

export function setLibrary(library: Library): void {
  setContext(LIBRARY_KEY, library);
}

export function getLibrary(): Library {
  return getContext<Library>(LIBRARY_KEY);
}
