# Status Saver for WhatsApp

An Android app that keeps the WhatsApp and WhatsApp Business statuses you have
already viewed. It reads the hidden `.Statuses` folder through Android's own
folder picker, shows the files in a grid, and saves the ones you choose to your
gallery at original quality. Light, dark and system themes. Local only.

Not affiliated with WhatsApp or Meta.

## What it does

- Grant the status folder once with Android's picker, remembered across reboots.
- Browse photos, videos and voice notes, newest first, with filters.
- Preview in a pager, save one or many, share, and manage what you saved.
- Opt-in notifications when new status files appear, with quiet hours.
- No server, no account, no analytics, and no internet permission in release.

## Stack

- SvelteKit 3 + Svelte 5 (runes)
- Tailwind CSS 4 + shadcn-svelte
- Capacitor 9 + Android, with one Kotlin plugin for SAF, media, gallery
  saving, state and background work

## Develop

```bash
bun install
bun run dev
```

The UI runs in a browser against a mock of the native bridge, so most work
needs no device.

## Check and test

```bash
bun run check   # svelte-check
bun run test    # Vitest
```

## Build the Android shell

```bash
bun run build
bunx cap sync android
cd android && ./gradlew :app:assembleDebug
```

Kotlin unit tests:

```bash
cd android && ./gradlew :app:testDebugUnitTest
```

## Where things live

```
src/lib/native/     the bridge, the browser mock and the error catalogue
src/lib/state/      Session and Library classes (runes)
src/lib/components/ shadcn-svelte ui, app compositions, layout
src/routes/         onboarding, statuses, viewer, saved, settings
android/app/src/main/java/com/michaelobele/statusvault/
                    the Kotlin plugin and its saf, media, gallery, state,
                    work, notify and privacy packages
```

## Distribution

No Google Play and no IzzyOnDroid. A signed APK ships through GitHub Releases
(Obtainium can update it), with F-Droid as the open-source store once the app is
stable.

## Privacy

Data stays on the device. The only data touched is the status folder you grant.
Saved media goes to the public gallery only when you tap Save or Share.
