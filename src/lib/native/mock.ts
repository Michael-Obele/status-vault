import type {
  FolderFlavor,
  FolderGrant,
  ListenerHandle,
  MonitoringState,
  NotificationSettings,
  SavedItem,
  SaveFolder,
  SaveProgress,
  SaveResult,
  StatusItem,
  StatusKind,
  StatusVaultEvent,
  StatusVaultPlugin,
  ValidateResult,
} from "#lib/types";

/**
 * Browser mock of the StatusVault bridge.
 *
 * It keeps the same contract as the Kotlin plugin and persists to localStorage,
 * so the whole UI can be developed and tested in a browser without a device.
 * Thumbnails are inline SVGs; no network is used for the library itself.
 */

const HOUR = 3_600_000;
const STORAGE_KEY = "status-vault:mock:v1";

interface MockState {
  folders: FolderGrant[];
  seen: string[];
  saved: SavedItem[];
  settings: NotificationSettings;
  monitoring: MonitoringState;
  items: Record<string, StatusItem[]>;
  saveFolder: SaveFolder | null;
}

const DEFAULT_SETTINGS: NotificationSettings = {
  enabled: true,
  mode: "instant",
  onlyAfterSeen: false,
  intervalMinutes: 30,
  quietHours: { enabled: false, start: "22:00", end: "07:00" },
};

function defaults(): MockState {
  return {
    folders: [],
    seen: [],
    saved: [],
    settings: {
      ...DEFAULT_SETTINGS,
      quietHours: { ...DEFAULT_SETTINGS.quietHours },
    },
    monitoring: { enabled: false, intervalMinutes: 30, lastRunAt: null },
    items: {},
    saveFolder: null,
  };
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

const PALETTE: [string, string][] = [
  ["#4F46E5", "#818CF8"],
  ["#0F766E", "#2DD4BF"],
  ["#B45309", "#FBBF24"],
  ["#9D174D", "#F472B6"],
  ["#1E3A8A", "#60A5FA"],
  ["#3F6212", "#A3E635"],
];

function thumbSvg(kind: StatusKind, index: number): string {
  const [from, to] = PALETTE[index % PALETTE.length];
  const icon =
    kind === "video"
      ? '<path d="M128 104v112l88-56z" fill="white"/>'
      : kind === "audio"
        ? '<g fill="none" stroke="white" stroke-width="12" stroke-linecap="round"><path d="M112 176v-48"/><path d="M144 192v-80"/><path d="M176 168v-32"/><path d="M208 184v-64"/></g>'
        : '<circle cx="196" cy="116" r="22" fill="white"/><path d="M96 208l48-56 36 40 28-28 40 44z" fill="white"/>';
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 320 320"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="${from}"/><stop offset="1" stop-color="${to}"/></linearGradient></defs><rect width="320" height="320" fill="url(#g)"/>${icon}</svg>`;
  return `data:image/svg+xml;charset=utf-8,${encodeURIComponent(svg)}`;
}

const KIND_CYCLE: StatusKind[] = [
  "image",
  "image",
  "video",
  "image",
  "audio",
  "image",
  "video",
  "image",
  "image",
  "video",
  "image",
  "audio",
];

const MIME: Record<StatusKind, string> = {
  image: "image/jpeg",
  video: "video/mp4",
  audio: "audio/ogg",
  other: "application/octet-stream",
};

const EXTENSION: Record<StatusKind, string> = {
  image: "jpg",
  video: "mp4",
  audio: "ogg",
  other: "bin",
};

function makeItems(folder: FolderGrant, now: number): StatusItem[] {
  return KIND_CYCLE.map((kind, index) => {
    const modifiedAt = now - index * 41 * 60_000;
    const name = `status_${Math.abs(hash(folder.uri + index)).toString(16)}.${EXTENSION[kind]}`;
    return {
      key: `mock:${folder.flavor}:${index}`,
      name,
      mime: MIME[kind],
      kind,
      flavor: folder.flavor,
      size: 240_000 + index * 173_000,
      modifiedAt,
      expiresAt: modifiedAt + 24 * HOUR,
      thumbUrl: thumbSvg(kind, index),
    };
  });
}

function hash(value: string): number {
  let out = 0;
  for (let i = 0; i < value.length; i++)
    out = (out * 31 + value.charCodeAt(i)) | 0;
  return out;
}

export class MockStatusVault implements StatusVaultPlugin {
  private state: MockState;
  private listeners = new Map<string, Set<(payload: unknown) => void>>();
  private previewTokens = new Map<string, string>();
  private cancelRequested = false;

  constructor() {
    this.state = this.load();
  }

  private load(): MockState {
    if (typeof localStorage === "undefined") return defaults();
    try {
      const raw = localStorage.getItem(STORAGE_KEY);
      if (!raw) return defaults();
      const parsed = JSON.parse(raw) as Partial<MockState>;
      return {
        ...defaults(),
        ...parsed,
        settings: {
          ...DEFAULT_SETTINGS,
          ...parsed.settings,
          quietHours: {
            ...DEFAULT_SETTINGS.quietHours,
            ...parsed.settings?.quietHours,
          },
        },
      };
    } catch {
      return defaults();
    }
  }

  private persist(): void {
    if (typeof localStorage === "undefined") return;
    localStorage.setItem(STORAGE_KEY, JSON.stringify(this.state));
  }

  private emit(event: StatusVaultEvent, payload: unknown): void {
    for (const listener of this.listeners.get(event) ?? []) listener(payload);
  }

  private folder(uri: string): FolderGrant | undefined {
    return this.state.folders.find((folder) => folder.uri === uri);
  }

  private ensureItems(uri: string): StatusItem[] {
    if (!this.state.items[uri]) {
      const folder = this.folder(uri);
      if (!folder) return [];
      this.state.items[uri] = makeItems(folder, Date.now());
      this.persist();
    }
    return this.state.items[uri];
  }

  private allItems(): StatusItem[] {
    return this.state.folders.flatMap((folder) => this.ensureItems(folder.uri));
  }

  private find(key: string): { item: StatusItem; folder: FolderGrant } | null {
    for (const folder of this.state.folders) {
      const item = this.ensureItems(folder.uri).find(
        (entry) => entry.key === key,
      );
      if (item) return { item, folder };
    }
    return null;
  }

  async pickFolder(options: { flavor: FolderFlavor }): Promise<FolderGrant> {
    const existing = this.state.folders.find(
      (folder) => folder.flavor === options.flavor,
    );
    if (existing) return existing;
    const isBusiness = options.flavor === "business";
    const grant: FolderGrant = {
      uri: `content://com.android.externalstorage.documents/tree/primary%3AAndroid%2Fmedia%2F${isBusiness ? "com.whatsapp.w4b" : "com.whatsapp"}%2FWhatsApp%2FMedia%2F.Statuses`,
      flavor: options.flavor,
      displayPath: `Android/media/${isBusiness ? "com.whatsapp.w4b" : "com.whatsapp"}/WhatsApp/Media/.Statuses`,
      grantedAt: Date.now(),
      lastScanAt: null,
    };
    this.state.folders = [...this.state.folders, grant];
    this.persist();
    return grant;
  }

  async listFolders(): Promise<FolderGrant[]> {
    return this.state.folders;
  }

  async revokeFolder(options: { uri: string }): Promise<void> {
    this.state.folders = this.state.folders.filter(
      (folder) => folder.uri !== options.uri,
    );
    delete this.state.items[options.uri];
    this.persist();
  }

  async validateFolder(options: { uri: string }): Promise<ValidateResult> {
    const folder = this.folder(options.uri);
    if (!folder) return { ok: false, fileCount: 0, reason: "No folder access" };
    const items = this.ensureItems(options.uri);
    if (items.length === 0)
      return { ok: false, fileCount: 0, reason: "No status files found" };
    return { ok: true, fileCount: items.length };
  }

  async listStatuses(options: { uri: string }): Promise<StatusItem[]> {
    const folder = this.folder(options.uri);
    if (!folder)
      throw Object.assign(new Error("No folder access"), {
        code: "FOLDER_NOT_GRANTED",
      });
    const items = this.ensureItems(options.uri);
    folder.lastScanAt = Date.now();
    this.state.monitoring = { ...this.state.monitoring, lastRunAt: Date.now() };
    this.persist();
    return items;
  }

  async getThumbnail(options: {
    key: string;
  }): Promise<{ url: string; cached: boolean }> {
    const found = this.find(options.key);
    if (!found?.item.thumbUrl)
      throw Object.assign(new Error("Gone"), { code: "FILE_GONE" });
    return { url: found.item.thumbUrl, cached: true };
  }

  async prefetchThumbnails(): Promise<void> {
    // Nothing to warm: thumbnails are already inline.
  }

  async preparePreview(options: {
    key: string;
  }): Promise<{ url: string; token: string }> {
    const found = this.find(options.key);
    if (!found) throw Object.assign(new Error("Gone"), { code: "FILE_GONE" });
    const token = `preview:${options.key}`;
    this.previewTokens.set(token, options.key);
    if (found.item.kind === "video") {
      return {
        url: "https://interactive-examples.mdn.mozilla.net/media/cc0-videos/flower.mp4",
        token,
      };
    }
    if (found.item.kind === "audio") {
      return {
        url: "https://interactive-examples.mdn.mozilla.net/media/cc0-audio/t-rex-roar.mp3",
        token,
      };
    }
    return { url: found.item.thumbUrl ?? "", token };
  }

  async releasePreview(options: { token: string }): Promise<void> {
    this.previewTokens.delete(options.token);
  }

  async saveMany(options: {
    keys: string[];
    album?: string;
  }): Promise<SaveResult> {
    this.cancelRequested = false;
    const existing = new Set(
      this.state.saved.map((saved) => `${saved.name}:${saved.size}`),
    );
    const failures: { key: string; code: string }[] = [];
    let saved = 0;
    let failed = 0;
    let skipped = 0;
    for (const key of options.keys) {
      if (this.cancelRequested) {
        failures.push({ key, code: "JOB_CANCELLED" });
        break;
      }
      await delay(140);
      const found = this.find(key);
      if (!found) {
        failed++;
        failures.push({ key, code: "FILE_GONE" });
        continue;
      }
      const { item } = found;
      const identity = `${item.name}:${item.size}`;
      if (existing.has(identity)) {
        skipped++;
        continue;
      }
      existing.add(identity);
      const album =
        options.album ??
        (item.kind === "video"
          ? "Movies"
          : item.kind === "audio"
            ? "Music"
            : "Pictures");
      this.state.saved = [
        {
          uri: `content://media/external/file/mock-${this.state.saved.length + 1}`,
          name: item.name,
          mime: item.mime,
          kind: item.kind,
          size: item.size,
          savedAt: Date.now(),
          album: this.state.saveFolder?.displayPath ?? `${album}/StatusVault`,
          thumbUrl: item.thumbUrl,
        },
        ...this.state.saved,
      ];
      saved++;
      const progress: SaveProgress = {
        completed: saved,
        total: options.keys.length,
        failed,
      };
      this.emit("saveProgress", progress);
    }
    this.persist();
    return { saved, failed, skipped, failures };
  }

  async cancelSave(): Promise<void> {
    this.cancelRequested = true;
  }

  async share(): Promise<void> {
    // The system share sheet is a native surface; nothing to do in a browser.
  }

  async getSaveFolder(): Promise<SaveFolder | null> {
    return this.state.saveFolder;
  }

  async pickSaveFolder(): Promise<SaveFolder | null> {
    const folder: SaveFolder = {
      uri: "content://com.android.externalstorage.documents/tree/primary%3APictures%2FStatusSaves",
      displayPath: "Pictures/StatusSaves",
    };
    this.state.saveFolder = folder;
    this.persist();
    return folder;
  }

  async clearSaveFolder(): Promise<void> {
    this.state.saveFolder = null;
    this.persist();
  }

  async listSaved(): Promise<SavedItem[]> {
    return this.state.saved;
  }

  async getSavedKeys(options: { keys: string[] }): Promise<string[]> {
    const names = new Set(this.state.saved.map((saved) => saved.name));
    const byKey = new Map(this.allItems().map((item) => [item.key, item]));
    return options.keys.filter((key) => {
      const item = byKey.get(key);
      return item ? names.has(item.name) : false;
    });
  }

  async deleteSaved(options: { uris: string[] }): Promise<void> {
    const doomed = new Set(options.uris);
    this.state.saved = this.state.saved.filter((item) => !doomed.has(item.uri));
    this.persist();
  }

  async openSaved(): Promise<void> {
    // Native gallery intent; no-op in a browser.
  }

  async markSeen(options: { keys: string[] }): Promise<void> {
    const seen = new Set(this.state.seen);
    for (const key of options.keys) seen.add(key);
    this.state.seen = [...seen];
    this.persist();
  }

  async getNewCount(): Promise<number> {
    return (await this.getNewKeys()).length;
  }

  async getNewKeys(): Promise<string[]> {
    const seen = new Set(this.state.seen);
    return this.allItems()
      .map((item) => item.key)
      .filter((key) => !seen.has(key));
  }

  async clearSeen(): Promise<void> {
    this.state.seen = [];
    this.persist();
  }

  async getNotificationSettings(): Promise<NotificationSettings> {
    return this.state.settings;
  }

  async setNotificationSettings(options: NotificationSettings): Promise<void> {
    this.state.settings = { ...options, quietHours: { ...options.quietHours } };
    this.persist();
  }

  async requestNotificationPermission(): Promise<{ granted: boolean }> {
    if (typeof Notification === "undefined") return { granted: false };
    if (Notification.permission === "granted") return { granted: true };
    if (Notification.permission === "denied") return { granted: false };
    const result = await Notification.requestPermission();
    return { granted: result === "granted" };
  }

  async hasNotificationAccess(): Promise<boolean> {
    return false;
  }

  async openNotificationAccessSettings(): Promise<void> {
    // Native settings intent; no-op in a browser.
  }

  async setMonitoring(options: {
    enabled: boolean;
    intervalMinutes: number;
  }): Promise<{ scheduled: boolean }> {
    this.state.monitoring = {
      ...this.state.monitoring,
      enabled: options.enabled,
      intervalMinutes: options.intervalMinutes,
    };
    this.persist();
    return { scheduled: options.enabled };
  }

  async getMonitoring(): Promise<MonitoringState> {
    return this.state.monitoring;
  }

  async runScanNow(): Promise<{ newCount: number }> {
    this.state.monitoring = { ...this.state.monitoring, lastRunAt: Date.now() };
    this.persist();
    return { newCount: 0 };
  }

  async setSystemBars(): Promise<void> {
    // The browser has no Android system bars.
  }

  async clearPreviewCache(): Promise<{ freedBytes: number }> {
    return { freedBytes: 0 };
  }

  async getCacheInfo(): Promise<{ bytes: number }> {
    return { bytes: this.state.saved.length * 850_000 };
  }

  async openSaveFolder(): Promise<void> {
    // The system gallery is a native surface; nothing to do in a browser.
  }

  async addListener<T>(
    eventName: StatusVaultEvent,
    listener: (payload: T) => void,
  ): Promise<ListenerHandle> {
    const set = this.listeners.get(eventName) ?? new Set();
    // The registry is untyped on purpose; each event emits its own payload type.
    set.add(listener as unknown as (payload: unknown) => void);
    this.listeners.set(eventName, set);
    return {
      remove: async () => {
        set.delete(listener as unknown as (payload: unknown) => void);
      },
    };
  }
}
