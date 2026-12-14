# Permanent release signing

## Preparation status

The 14 December 2026 preparation preserves application ID `com.unimate.app`, minimum API 26 and target API 35. The verified unsigned candidate has version code 10. Gradle has no release signing configuration or credential inputs. The owner generated and verified the permanent PKCS12 key under alias `unimate-release` with RSA 3072 and a certificate expiring on 1 May 2054. Use this key for future releases.

## Owner-controlled key

The owner approved password-protected PKCS12 storage on a local unencrypted drive outside the repository and all Git worktrees. Windows permissions restrict the signing and recovery locations to the owner and SYSTEM. The local recovery file was copied without overwrite. The source and recovery file SHA-256 checksums matched the owner’s recorded checksum.

Verify the recovery certificate in an interactive PowerShell console with transcription, screen recording and session logging disabled. Set `$recoveryKeystore` to the local backup file and run `keytool -list -v -storetype PKCS12 -keystore $recoveryKeystore -alias unimate-release`. Enter the password at the prompt and compare the public certificate SHA-256 fingerprint with the owner’s record.

The independent physical-media backup remains pending. Copy the keystore to separate encrypted media without overwriting an existing copy, compare its file checksum with the original and verify the certificate interactively. Keep the password separately in the owner’s password manager. Keep passwords out of command arguments, shell history, CI and chat. Keep the keystore and credentials outside the build, app sources and repository. The APK contains the public certificate and signature. [Android key storage guidance](https://developer.android.com/studio/publish/app-signing#secure-shared-keystore)

## Sign and verify after approval

Build with the existing unsigned `assembleRelease` workflow and use the installed SDK Build Tools 35.0.0 to sign the verified candidate outside Gradle. Run from the repository root in a local interactive console with `$keystore` set to the owner’s existing key. The digest below identifies the local Task 10-A.3 unsigned candidate. Use a separately verified expected digest for a later approved artifact. [Android command-line signing](https://developer.android.com/build/building-cmdline#sign_cmdline)

```powershell
$buildTools = 'C:\Users\prasad\tools\android-sdk\build-tools\35.0.0'
$unsigned = (Resolve-Path 'app/build/outputs/apk/release/app-release-unsigned.apk').Path
$expectedSha256 = '1E05250B38BC81E6AD0046422A3ADB8A1B27B5EBC9A82682D719369214BF7139'
$outputDir = New-Item -ItemType Directory -Path 'release' -Force
$signed = Join-Path $outputDir.FullName 'UniMate.apk'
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

Compare the certificate SHA-256 against the owner-verified fingerprint `24:CB:F7:76:C4:40:CC:10:AB:EC:B5:6A:FA:83:DB:F1:6C:20:9D:33:8A:C1:3C:69:5E:36:83:3D:B7:9F:DF:A8`. Confirm application ID `com.unimate.app`, version `0.9.0` with version code 10, minimum API 26 and target API 35. Check that the manifest omits Internet permission. Scan the signed ZIP for PDF names and headers, the known private PDF digest and signing or credential files. Check outgoing Git objects and the staged file list before any push. Keep only verification results and public certificate or artifact fingerprints in release evidence. [apksigner reference](https://developer.android.com/tools/apksigner)

## Test the data-preserving update

Use a disposable emulator or dedicated test device and synthetic records. First identify the application ID, version code and signing certificate of any installed build. Android updates require the same ID and signing identity or valid signing lineage, with a version code that meets platform requirements. A build signed with a different debug certificate cannot be updated in place by the permanent release key. Leave that installation intact. If needed, use a separate clean test environment with a previous build signed by the same approved release key. An encrypted backup and restore is a separate migration path for builds with incompatible signers. [Android update requirements](https://developer.android.com/google/play/app-updates)

1. Seed the same-signer baseline with synthetic timetable, attendance, signatures, planner and settings data. Save an encrypted backup outside the test installation and record the before-state.
2. Verify both APK certificates and confirm the candidate has a higher version code for the upgrade test. Apply it with `adb -s <test-device-serial> install -r <signed-apk>`. If Android rejects the update, preserve the installation and record the error.
3. Compare the records and settings after launch. Exercise database migration, app lock, notification reconciliation, widget refresh and backup restore. Record the Android API level, version codes, public signer fingerprint, exact APK bytes and outcome. Test the first signed install and optimized startup separately.

The signed personal-use APK passed signature, alignment, identity, size and privacy checks and the API 35 offline smoke test. The signed artifact is 2,672,371 bytes. Its SHA-256 is `F58861F8B5E2A98F1B43A3780701945CB54C80B45A284578EC7EFC2ADBD8A5AE`. Same-signer upgrade testing, independent physical-media key backup, historical GitHub PDF remediation and outstanding device acceptance remain open. [Signed APK QA](QA-VERIFICATION.md#task-10-a3-signed-apk-smoke-test) · [Release-readiness checklist](RELEASE-READINESS.md)
