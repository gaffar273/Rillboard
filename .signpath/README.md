# Signing Rillboard with SignPath

The Rillboard Educational Use License restricts modification and commercial use. The previous open-source signing application instructions applied to MIT releases only.

## 1. Confirm signing eligibility

Confirm that the signing provider accepts the current [license](../LICENSE) before enabling signing.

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
