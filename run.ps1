$ErrorActionPreference = "Stop"

$venvPython = ".\.venv\Scripts\python.exe"

if (-not (Test-Path $venvPython)) {
    $python = Get-Command python -ErrorAction SilentlyContinue
    if (-not $python) {
        Write-Host "Python nao encontrado. Instale Python 3.11+ em https://www.python.org/downloads/windows/ e marque 'Add python.exe to PATH'."
        exit 1
    }

    python -m venv .venv
}

& $venvPython -m pip install --upgrade pip
& $venvPython -m pip install -r requirements.txt
& $venvPython .\src\hand_camera_cursor.py
