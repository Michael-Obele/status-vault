# Status Vault

An Android-only app for keeping the WhatsApp and WhatsApp Business statuses you have already viewed: preview, save, share, light and dark, local only.

## Stack

- SvelteKit 3 + Svelte 5 (runes)
- Tailwind CSS 4 + shadcn-svelte
- Capacitor 9 + Android (Kotlin plugin for SAF, media and background work)

## Develop

```bash
bun install
bun run dev
```

## Check

```bash
bun run check
```

## Build the Android shell

```bash
bun run build
bunx cap sync android
```

## Notes

- The full plan lives in `plan/` and is gitignored.
- No Google Play. The APK is self-signed and distributed through GitHub Releases, with F-Droid as the open-source store.
- Not affiliated with WhatsApp or Meta.
