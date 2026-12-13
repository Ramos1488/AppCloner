# App Cloner (Android)
Clones a single APK on the phone (new package `<original>.clone`) and re-signs it.

Build: push this folder to a GitHub repo, open Actions > Build APK, download the `AppCloner` artifact.

Limits: no split APKs; apps with signature checks or hardcoded package names may crash.
The signing key is lost if you uninstall App Cloner, so older clones can no longer be updated.
