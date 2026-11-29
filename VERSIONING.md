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

Releases are cut from git tags. Pushing a `v<versionName>` tag runs the **Release** workflow, which builds the app and creates the GitHub Release.

1. In a PR, bump `versionName` and `versionCode` in `app/build.gradle.kts`. `versionName` is the current `YYYY.0M` plus the next `SEQ` for the month (or `0`), and `versionCode` goes up by 1.
2. Merge the PR into `master`.
3. Tag the merge commit on `master` with a signed tag and push it:

   ```sh
   git checkout master && git pull
   git tag -s v2026.11.0 -m "v2026.11.0"
   git push origin v2026.11.0
   ```

4. Let the workflow create the release. It:
   - checks that the tag without its `v` equals `versionName` and that the tagged commit is on `master`, and stops if either is wrong;
   - builds the signed APK and AAB;
   - creates the GitHub Release for the tag, with generated release notes and both files attached.

Never create the GitHub Release by hand: the workflow creates it, and fails if one already exists for the tag.

If the version check fails, delete the tag (`git push --delete origin v<versionName>`, then `git tag -d v<versionName>`), fix `versionName` or the tag, and push again.
