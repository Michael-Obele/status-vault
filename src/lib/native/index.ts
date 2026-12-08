import { Capacitor } from '@capacitor/core';
import type { StatusVaultPlugin } from '#lib/types';
import { MockStatusVault } from './mock';
import { StatusVault } from './status-vault';

/**
 * One bridge for the whole app: the real Kotlin plugin on a device,
 * the localStorage-backed mock in a browser.
 */
export const bridge: StatusVaultPlugin = Capacitor.isNativePlatform()
	? StatusVault
	: new MockStatusVault();
