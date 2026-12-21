# Signing Rillboard with SignPath

Rillboard applies to the [SignPath Foundation](https://signpath.org) for free code signing of open-source software. Until signing is configured, `.github/workflows/release.yml` builds and publishes unsigned files.

## 1. Apply

Apply at <https://signpath.org/apply> with:

- **Project:** Rillboard, <https://github.com/gaffar273/Rillboard>
- **License:** MIT
- **Description:** An offline whiteboard for Windows and Linux with pen input, graphing and optional live teaching.
- **Build system:** GitHub Actions, workflow `.github/workflows/release.yml`
- **Download page:** <https://agslabs.tech/product/rillboard>
- **Code signing policy:** the *Code signing policy* section of the main README

SignPath reviews the project and may ask for changes. Turn on multi-factor authentication for your GitHub and SignPath accounts.

## 2. Configure the SignPath project

After approval, in your SignPath organization:

1. Create a project with slug `rillboard`, linked to the GitHub repository as a trusted build system.
2. Add two artifact configurations, pasting the files in this folder:
   - slug `app`: `artifact-configuration-app.xml`
   - slug `setup`: `artifact-configuration-setup.xml`
3. Use the signing policy `release-signing`. If SignPath gives it another slug, set the repository variable `SIGNPATH_SIGNING_POLICY` to that slug.
4. Create a CI user with submitter rights on the project and copy its API token.

## 3. Connect GitHub

In the repository's **Settings › Secrets and variables › Actions**:

- Secret `SIGNPATH_API_TOKEN`: the CI user's API token.
- Variable `SIGNPATH_ORGANIZATION_ID`: your SignPath organization ID.

## 4. Release

Raise `version` in `package.json`, commit, then push a matching tag:

```
git tag v2.3.2
git push origin v2.3.2
```

The workflow signs `Rillboard.exe`, builds the setup wizard around the signed app, signs `Rillboard-Setup.exe` and publishes both on the GitHub release page. Depending on the signing policy, SignPath may wait for an approver to accept each request.

After a signed release, update the winget manifest (see `winget/README.md`): the signed installer has a new SHA-256.
