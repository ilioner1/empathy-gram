# Android release signing

Keep the application ID org.empathy.gram and increment versionCode for every release. Keep the signing directory outside the clone. Never commit signing material or upload it to CI. The release key is encrypted with a random password protected by Windows DPAPI for the signing user. Loss of the user's Windows profile or the key can prevent future updates. Keep a separate encrypted recovery backup under the owner's control.

Run signing/sign.ps1 with PowerShell 7 from the parent of EmpathyGram-signing. Pass -InputApk, -OutputApk and -ExpectedSha256 from the successful CI build. The script uses the Android Studio JBR and Android apksig 9.3.0. It refuses to generate a replacement key and verifies the certificate and APK v2/v3 signatures. Never use an unreviewed script around the signing key. Verify the signed package with apksigner before publishing only the signed APK and matching server bundle.


The local verifier also checks the API 24 signing scheme to exercise both v2 and v3. This does not lower the application's minimum Android version. Preserve the ZIP alignment of native libraries. For the next release, install the previous signed APK on a test phone, then use adb install -r with the new release and confirm app data survives without uninstalling.
