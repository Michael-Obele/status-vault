/**
 * Shared types for the Status Vault bridge.
 *
 * These mirror the Kotlin plugin contract, with three deliberate additions the
 * UI needs that the native side does not name: `getNewKeys`, `getCacheInfo`,
 * and the Saved-library calls.
 */

export type StatusKind = "image" | "video" | "audio" | "other";
export type FolderFlavor = "whatsapp" | "business";
export type FilterKind = "all" | "image" | "video" | "audio";

export interface FolderGrant {
  uri: string;
  flavor: FolderFlavor;
  displayPath: string;
  grantedAt: number;
  lastScanAt: number | null;
}

export interface StatusItem {
  key: string;
  name: string;
  mime: string;
  kind: StatusKind;
  flavor: FolderFlavor;
  size: number;
  modifiedAt: number;
  expiresAt: number | null;
  thumbUrl: string | null;
}

export interface SaveProgress {
  completed: number;
  total: number;
  failed: number;
}

export interface SaveResult {
  saved: number;
  failed: number;
  skipped?: number;
  failures: { key: string; code: string }[];
}

export interface QuietHours {
  enabled: boolean;
  start: string;
  end: string;
}

export interface NotificationSettings {
  enabled: boolean;
  mode: "periodic" | "instant";
  onlyAfterSeen: boolean;
  intervalMinutes: number;
  quietHours: QuietHours;
}

export interface MonitoringState {
  enabled: boolean;
  intervalMinutes: number;
  lastRunAt: number | null;
}

export interface SaveFolder {
  uri: string;
  displayPath: string;
}

export interface SavedItem {
  uri: string;
  name: string;
  mime: string;
  kind: StatusKind;
  size: number;
  savedAt: number;
  album: string;
  thumbUrl: string | null;
}

export interface ValidateResult {
  ok: boolean;
  fileCount: number;
  reason?: string;
}

export interface ListenerHandle {
  remove: () => Promise<void>;
}

export type StatusVaultEvent = "saveProgress";

export interface StatusVaultPlugin {
  // Folders
  pickFolder(options: { flavor: FolderFlavor }): Promise<FolderGrant>;
  listFolders(): Promise<FolderGrant[]>;
  revokeFolder(options: { uri: string }): Promise<void>;
  validateFolder(options: { uri: string }): Promise<ValidateResult>;

  // Library
  listStatuses(options: { uri: string }): Promise<StatusItem[]>;
  getThumbnail(options: {
    key: string;
    size?: number;
  }): Promise<{ url: string; cached: boolean }>;
  prefetchThumbnails(options: { keys: string[] }): Promise<void>;
  preparePreview(options: {
    key: string;
  }): Promise<{ url: string; token: string }>;
  releasePreview(options: { token: string }): Promise<void>;

  // Saving and sharing
  saveMany(options: { keys: string[]; album?: string }): Promise<SaveResult>;
  cancelSave(): Promise<void>;
  share(options: { key: string }): Promise<void>;

  // Where saves land
  getSaveFolder(): Promise<SaveFolder | null>;
  pickSaveFolder(): Promise<SaveFolder | null>;
  clearSaveFolder(): Promise<void>;

  // Saved library
  listSaved(): Promise<SavedItem[]>;
  getSavedKeys(options: { keys: string[] }): Promise<string[]>;
  deleteSaved(options: { uris: string[] }): Promise<void>;
  openSaved(options: { uri: string }): Promise<void>;

  // Seen and notifications
  markSeen(options: { keys: string[] }): Promise<void>;
  getNewCount(): Promise<number>;
  getNewKeys(): Promise<string[]>;
  clearSeen(): Promise<void>;
  getNotificationSettings(): Promise<NotificationSettings>;
  setNotificationSettings(options: NotificationSettings): Promise<void>;
  requestNotificationPermission(): Promise<{ granted: boolean }>;
  hasNotificationAccess(): Promise<boolean>;
  openNotificationAccessSettings(): Promise<void>;

  // Monitoring
  setMonitoring(options: {
    enabled: boolean;
    intervalMinutes: number;
  }): Promise<{ scheduled: boolean }>;
  getMonitoring(): Promise<MonitoringState>;
  runScanNow(): Promise<{ newCount: number }>;

  // Privacy
  setSystemBars(options: { dark: boolean }): Promise<void>;
  clearPreviewCache(): Promise<{ freedBytes: number }>;
  getCacheInfo(): Promise<{ bytes: number }>;
  openSaveFolder(): Promise<void>;

  // Events
  addListener(
    eventName: "saveProgress",
    listener: (progress: SaveProgress) => void,
  ): Promise<ListenerHandle>;
}

export interface AppError {
  code: string;
  title: string;
  body: string;
}
