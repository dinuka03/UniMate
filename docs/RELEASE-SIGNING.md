# Permanent release signing

## Preparation status

The personal-use update preserves application ID `com.unimate.app`, Room schema 7, minimum API 26 and target API 35. Version 1.0.0 uses version code 11. Gradle has no release signing configuration or credential inputs. The owner signed v1.0.0 with the replacement permanent PKCS12 key under alias `unimate-release-v2`. Keep the original v0.9.0 key and recovery copy in place. The original key password is unavailable.

## Owner-controlled key

The owner approved password-protected PKCS12 storage on a local unencrypted drive outside the repository and all Git worktrees. Windows permissions restrict the signing and recovery locations to the owner and SYSTEM. The original and replacement key files each match their respective local recovery copy by SHA-256. Keep `unimate-release-v2.p12` in `Signing` and its copy in `Signing-Recovery` under `D:\UniMate-Private-Backup`.

Verify the replacement recovery certificate in an interactive PowerShell console with transcription, screen recording and session logging disabled. Set `$recoveryKeystore` to the local replacement backup file and run `keytool -list -v -storetype PKCS12 -keystore $recoveryKeystore -alias unimate-release-v2`. Enter the password at the prompt and compare the public certificate SHA-256 fingerprint with the owner’s record.

The independent physical-media backup remains pending. Copy the keystore to separate encrypted media without overwriting an existing copy, compare its file checksum with the original and verify the certificate interactively. Keep the password separately in the owner’s password manager. Keep passwords out of command arguments, shell history, CI and chat. Keep the keystore and credentials outside the build, app sources and repository. The APK contains the public certificate and signature. [Android key storage guidance](https://developer.android.com/studio/publish/app-signing#secure-shared-keystore)

## Sign and verify after approval

The owner successfully signed with SDK Build Tools 35.0.0 and JDK 21 using the workflow below. Run it from the repository root in a local interactive PowerShell session with transcription and session recording disabled. The password is briefly plaintext in the current process environment, inherited by the two tools, and is removed before APK verification. Close the session after signing. The output guard preserves both signed APKs. [Android command-line signing](https://developer.android.com/build/building-cmdline#sign_cmdline)

```powershell
$buildTools = 'C:\Users\prasad\tools\android-sdk\build-tools\35.0.0'
$jdkBin = 'C:\Users\prasad\tools\jdk-21.0.13.1+2\bin'
$signerJar = Join-Path $buildTools 'lib\apksigner.jar'
$keystore = 'D:\UniMate-Private-Backup\Signing\unimate-release-v2.p12'
$unsigned = (Resolve-Path 'app/build/outputs/apk/release/app-release-unsigned.apk').Path
$expectedSha256 = 'E9920E85E7B904CD9EF21C9FB716B204CE0BDD7DF4EC574ACE9B3C3B7E45E40F'
$outputDir = New-Item -ItemType Directory -Path 'release/1.0.0' -Force
$signed = Join-Path $outputDir.FullName 'UniMate.apk'
$alias = 'unimate-release-v2'
if ((Get-FileHash -Algorithm SHA256 -LiteralPath $unsigned).Hash -ne $expectedSha256) {
    throw 'Unsigned APK differs from the verified artifact.'
}
if (Test-Path -LiteralPath $signed) { throw 'Choose a new signed APK output path.' }
& "$buildTools\zipalign.exe" -c -P 16 4 $unsigned
if ($LASTEXITCODE -ne 0) { throw 'Unsigned APK alignment check failed.' }
if (Test-Path Env:UNIMATE_SIGNING_PASS) { throw 'Use a fresh PowerShell session.' }
$secret = $null
$buffer = [IntPtr]::Zero
try {
    $secret = Read-Host 'Replacement keystore password' -AsSecureString
    if ($secret.Length -eq 0) { throw 'Keystore password is required.' }
    $buffer = [Runtime.InteropServices.Marshal]::SecureStringToBSTR($secret)
    $env:UNIMATE_SIGNING_PASS = [Runtime.InteropServices.Marshal]::PtrToStringBSTR($buffer)
    & "$jdkBin\keytool.exe" -list -storetype PKCS12 -keystore $keystore -alias $alias -storepass:env UNIMATE_SIGNING_PASS
    if ($LASTEXITCODE -ne 0) { throw 'Keystore verification failed.' }
    & "$jdkBin\java.exe" -jar $signerJar sign --ks $keystore --ks-type PKCS12 --ks-key-alias $alias --ks-pass env:UNIMATE_SIGNING_PASS --v4-signing-enabled false --in $unsigned --out $signed
    if ($LASTEXITCODE -ne 0) { throw 'APK signing failed.' }
} finally {
    Remove-Item Env:UNIMATE_SIGNING_PASS -ErrorAction SilentlyContinue
    if ($buffer -ne [IntPtr]::Zero) {
        [Runtime.InteropServices.Marshal]::ZeroFreeBSTR($buffer)
    }
    if ($null -ne $secret) { $secret.Dispose() }
}
& "$jdkBin\java.exe" -jar $signerJar verify --verbose --print-certs -Werr $signed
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

Compare the certificate SHA-256 against `86856f9b28d5d582820ade0c47f26ce4108a83df7c603e755ae43ab7bb397151`. Confirm application ID `com.unimate.app`, version `1.0.0` with version code 11, minimum API 26 and target API 35. Check that the manifest omits Internet permission. Scan the signed ZIP for PDF names and headers, the known private PDF digest and signing or credential files. Check outgoing Git objects and the staged file list before any push. Keep only verification results and public certificate or artifact fingerprints in release evidence. [apksigner reference](https://developer.android.com/tools/apksigner)

## Test the data-preserving update

Use a disposable emulator or dedicated test device and synthetic records. First identify the application ID, version code and signing certificate of any installed build. Android updates require the same ID and signing identity or valid signing lineage, with a version code that meets platform requirements. A build signed with a different debug certificate cannot be updated in place by the permanent release key. Leave that installation intact. If needed, use a separate clean test environment with a previous build signed by the same approved release key. An encrypted backup and restore is a separate migration path for builds with incompatible signers. [Android update requirements](https://developer.android.com/google/play/app-updates)

1. Seed the same-signer baseline with synthetic timetable, attendance, signatures, planner and settings data. Save an encrypted backup outside the test installation and record the before-state.
2. Verify both APK certificates and confirm the candidate has a higher version code for the upgrade test. Apply it with `adb -s <test-device-serial> install -r <signed-apk>`. If Android rejects the update, preserve the installation and record the error.
3. Compare the records and settings after launch. Exercise database migration, app lock, notification reconciliation, widget refresh and backup restore. Record the Android API level, version codes, public signer fingerprint, exact APK bytes and outcome. Test the first signed install and optimized startup separately.

The original signed v0.9.0 APK remains 2,672,371 bytes with SHA-256 `F58861F8B5E2A98F1B43A3780701945CB54C80B45A284578EC7EFC2ADBD8A5AE`. The replacement-signed `release/1.0.0/UniMate.apk` is 2,697,059 bytes with SHA-256 `93F742F2B5F58ECB4EF272929D001FEC201520ED2F1583A98FCBA19B09C96EA2`. The signer change requires a clean installation and backup restore for the existing phone data. Leave the phone installation intact until the restore acceptance and separate migration approval. Independent physical-media key backup, historical GitHub PDF remediation, and representative-device acceptance remain open. [Release-readiness checklist](RELEASE-READINESS.md)
