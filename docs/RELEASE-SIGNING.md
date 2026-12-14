# Permanent release signing

## Preparation status

The 14 December 2026 preparation preserves application ID `com.unimate.app`, minimum API 26 and target API 35. The verified unsigned candidate has version code 10. Gradle has no release signing configuration or credential inputs. The repository, local Android and Gradle directories, and installed tool locations checked contained only debug keystores. Confirm the signing identity with the owner and check any privately held keys or previously distributed APKs before choosing a permanent key.

## Owner-controlled key

Use a private directory on an owner-controlled encrypted volume outside the repository and all Git worktrees, for example `X:\UniMateSigning` on an encrypted removable drive. Restrict the directory to the owner, keep an independently stored encrypted backup, and retain the password separately in the owner’s password manager. Record the public certificate SHA-256 fingerprint and alias for recovery and future releases. The APK includes the public certificate and signature. The private key stays in the keystore. [Android app signing](https://developer.android.com/studio/publish/app-signing)

After separate approval, use the existing release key if one exists. If the owner confirms a first release and no permanent key, run the following manually from an interactive PowerShell console, substituting the actual mounted encrypted directory. Create that directory on the encrypted volume before running the command.

```powershell
$signingDir = 'X:\UniMateSigning'
if (-not (Test-Path -LiteralPath $signingDir -PathType Container)) {
    throw 'Mount the owner-controlled encrypted volume and create the signing directory.'
}
$keystore = Join-Path $signingDir 'unimate-release.p12'
if (Test-Path -LiteralPath $keystore) { throw 'Release keystore already exists.' }
keytool -genkeypair -storetype PKCS12 -keystore $keystore -alias unimate-release -keyalg RSA -keysize 3072 -sigalg SHA256withRSA -validity 10000 -dname 'CN=UniMate Release'
if ($LASTEXITCODE -ne 0) { throw 'Key generation failed.' }
keytool -list -v -storetype PKCS12 -keystore $keystore -alias unimate-release
if ($LASTEXITCODE -ne 0) { throw 'Keystore verification failed.' }
```

Enter the strong unique password at the hidden console prompt. Confirm the alias is a private-key entry and save the displayed certificate fingerprint in the owner’s records. Use a local console with transcription, screen recording and session logging disabled. Keep passwords out of command arguments, environment variables, files, shell history, CI and chat. Keep the keystore, private keys and credential files outside the build, app sources and repository. The repository ignores common key and credential file formats as a secondary safeguard. [Android key storage guidance](https://developer.android.com/studio/publish/app-signing#secure-shared-keystore)

## Sign and verify after approval

Build with the existing unsigned `assembleRelease` workflow and use the installed SDK Build Tools 35.0.0 to sign the verified candidate outside Gradle. Run from the repository root in a local interactive console with `$signingDir` and `$keystore` set to the owner’s existing locations. Use the verified key’s actual alias. The digest below identifies the local Task 09.2-D artifact. Use a separately verified expected digest for a later approved artifact. [Android command-line signing](https://developer.android.com/build/building-cmdline#sign_cmdline)

```powershell
$buildTools = 'C:\Users\prasad\tools\android-sdk\build-tools\35.0.0'
$unsigned = (Resolve-Path 'app/build/outputs/apk/release/app-release-unsigned.apk').Path
$expectedSha256 = '06E24709C829E3B95D70932F8FAF0C962D437FAAAE6C4D10FDE854BEB68F4E52'
$signed = Join-Path $signingDir 'UniMate-release-signed.apk'
$alias = 'unimate-release'
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $unsigned).Hash -ne $expectedSha256) {
    throw 'Unsigned APK differs from the verified artifact.'
}
if (Test-Path -LiteralPath $signed) { throw 'Choose a new signed APK output path.' }
& "$buildTools\zipalign.exe" -c -P 16 4 $unsigned
if ($LASTEXITCODE -ne 0) { throw 'Unsigned APK alignment check failed.' }
& "$buildTools\apksigner.bat" sign --ks $keystore --ks-key-alias $alias --in $unsigned --out $signed
if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
& "$buildTools\apksigner.bat" verify --verbose --print-certs -Werr $signed
if ($LASTEXITCODE -ne 0) { throw 'APK signature verification failed.' }
& "$buildTools\zipalign.exe" -c -P 16 4 $signed
if ($LASTEXITCODE -ne 0) { throw 'Signed APK alignment check failed.' }
& "$buildTools\aapt.exe" dump badging $signed | Select-String '^package:|^sdkVersion:|^targetSdkVersion:'
if ($LASTEXITCODE -ne 0) { throw 'APK manifest inspection failed.' }
$bytes = (Get-Item -LiteralPath $signed).Length
if ($bytes -ge 15000000) { throw 'Signed APK exceeds the size target.' }
$bytes
Get-FileHash -Algorithm SHA256 -LiteralPath $signed
```

Compare the certificate SHA-256 against the owner’s recorded fingerprint and confirm the manifest identity, expected version code and API levels. Scan the signed ZIP for PDF names and headers, the known private PDF digest and signing or credential files. Check outgoing Git objects and the staged file list before any push. Keep only verification results and public certificate or artifact fingerprints in release evidence. [apksigner reference](https://developer.android.com/tools/apksigner)

## Test the data-preserving update

Use a disposable emulator or dedicated test device and synthetic records. First identify the application ID, version code and signing certificate of any installed build. Android updates require the same ID and signing identity or valid signing lineage, with a version code that meets platform requirements. A build signed with a different debug certificate cannot be updated in place by the permanent release key. Leave that installation intact. If needed, use a separate clean test environment with a previous build signed by the same approved release key. An encrypted backup and restore is a separate migration path for builds with incompatible signers. [Android update requirements](https://developer.android.com/google/play/app-updates)

1. Seed the same-signer baseline with synthetic timetable, attendance, signatures, planner and settings data. Save an encrypted backup outside the test installation and record the before-state.
2. Verify both APK certificates and confirm the candidate has a higher version code for the upgrade test. Apply it with `adb -s <test-device-serial> install -r <signed-apk>`. If Android rejects the update, preserve the installation and record the error.
3. Compare the records and settings after launch. Exercise database migration, app lock, notification reconciliation, widget refresh and backup restore. Record the Android API level, version codes, public signer fingerprint, exact APK bytes and outcome. Test the first signed install and optimized startup separately.

Signed artifact verification, upgrade testing, historical GitHub PDF remediation and outstanding device acceptance remain open. [Release-readiness checklist](RELEASE-READINESS.md)
