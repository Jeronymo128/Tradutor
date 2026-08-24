$ErrorActionPreference = 'Stop'
$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot

if (-not (Get-Command java -ErrorAction SilentlyContinue)) {
    throw 'Java 17 ou superior não foi encontrado.'
}
if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) {
    throw 'Maven não foi encontrado.'
}

Write-Host 'Iniciando o Entrelinhas em http://localhost:8080' -ForegroundColor Cyan
Write-Host 'Mantenha esta janela aberta. Pressione Ctrl+C para encerrar.' -ForegroundColor DarkGray
mvn spring-boot:run
