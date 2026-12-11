# Contributing to AniScroll

Thank you for helping improve AniScroll. This guide covers the basics for reporting issues, proposing features, and submitting code changes.

By participating in this project, you agree to follow our [Code of Conduct](./CODE_OF_CONDUCT.md).

## Ways to contribute

- Report bugs and regressions through GitHub Issues.
- Suggest focused feature improvements.
- Improve documentation, screenshots, and setup instructions.
- Test release builds and report device-specific problems.
- Submit code fixes and new features.
- Help other users in the community chat or Discord.

## Before opening an issue or pull request

- Search existing issues and pull requests first.
- For large or architectural changes, open an issue before writing code so the approach can be discussed.
- Keep each pull request focused on one problem or feature.
- Do not include copyrighted media, private credentials, passwords, personal data, or leaked logs in public reports.

## Development setup

### Requirements

- JDK 17
- Android SDK with the platform and build tools required by the project
- Git

### Clone the repository

```bash
git clone --recurse-submodules https://github.com/aryannayak-real/AniScroll.git
cd AniScroll
```

If you already cloned the repository without submodules:

```bash
git submodule update --init --recursive
```

### Build and test

Run the unit tests before opening a pull request:

```bash
./gradlew testDebugUnitTest
```

Build a debug APK:

```bash
./gradlew assembleDebug
```

Use the Gradle wrapper committed to the repository. Do not add a local Gradle installation requirement.

## Pull request process

1. Fork the repository and create a branch from `main`.
2. Make a small, focused change.
3. Add or update tests when behaviour changes.
4. Update `CHANGELOG.md` for user-visible changes.
5. Run `./gradlew testDebugUnitTest`.
6. Fill in the pull request template and link any related issue.
7. Respond to review feedback and keep the branch up to date.

Pull requests must pass CI before they are merged. Maintainers may ask for changes, split a large pull request, or close a change that is outside the project scope.

## Code style

- Follow the existing Kotlin and Compose style in the surrounding code.
- Keep UI work theme-token based so light, dark, AMOLED, and accent variants continue to work.
- Avoid unrelated refactoring in a bug-fix pull request.
- Prefer clear names and small functions over comments that restate the code.
- Do not commit generated build output, local SDK paths, signing keys, or secrets.

## Changelog

Add a short entry under `[Unreleased]` for user-visible changes. Keep the wording focused on what changed for users. Documentation-only and internal maintenance changes do not always need a changelog entry.

## Translations

Translation work is welcome. Keep translation changes separate from code changes when possible so they can be reviewed and merged independently.

## Security

Please do not report security vulnerabilities in a public issue. See [SECURITY.md](./SECURITY.md) for the private reporting process.

## Contributor recognition

AniScroll credits contributors through the GitHub contributors graph and the contributor image in the README. First-time contributors receive a welcome message with links to this guide and the Code of Conduct.

Thank you for contributing.
