param(
    [switch]$InstallOllama
)

$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
$whisperDir = Join-Path $projectRoot 'tools\whisper'
$modelDir = Join-Path $whisperDir 'models'
$tempDir = Join-Path ([System.IO.Path]::GetTempPath()) ('entrelinhas-setup-' + [guid]::NewGuid())

Write-Host 'Preparando os modelos locais do Entrelinhas...' -ForegroundColor Cyan
New-Item -ItemType Directory -Force -Path $whisperDir, $modelDir, $tempDir | Out-Null

try {
    $whisperExe = Join-Path $whisperDir 'whisper-cli.exe'
    if (-not (Test-Path -LiteralPath $whisperExe)) {
        Write-Host 'Baixando whisper.cpp para Windows x64...'
        $release = Invoke-RestMethod -Uri 'https://api.github.com/repos/ggml-org/whisper.cpp/releases/latest'
        $asset = $release.assets | Where-Object { $_.name -eq 'whisper-bin-x64.zip' } | Select-Object -First 1
        if (-not $asset) { throw 'A versão atual do whisper.cpp não contém o pacote Windows x64 esperado.' }
        $archive = Join-Path $tempDir 'whisper.zip'
        Invoke-WebRequest -Uri $asset.browser_download_url -OutFile $archive
        $expanded = Join-Path $tempDir 'whisper'
        Expand-Archive -LiteralPath $archive -DestinationPath $expanded -Force
        $downloadedExe = Get-ChildItem -LiteralPath $expanded -Recurse -Filter 'whisper-cli.exe' | Select-Object -First 1
        if (-not $downloadedExe) { throw 'O executável whisper-cli.exe não foi encontrado no pacote.' }
        Copy-Item -Path (Join-Path $downloadedExe.Directory.FullName '*') -Destination $whisperDir -Recurse -Force
    } else {
        Write-Host 'whisper.cpp já está instalado.' -ForegroundColor DarkGray
    }

    $modelFile = Join-Path $modelDir 'ggml-small.bin'
    if (-not (Test-Path -LiteralPath $modelFile)) {
        Write-Host 'Baixando o modelo multilíngue Whisper Small (aprox. 466 MB)...'
        Invoke-WebRequest -Uri 'https://huggingface.co/ggerganov/whisper.cpp/resolve/main/ggml-small.bin' -OutFile $modelFile
    } else {
        Write-Host 'Modelo Whisper Small já está instalado.' -ForegroundColor DarkGray
    }

    $ollama = Get-Command ollama -ErrorAction SilentlyContinue
    if (-not $ollama -and $InstallOllama) {
        Write-Host 'Baixando o instalador oficial do Ollama...'
        $installer = Join-Path $tempDir 'OllamaSetup.exe'
        Invoke-WebRequest -Uri 'https://ollama.com/download/OllamaSetup.exe' -OutFile $installer
        Write-Host 'O instalador do Ollama será aberto. Conclua a instalação para continuar.' -ForegroundColor Yellow
        Start-Process -FilePath $installer -Wait
        $ollama = Get-Command ollama -ErrorAction SilentlyContinue
    }

    if ($ollama) {
        Write-Host 'Baixando/verificando o modelo de tradução qwen2.5:7b...'
        & ollama pull qwen2.5:7b
    } else {
        Write-Host ''
        Write-Host 'O whisper.cpp está pronto, mas o Ollama ainda não foi encontrado.' -ForegroundColor Yellow
        Write-Host 'Instale em https://ollama.com/download e execute novamente este script.'
        Write-Host 'Ou use: .\scripts\setup-local.ps1 -InstallOllama'
        exit 2
    }

    Write-Host ''
    Write-Host 'Configuração concluída. Execute .\scripts\run.ps1' -ForegroundColor Green
} finally {
    if (Test-Path -LiteralPath $tempDir) { Remove-Item -LiteralPath $tempDir -Recurse -Force }
}
