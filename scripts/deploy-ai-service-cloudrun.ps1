<#
Deploy the FastAPI AI service to Google Cloud Run.

Cloud Run builds from a staged context so the 3.5 GB DeepFashion image tree at
data/img is never uploaded. Only the 418 photos of data/all_outfits/items are
included, because catalog_outfits.py validates those files at request time.

Usage:
  ./scripts/deploy-ai-service-cloudrun.ps1
  ./scripts/deploy-ai-service-cloudrun.ps1 -SkipBuild   # redeploy existing image
#>
param(
    [string]$ProjectId = "atstore-e0f4e",
    [string]$Region = "asia-southeast1",
    [string]$Service = "clothes-ai-service",
    [string]$Repository = "clothes-ai",
    [switch]$SkipBuild
)

$ErrorActionPreference = "Stop"
$root = (Resolve-Path (Join-Path $PSScriptRoot "..")).Path

function Read-DotEnv([string]$Path) {
    $values = @{}
    if (-not (Test-Path $Path)) { return $values }
    foreach ($line in Get-Content $Path) {
        $trimmed = $line.Trim()
        if (-not $trimmed -or $trimmed.StartsWith("#")) { continue }
        $idx = $trimmed.IndexOf("=")
        if ($idx -lt 1) { continue }
        $values[$trimmed.Substring(0, $idx).Trim()] = $trimmed.Substring($idx + 1).Trim()
    }
    return $values
}

$envValues = Read-DotEnv (Join-Path $root ".env")
foreach ($key in @("QDRANT_URL", "QDRANT_API_KEY")) {
    if (-not $envValues.ContainsKey($key) -or -not $envValues[$key]) {
        throw "$key is missing from .env"
    }
}
$collection = if ($envValues.ContainsKey("QDRANT_COLLECTION") -and $envValues["QDRANT_COLLECTION"]) {
    $envValues["QDRANT_COLLECTION"]
} else {
    "all_outfits"
}

$stage = Join-Path $root ".build/ai-service"
$image = "$Region-docker.pkg.dev/$ProjectId/$Repository/ai-service:latest"

if (-not $SkipBuild) {
    Write-Host "Staging build context at $stage"
    if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
    New-Item -ItemType Directory -Path $stage -Force | Out-Null

    Copy-Item (Join-Path $root "ai-service/app") (Join-Path $stage "app") -Recurse
    Copy-Item (Join-Path $root "ai-service/requirements.txt") (Join-Path $stage "requirements.txt")
    Copy-Item (Join-Path $root "deploy/ai-service/Dockerfile") (Join-Path $stage "Dockerfile")
    New-Item -ItemType Directory -Path (Join-Path $stage "catalog/img") -Force | Out-Null
    Copy-Item (Join-Path $root "data/all_outfits/items/*") (Join-Path $stage "catalog/img") -Force

    Get-ChildItem $stage -Recurse -Directory -Filter "__pycache__" |
        Remove-Item -Recurse -Force

    Write-Host "Building $image"
    gcloud builds submit $stage --tag $image `
        --timeout=45m --project $ProjectId
    if ($LASTEXITCODE -ne 0) { throw "Cloud Build failed" }
}

$envFile = Join-Path $root ".build/ai-service.env.yaml"
@"
QDRANT_URL: "$($envValues['QDRANT_URL'])"
QDRANT_API_KEY: "$($envValues['QDRANT_API_KEY'])"
QDRANT_COLLECTION: "$collection"
CATALOG_IMAGE_DIR: "/catalog/img"
DEVICE: "cpu"
"@ | Set-Content -Path $envFile -Encoding utf8

Write-Host "Deploying $Service to Cloud Run ($Region)"
gcloud run deploy $Service `
    --image $image `
    --region $Region `
    --project $ProjectId `
    --platform managed `
    --allow-unauthenticated `
    --memory 4Gi `
    --cpu 2 `
    --concurrency 2 `
    --min-instances 0 `
    --max-instances 1 `
    --timeout 300 `
    --cpu-boost `
    --port 8080 `
    --env-vars-file $envFile
if ($LASTEXITCODE -ne 0) { throw "Cloud Run deploy failed" }

$url = gcloud run services describe $Service --region $Region --project $ProjectId `
    --format "value(status.url)"
Write-Host "Service URL: $url"
