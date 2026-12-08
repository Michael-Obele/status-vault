import type { AppError } from "#lib/types";

/**
 * Every native error code maps to one plain-language presentation.
 * Kotlin never returns a sentence; all wording lives here and in the screens.
 */
export const ERROR_CATALOGUE: Record<string, { title: string; body: string }> =
  {
    FOLDER_NOT_GRANTED: {
      title: "Folder access was lost",
      body: "Android forgot the folder, often after a WhatsApp reinstall. Pick it again to keep seeing statuses.",
    },
    FOLDER_INVALID: {
      title: "That folder has no statuses",
      body: "Pick the hidden .Statuses folder inside Android/media/com.whatsapp.",
    },
    SAVE_FOLDER_CONFLICT: {
      title: "Pick a different save folder",
      body: "Saving into WhatsApp's status folder isn't allowed.",
    },
    PERMISSION_DENIED: {
      title: "Android didn't allow access",
      body: "Try again, or turn it on in Settings.",
    },
    FILE_GONE: {
      title: "This status expired",
      body: "WhatsApp deleted it. Try the next one.",
    },
    UNSUPPORTED_MEDIA: {
      title: "Can't play this one",
      body: "This format isn't supported here. You can still save or share it.",
    },
    STORAGE_FULL: {
      title: "Not enough space",
      body: "Free up some space, then save again.",
    },
    NOTIFICATION_DENIED: {
      title: "Notifications are off",
      body: "Turn them on in Settings if you want to know about new statuses.",
    },
    JOB_CANCELLED: {
      title: "Cancelled",
      body: "",
    },
    INTERNAL: {
      title: "Something went wrong",
      body: "Try again. If it keeps happening, reopen the app.",
    },
  };

/** Pull the stable code out of a Capacitor rejection, whatever shape it has. */
export function errorCode(error: unknown): string {
  if (typeof error === "object" && error !== null) {
    const candidate = error as { code?: unknown; message?: unknown };
    if (
      typeof candidate.code === "string" &&
      candidate.code in ERROR_CATALOGUE
    ) {
      return candidate.code;
    }
  }
  return "INTERNAL";
}

export function toAppError(error: unknown): AppError {
  const code = errorCode(error);
  const entry = ERROR_CATALOGUE[code] ?? ERROR_CATALOGUE.INTERNAL;
  return { code, title: entry.title, body: entry.body };
}
