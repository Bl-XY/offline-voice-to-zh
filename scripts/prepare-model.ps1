# Run from any working directory. Only verified weights are installed in assets.
$ErrorActionPreference = 'Stop'
$name = 'ggml-base-q5_1.bin'
$revision = '5359861c739e955e79d9a303bcbc70fb988958b1'
$expected = '422f1ae452ade6f30a004d7e5c6a43195e4433bc370bf23fac9cc591f01a8898'
$model = Join-Path $PSScriptRoot "../app/src/main/assets/$name"

function Test-OfflineVoiceModel([string]$Path) {
    return (Get-Item -LiteralPath $Path).Length -eq 59707625 -and
        (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash -eq $expected
}

if (Test-Path -LiteralPath $model) {
    if (-not (Test-OfflineVoiceModel $model)) {
        throw "Existing model differs from the pinned version. Move it aside before retrying: $model"
    }
    Write-Output "Verified existing $name"
    return
}

$url = "https://huggingface.co/ggerganov/whisper.cpp/resolve/$revision/$name"
$partial = "$model.part-$([guid]::NewGuid())"
try {
    & curl.exe --fail --location --proto '=https' --retry 2 --silent --show-error --output $partial $url
    if ($LASTEXITCODE -ne 0) { throw "Download failed (curl exit $LASTEXITCODE)" }
    if (-not (Test-OfflineVoiceModel $partial)) { throw 'Model size or SHA-256 mismatch.' }
    [System.IO.File]::Move($partial, $model)
    Write-Output "Downloaded and verified $name"
} finally {
    if (Test-Path -LiteralPath $partial) { Remove-Item -LiteralPath $partial }
}
