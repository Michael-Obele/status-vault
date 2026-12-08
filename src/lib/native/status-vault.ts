import { registerPlugin } from "@capacitor/core";
import type { StatusVaultPlugin } from "#lib/types";

/**
 * Capacitor's native bridge can only resolve a JS object, so methods that return an
 * array or a bare primitive arrive as `{ value }`. This adapter unwraps them, and the
 * app-facing contract stays the one in `#lib/types`.
 */
type Wrapped<T> = { value: T };

const WRAPPED_METHODS = [
  "listFolders",
  "listStatuses",
  "listSaved",
  "getSavedKeys",
  "getNewKeys",
  "getNewCount",
  "hasNotificationAccess",
  "getSaveFolder",
  "pickSaveFolder",
] as const;

type WrappedMethod = (typeof WRAPPED_METHODS)[number];

type RawStatusVaultPlugin = Omit<StatusVaultPlugin, WrappedMethod> & {
  [K in WrappedMethod]: (
    ...args: Parameters<StatusVaultPlugin[K]>
  ) => Promise<Wrapped<Awaited<ReturnType<StatusVaultPlugin[K]>>>>;
};

const Raw = registerPlugin<RawStatusVaultPlugin>("StatusVault");

const WRAPPED = new Set<PropertyKey>(WRAPPED_METHODS);

/** The only registerPlugin call in the app. */
export const StatusVault: StatusVaultPlugin = new Proxy(
  Raw as unknown as StatusVaultPlugin,
  {
    get(target, property, receiver) {
      const value = Reflect.get(target, property, receiver);
      if (
        typeof property === "string" &&
        WRAPPED.has(property) &&
        typeof value === "function"
      ) {
        return async (...args: unknown[]) => {
          const result = (await value.apply(target, args)) as Wrapped<unknown>;
          return result.value;
        };
      }
      return value;
    },
  },
);
