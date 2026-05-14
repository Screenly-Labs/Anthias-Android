# Versioning

This project uses [Calendar Versioning](https://calver.org) with the scheme:

```
YYYY.0M.SEQ
```

| Segment | Description                                        | Example |
|---------|----------------------------------------------------|---------|
| `YYYY`  | Full year                                          | `2026`  |
| `0M`    | Zero-padded month                                  | `05`    |
| `SEQ`   | Sequential release number within the month (0-based) | `0`   |

Examples: `2026.05.0`, `2026.05.1`, `2026.06.0`

## Rules

- `SEQ` resets to `0` at the start of each new month.
- `SEQ` increments by 1 for each additional release within the same month.
- The Android `versionCode` is a separate monotonically increasing integer and never resets.

## Releasing

1. Determine the current `YYYY` and `0M`.
2. Check the last release for that month and increment `SEQ`, or start at `0`.
3. Update `versionName` and `versionCode` in `app/build.gradle.kts`.
4. Tag the commit: `git tag v2026.05.0`.
