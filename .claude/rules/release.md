---
paths:
  - "version.properties"
  - "VERSION"
  - "tools/release/**"
  - ".github/workflows/release*.yml"
  - ".github/workflows/code-checks.yml"
  - ".github/RELEASING.md"
  - "fastlane/Fastfile"
  - "buildSrc/src/main/java/ProjectConfigPlugin.kt"
---

# Release

Operator-facing release docs: see `.github/RELEASING.md`.

## AI-relevant facts

- `tools/release/bump.sh` is the single source of truth for version logic. The versionCode formula it implements must stay in sync with `buildSrc/src/main/java/ProjectConfigPlugin.kt`.
- CI calls `bash tools/release/bump.sh --mode=check` on every PR (`check-release-tooling` job in `code-checks.yml`). If you touch `version.properties` or `VERSION` by hand, re-run that command locally before committing.
- `release-prepare.yml` (dispatched from the Actions UI) is the **only sanctioned path** for bumping versions and creating release tags. Do not suggest editing `version.properties` directly, creating tags manually, or running the old `release.sh` (deleted).
- `validate-tag` in `release-tag.yml` delegates to `bump.sh --mode=check --expected-tag=<tag>`. Both tag format and version file consistency are validated inside the script — not in YAML.
- Run fastlane lanes from `fastlane/` (`cd fastlane && bundle exec fastlane <lane>`), in the login shell that initializes the Ruby version manager. From the repo root, or wrapped in `bash -c`, the lane dies at gem load with `Bundler::GemNotFound`, even when `bundle check` passes.
