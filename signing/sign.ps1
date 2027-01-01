# Run in PowerShell 7 from the directory containing the private EmpathyGram-signing folder.
param(
    [Parameter(Mandatory=$true)][string]$InputApk,
    [Parameter(Mandatory=$true)][string]$OutputApk,
    [Parameter(Mandatory=$true)][string]$ExpectedSha256
)
$ErrorActionPreference='Stop'
$root=Join-Path (Get-Location) 'EmpathyGram-signing'
$cert='e97975e15b597457fb0b5626ba4057f081f00b6c297761624957618ae65a8ae2'
if((Get-FileHash -LiteralPath $InputApk -Algorithm SHA256).Hash -ne $ExpectedSha256){throw 'Input SHA-256 mismatch'}
if((Get-FileHash -LiteralPath "$root\public.der" -Algorithm SHA256).Hash -ne $cert){throw 'Certificate mismatch'}
$Jbr='C:\Program Files\Android\Android Studio\jbr\bin'
$sig=(Get-ChildItem "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1\com.android.tools.build\apksig" -Recurse -Filter 'apksig-9.3.0.jar' | Select-Object -First 1).FullName
if(-not $sig){throw 'Missing Android apksig 9.3.0'}
$build=Join-Path $env:TEMP ([guid]::NewGuid().ToString())
New-Item -ItemType Directory -Path $build|Out-Null
& "$Jbr\javac.exe" -cp $sig -d $build "$PSScriptRoot\SignLocal.java"
if ($LASTEXITCODE -ne 0){throw 'Compile error'}
try{
    $bytes=[Security.Cryptography.ProtectedData]::Unprotect([IO.File]::ReadAllBytes("$root\unlock.dpapi"),$null,[Security.Cryptography.DataProtectionScope]::CurrentUser)
    $env:EG_SIGN_PASS=[Convert]::ToBase64String($bytes)
    & "$Jbr\java.exe" -cp "$sig;$build" SignLocal "$root\empathy.p12" $InputApk $OutputApk $cert
    if ($LASTEXITCODE -ne 0){throw 'Unable to sign or verify the APK'}
    (Get-FileHash -LiteralPath $OutputApk).Hash.ToLowerInvariant()
}finally{
    Remove-Item Env:EG_SIGN_PASS -ErrorAction SilentlyContinue
    if($bytes){[Array]::Clear($bytes,0,$bytes.Length)}
    Remove-Item -LiteralPath "$build\SignLocal.class" -ErrorAction SilentlyContinue
    Remove-Item -LiteralPath $build -ErrorAction SilentlyContinue
}