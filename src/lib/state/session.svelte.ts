import { getContext, setContext } from "svelte";
import { bridge } from "#lib/native";
import { toAppError } from "#lib/native/errors";
import type {
  AppError,
  FolderFlavor,
  FolderGrant,
  MonitoringState,
  NotificationSettings,
  SaveFolder,
  StatusVaultPlugin,
} from "#lib/types";

const SESSION_KEY = Symbol("status-vault:session");

export const DEFAULT_SETTINGS: NotificationSettings = {
  enabled: true,
  mode: "instant",
  onlyAfterSeen: false,
  intervalMinutes: 30,
  quietHours: { enabled: false, start: "22:00", end: "07:00" },
};

export const DEFAULT_MONITORING: MonitoringState = {
  enabled: false,
  intervalMinutes: 30,
  lastRunAt: null,
};

/**
 * App-wide session state: folder grants, settings and the bridge.
 * The native layer is the source of truth; this class mirrors it and re-reads on resume.
 */
export class Session {
  readonly bridge: StatusVaultPlugin = bridge;

  folders = $state<FolderGrant[]>([]);
  settings = $state<NotificationSettings>({
    ...DEFAULT_SETTINGS,
    quietHours: { ...DEFAULT_SETTINGS.quietHours },
  });
  monitoring = $state<MonitoringState>({ ...DEFAULT_MONITORING });
  saveFolder = $state<SaveFolder | null>(null);
  newCount = $state(0);
  loading = $state(true);
  error = $state<AppError | null>(null);

  hasFolder = $derived(this.folders.length > 0);
  whatsapp = $derived(
    this.folders.find((folder) => folder.flavor === "whatsapp") ?? null,
  );
  business = $derived(
    this.folders.find((folder) => folder.flavor === "business") ?? null,
  );
  needsRegrant = $derived(this.error?.code === "FOLDER_NOT_GRANTED");

  private inFlight: Promise<void> | null = null;
  private settingsQueue: Promise<void> = Promise.resolve();

  refresh(): Promise<void> {
    if (this.inFlight) return this.inFlight;
    this.inFlight = this.doRefresh().finally(() => {
      this.inFlight = null;
    });
    return this.inFlight;
  }

  private async doRefresh(): Promise<void> {
    try {
      const [folders, settings, monitoring, newCount, saveFolder] =
        await Promise.all([
          this.bridge.listFolders(),
          this.bridge.getNotificationSettings(),
          this.bridge.getMonitoring(),
          this.bridge.getNewCount(),
          this.bridge.getSaveFolder(),
        ]);
      this.folders = folders;
      this.settings = settings;
      this.monitoring = monitoring;
      this.newCount = newCount;
      this.saveFolder = saveFolder;
      this.error = null;
    } catch (error) {
      this.error = toAppError(error);
    } finally {
      this.loading = false;
    }
  }

  async grantFolder(flavor: FolderFlavor): Promise<FolderGrant> {
    const grant = await this.bridge.pickFolder({ flavor });
    const validation = await this.bridge.validateFolder({ uri: grant.uri });
    if (!validation.ok) {
      await this.bridge.revokeFolder({ uri: grant.uri });
      throw Object.assign(
        new Error(validation.reason ?? "No statuses in that folder"),
        {
          code: "FOLDER_INVALID",
        },
      );
    }
    this.folders = await this.bridge.listFolders();
    return grant;
  }

  async revokeFolder(uri: string): Promise<void> {
    await this.bridge.revokeFolder({ uri });
    this.folders = await this.bridge.listFolders();
  }

  async chooseSaveFolder(): Promise<SaveFolder | null> {
    const folder = await this.bridge.pickSaveFolder();
    this.saveFolder = await this.bridge.getSaveFolder();
    return folder;
  }

  async useGalleryForSaves(): Promise<void> {
    await this.bridge.clearSaveFolder();
    this.saveFolder = await this.bridge.getSaveFolder();
  }

  async openSaveFolder(): Promise<void> {
    await this.bridge.openSaveFolder();
  }

  /** Where the next save lands, in words. */
  saveDestination = $derived(
    this.saveFolder ? this.saveFolder.displayPath : "Pictures/Status Saver",
  );

  /**
   * Queued so two rapid toggles merge against the latest native state instead of
   * racing a stale read-modify-write and dropping the earlier patch.
   */
  updateSettings(patch: Partial<NotificationSettings>): Promise<void> {
    const run = this.settingsQueue.then(() => this.applySettings(patch));
    this.settingsQueue = run.catch(() => {});
    return run;
  }

  private async applySettings(
    patch: Partial<NotificationSettings>,
  ): Promise<void> {
    const next: NotificationSettings = {
      ...this.settings,
      ...patch,
      quietHours: { ...this.settings.quietHours, ...(patch.quietHours ?? {}) },
    };
    await this.bridge.setNotificationSettings(next);
    this.settings = await this.bridge.getNotificationSettings();
  }

  async requestNotifications(): Promise<boolean> {
    const { granted } = await this.bridge.requestNotificationPermission();
    if (granted) await this.updateSettings({ enabled: true });
    return granted;
  }

  async refreshNewCount(): Promise<void> {
    this.newCount = await this.bridge.getNewCount();
  }

  async markSeen(keys: string[]): Promise<void> {
    if (keys.length === 0) return;
    await this.bridge.markSeen({ keys });
    await this.refreshNewCount();
  }

  async clearSeen(): Promise<void> {
    await this.bridge.clearSeen();
    await this.refreshNewCount();
  }

  async runScanNow(): Promise<number> {
    const { newCount } = await this.bridge.runScanNow();
    await this.refresh();
    return newCount;
  }

  dismissError(): void {
    this.error = null;
  }
}

export function setSession(session: Session): void {
  setContext(SESSION_KEY, session);
}

export function getSession(): Session {
  return getContext<Session>(SESSION_KEY);
}
