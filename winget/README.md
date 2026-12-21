# winget package

`manifests/` holds the Windows Package Manager manifests for `AGSLabs.Rillboard`, laid out as in [microsoft/winget-pkgs](https://github.com/microsoft/winget-pkgs). Once accepted there, anyone can run:

```powershell
winget install AGSLabs.Rillboard
```

## Submit a version

1. Publish `Rillboard-Setup.exe` at a permanent URL. Never replace a file at a published URL: winget checks its SHA-256.
2. Copy the previous version folder to the new version, then update `PackageVersion`, `DisplayVersion`, `InstallerUrl` and `InstallerSha256` (`Get-FileHash Rillboard-Setup.exe`).
   For releases under the Rillboard Educational Use License, set `License` to that name and point `LicenseUrl` to the LICENSE file at the release tag.
3. Check the manifest: `winget validate --manifest winget/manifests/a/AGSLabs/Rillboard/<version>`
4. Open a pull request that adds the folder to `manifests/a/AGSLabs/Rillboard/` in a fork of microsoft/winget-pkgs. Microsoft's pipeline installs the package in a test machine and scans it before a moderator merges it.

[wingetcreate](https://github.com/microsoft/winget-create) can do steps 2 to 4: `wingetcreate update AGSLabs.Rillboard --version <version> --urls <installer URL> --submit`.

After SignPath signing starts, the signed installer has a new hash, so publish it under a new version rather than replacing a published file.
