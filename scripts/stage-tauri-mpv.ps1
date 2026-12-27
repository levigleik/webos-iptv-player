[CmdletBinding()]
param()

$ErrorActionPreference = 'Stop'
$asset = 'libmpv-v0.42.0-x86_64-w64-mingw32-lgpl.zip'
$release = 'https://github.com/mpv-player/mpv/releases/download/v0.42.0'
$archiveHash = '8E5F77430EFC53EF175804BA6618527E3AF0448A0DCABF04D3CC72659D1A6FCE'
$libraryHash = '94FB87247732C59915CD59808BC582E843A71C22214B7B6C1E5563AA8149CEF4'
$destination = Join-Path $PSScriptRoot '../src-tauri/resources/mpv'
$library = Join-Path $destination 'libmpv-2.dll'
$notice = Join-Path $destination 'LICENSE.LGPL'

function Get-Sha256([string]$Path) {
    $stream = [IO.File]::OpenRead($Path)
    try {
        $hasher = [Security.Cryptography.SHA256]::Create()
        try {
            [BitConverter]::ToString($hasher.ComputeHash($stream)).Replace('-', '')
        } finally {
            $hasher.Dispose()
        }
    } finally {
        $stream.Dispose()
    }
}

if ((Test-Path -LiteralPath $library -PathType Leaf) -and
    (Test-Path -LiteralPath $notice -PathType Leaf) -and
    (Get-Sha256 $library) -eq $libraryHash) {
    return
}

$staging = Join-Path ([IO.Path]::GetTempPath()) ('iptv-libmpv-' + [Guid]::NewGuid())
New-Item -ItemType Directory -Path $staging | Out-Null
try {
    $archive = Join-Path $staging $asset
    curl.exe --fail --location --silent --show-error --max-time 120 --output $archive "$release/$asset"
    if ($LASTEXITCODE -ne 0) {
        throw 'The libmpv download failed.'
    }
    if ((Get-Sha256 $archive) -ne $archiveHash) {
        throw 'The libmpv archive failed SHA-256 verification.'
    }
    tar.exe -xf $archive -C $staging libmpv-2.dll LICENSE.LGPL
    if ($LASTEXITCODE -ne 0) {
        throw 'The libmpv archive could not be extracted.'
    }
    $extractedLibrary = Join-Path $staging 'libmpv-2.dll'
    if ((Get-Sha256 $extractedLibrary) -ne $libraryHash) {
        throw 'The libmpv DLL failed SHA-256 verification.'
    }
    New-Item -ItemType Directory -Path $destination -Force | Out-Null
    Copy-Item -LiteralPath $extractedLibrary -Destination $library -Force
    Copy-Item -LiteralPath (Join-Path $staging 'LICENSE.LGPL') -Destination $notice -Force
} finally {
    $resolved = (Resolve-Path -LiteralPath $staging).Path
    if ($resolved -eq [IO.Path]::GetFullPath($staging)) {
        Remove-Item -LiteralPath $resolved -Recurse -Force
    }
}
