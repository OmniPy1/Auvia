# Auvia Personal release procedure

The integration branch runs automated development checks with a disposable emulator signer. It creates no user download, tag or publication. The full release workflow remains separate. It verifies installed and visual behavior as well as an isolated Personal reinstall with an unsent draft on a tablet viewport. A same-build reinstall is only a regression test. It cannot establish migration or an upgrade from a prior version.

Run the following from a clean, pushed integration checkout on the trusted signing computer, once the source has reached 1.0.0 with a version code above 58.

```sh
python3 scripts/final-release.py
```

The command uses Python 3.11+, Git, authenticated GitHub CLI, Bash, JDK 17 and Android build tools 35.0.0 under ANDROID_HOME. Restore the existing Personal key and certificate.sha256 to ~/.local/share/auvia-signing/personal. Preserve the original identity. Never make a replacement or commit a credential.

The command dispatches one verification workflow. To reuse the exact completed dispatch while its artifacts remain available, add --run-id followed by its number. Local signing checks the exact Personal artifact, the independent receipts, the current branch tip, the release version and the public certificate pin. Output goes to ../Auvia-Personal-1.0.0. The command never publishes.

Keep ../auvia-review outside Git. The --audit-only option lists unresolved evidence IDs without building or signing. For each item, record the following in the private evidence.json array.

- id, commit, status (verified complete only after actual observation), reviewer, observed, test, implementation
- workflow, the full GitHub run URL for the exact commit
- unsignedSha256, the unsigned Personal file digest reported by the command
- receipt, a path within the review directory, and receiptSha256, the lower-case SHA-256 digest of that local file

The six live IDs correspond in order to the six Live requirements in FINAL-ADDITIONS.md. The ten addition IDs correspond to its table. Record authentic service and emulator observations, including limitations. The validator checks structure, file integrity and build identity. Independent review and owner acceptance establish the substance of each receipt. Keep credentials out of all receipts. Physical testing is waived. No paid requests or external writes are part of this command.
