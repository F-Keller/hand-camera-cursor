$ErrorActionPreference = "Stop"

Push-Location ".\mobile-ar"
npm install
npm run build
Pop-Location

Push-Location ".\desktop-agent"
npm install
npm start
Pop-Location
