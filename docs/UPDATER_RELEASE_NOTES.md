# Localized updater release notes

The built-in updater shows the "What's new" text in the app language first,
then the system language, then English. The GitHub release body stays the
readable English note; translations ship as one small release asset so the
body does not grow with every language.

## Release asset

Attach a file named exactly `LilyBloom-Music-update-notes.json` to the
release, next to the APKs:

```json
{
  "version": 1,
  "notes": {
    "en": "- Faster startup\n- Fixed the queue",
    "id": "- Startup lebih cepat\n- Antrean diperbaiki",
    "ja": "- 起動が速くなりました",
    "zh-CN": "- 启动更快",
    "zh-TW": "- 啟動更快",
    "zh-HK": "- 啟動更快"
  }
}
```

Rules:

- Values are Markdown, the same rendering the updater dialog already uses.
- Keys are language tags. Regional variants collapse to their language
  (`pt-BR` uses `pt`), the legacy Indonesian code `in` resolves to `id`, and
  Chinese keeps `zh-CN`, `zh-TW`, and `zh-HK` distinct (`zh-Hant` resolves
  to `zh-TW`, `zh-Hans` and plain `zh` to `zh-CN`).
- A bare locale map without the `notes` wrapper is accepted, as are values
  shaped as `{"notes": "..."}` or an array of lines.
- Keep the file under 512 KiB. Oversized, malformed, or missing assets are
  ignored and the updater falls back to the release body; the update prompt
  is never delayed or blocked by this asset.
- The parsed asset is cached per release version, so a later network failure
  still shows the localized notes for that version.

## Release-body sections (fallback)

When no asset is attached, the release body may carry language sections with
invisible markers, which do not show on the GitHub release page:

```markdown
<!-- lilybloom-notes:en -->
- Faster startup
<!-- /lilybloom-notes -->
<!-- lilybloom-notes:id -->
- Startup lebih cepat
<!-- /lilybloom-notes -->
```

Tagged headings (`## [id]`) are accepted too. A plain single-language body
keeps working exactly as before.
