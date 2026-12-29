# KafeME Project Rules

## Git Push & Release Channels
- **Default (`"push"`)**: Commit and push changes to the `beta` branch (triggers GitHub Actions prerelease `v1.0.X-beta.Y` via `.github/workflows/build-apk.yml`, published with `--prerelease`, never `--latest`). Create/track `origin/beta` from `main` if it does not exist yet.
- **Stable (`"push to stable"`)**: Only when the user explicitly says `"push to stable"`, merge/fast-forward all pending `beta` changes into `main` and push `main` (publishes Stable release `v1.0.X` with `--latest`).
- Never push to GitHub unless the user explicitly asks.
- Do not push an empty/identical `main` commit onto `beta` immediately after a stable release just to create the remote branch, as that triggers a duplicate prerelease build.

## Release Notes & Commits
- Follow `.github/workflows/build-apk.yml` patch note categories: **Hotfixes**, **Features**, **Fixes**, and **Technical details**.
- **Hotfixes exclusivity**: When releasing a hotfix-only update, start the commit message with `Hotfix:` so release notes show only the **Hotfixes** category. Never mix **Hotfixes** alongside **Features** / **Fixes**.
- **No game title names** in commit messages or patch notes (describe fixes generically, e.g., control scheme detection or landscape panel rendering).

## Settings & About UI Invariants
- Keep trailing `>` chevrons on Settings rows across both **KafeME** and **Liquid Glass** styles.
- On the **About → KafeME** row in Settings, render the red update indicator dot immediately **before** the `>` chevron in both styles.
- In **Liquid Glass** style, keep Settings rows clean without trailing value labels or monochrome swatch dots.
- Keep the **Beta updates** subscription toggle inside the top-right three-dot menu of **Settings → About → KafeME** (not as an inline card on the page).
