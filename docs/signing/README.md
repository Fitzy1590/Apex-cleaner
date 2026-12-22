# Switching to a private signing key

The old key (`app/apex-test.keystore`) is public, so anyone could sign an app your phone accepts as an update.

## Your steps (before this is merged)

1. On your PC, download `make-key.ps1` to Downloads.
2. Open PowerShell and run: `powershell -ExecutionPolicy Bypass -File "D:\Downloads\make-key.ps1"`
3. When it says to, open https://github.com/Fitzy1590/Apex-cleaner/settings/secrets/actions/new and add the two secrets.
4. Back up the `ApexCleanerKey` folder somewhere private. Never put it in the repo or a chat.

## The one reinstall (after the merge)

Android will not update over an app signed with a different key.

Before uninstalling, inside Apex Cleaner: wake sleeping apps, turn disabled apps back on, set speeds to Normal,
and switch off any privacy or boost modes. The app forgets what it changed, so it cannot undo them later.
Note your protected (excluded) apps, quiet hours and settings: there is no backup or export.

Then uninstall, install the new version, and redo: protected apps, settings, permissions (notifications, files,
usage access, VPN, accessibility, install unknown apps), the helper-app permission and the Quick Settings tile.
If you use the web page cleaner, remove its old certificate from the phone and install the new one.
Do this on the TV too.
