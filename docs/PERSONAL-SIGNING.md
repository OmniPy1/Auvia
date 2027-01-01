# Auvia Personal: permanent private updates

The original signing key is unavailable. Android does not allow an unrelated certificate to update the existing `dev.auvia` package. The new **Auvia Personal** release therefore uses the fixed application ID `dev.auvia.personal`. The old app and temporary test candidates remain separate installations. Do not uninstall your old app until your migration has been verified.

The personal identity is not a new package per release: preserve its exact application ID, alias, and certificate forever. Every subsequent release must increment `versionCode` and use a new semantic version tag; never reuse a published tag or replace a published APK.

## Public repository — local signing

Keep the repository public. On a trusted computer with JDK 17 and Android SDK build tools 35.0.0, use `bash scripts/provision-personal-signing.sh create` once only. Back up the key and fingerprint separately from the password. Never run the link step for this public repository.

Use a clean checkout of the verified commit. Prepare the pinned dependencies, then build with `gradle -PauviaPersonal=true :app:assembleRelease` without signing credentials. Review the exact source and unsigned package. Run `bash scripts/sign-personal-local.sh /absolute/path/to/new-output-folder` from the repository root. It prompts locally and checks the certificate and package. This signs a personal build only. It does not approve a stable release or publish anything.

## Legacy private repository setup only

1. Sign into the private [OmniPy1/Auvia repository](https://github.com/OmniPy1/Auvia) as its administrator, and keep the repository private. Install JDK 17+ and the GitHub CLI on your computer.
2. Open Settings → Environments → `auvia-owner` (create it if missing). Set deployment branches and tags to **Selected branches and tags** and add the exact **branch** `main` only. Remove wildcard or tag rules. Add a required reviewer/approval where supported by your GitHub plan; allow the trusted owner to approve if this is a single-person project. Restrict main writes and require reviewed changes where supported. Do not put any personal signing secrets at the repository or organization level.
3. On your own computer, with the verified repository checkout, run:
   ```bash
   bash scripts/provision-personal-signing.sh create
   ```
   Supply a unique strong passphrase. The script creates a PKCS12 key at `~/.local/share/auvia-signing/personal/auvia-personal.p12` with alias `auvia-personal` and prints its **public** SHA-256 fingerprint. It refuses to replace a key. If provisioning is interrupted, retain the directory and inspect it before retrying; never regenerate a key after the first signed install.
4. Make at least one separate encrypted backup of that PKCS12 file and `certificate.sha256`. Save its passphrase separately in a password manager. Do not put the key, passphrase, or base64 key in Git, chat, email, or a screenshot. With the backup secured and your local GitHub CLI authenticated as the owner, run:
   ```bash
   gh auth login --hostname github.com
   bash scripts/provision-personal-signing.sh link
   ```
   Enter the same passphrase, and confirm your backup is complete. The script verifies repo privacy, admin access, environment branch policy and fingerprint before writing the environment variable `AUVIA_PERSONAL_SHA256` and environment secrets `AUVIA_PERSONAL_P12`, `AUVIA_PERSONAL_PASSWORD` through stdin. It does not replace an existing key, pin, or secret. No values are meant to be posted externally. If a partial setup occurred, it adds only missing entries when the local public pin matches.
5. Open Actions → Android verification → Run workflow → branch `main`. First set `stable=true`, `publish=false`. Approve its owner environment job if prompted. All candidate tests and the mandatory emulator visual gate must pass before signing. The `Auvia-owner` artifact contains `Auvia.apk`, certificates, checksums, test and build provenance. Compare the public signer fingerprint with your local `certificate.sha256`. No private signing material is included.
6. For the first approved release and each later release, use `stable=true`, `publish=true`. The separate publisher has repository contents-write permission but no signing secrets, rechecks the signed artifact, and creates a new private GitHub release tagged `personal-vX.Y.Z` containing the exact `Auvia.apk` asset plus evidence. A duplicate tag fails rather than overwriting. If a publish is interrupted after tag creation, examine its draft and verified artifacts before completing it manually; never blindly delete a tag or replace an already distributed APK. Download only from the authenticated private repository or the in-app authenticated updater.

## Safe migration from the old app

1. In the existing Auvia installation, use its encrypted backup/export feature, choose a strong backup passphrase, save the resulting backup file outside the app's private storage, and confirm you know the passphrase. Do not remove the existing app.
2. Install the **Auvia Personal** signed APK as a separate app. Android will not migrate old app-local data between package IDs on its own.
3. Import the encrypted backup into Auvia Personal using its restore screen. Verify your conversations, notes, preferences, and any other data offered by the backup interface; use the old app to compare. Credentials, external files, and other app-managed files not included in your backup must be reconnected or copied separately where necessary. Do not assume complete transfer merely from a successful restore message.
4. Keep your prior encrypted backup and old app until the migration is confirmed. Only then optionally uninstall the old app. For later personal releases, install the new APK **over Auvia Personal**, without uninstalling; the fixed package identity and certificate allow Android to recognize a valid in-place update. Back up before updates anyway.

## Recovery

If the private key is lost, restore the original encrypted key from your backup and use the same alias and passphrase. Do not generate a replacement for this package. The pinned fingerprint must still match before signing. If all copies of the key and passphrase are lost, another package and migration would be required. A GitHub secret cannot be downloaded from the GitHub UI.

The legacy application ID `dev.auvia` and temporary candidate package remain unmodified. Legacy owner secret names are not used by the new personal release, and the setup script does not delete or overwrite them.
