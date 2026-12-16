#!/usr/bin/env bash
# Build the AI service image and deploy it to Cloud Run.
# Used by .github/workflows/ci-cd.yml after the unit tests pass.
#
# Required:
#   IMAGE_TAG  immutable tag for this build (normally the git commit SHA)
# Optional:
#   GCP_PROJECT (atstore-e0f4e), GCP_REGION (asia-southeast1),
#   AI_SERVICE (clothes-ai-service), ARTIFACT_REPOSITORY (clothes-ai)
#
# Existing Cloud Run environment variables (Qdrant connection, CLIP device, ...)
# are kept: this script only updates the service image. The initial environment
# is created by scripts/deploy-ai-service-cloudrun.ps1.
set -euo pipefail

root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
project="${GCP_PROJECT:-atstore-e0f4e}"
region="${GCP_REGION:-asia-southeast1}"
service="${AI_SERVICE:-clothes-ai-service}"
repository="${ARTIFACT_REPOSITORY:-clothes-ai}"
tag="${IMAGE_TAG:?IMAGE_TAG is required}"

if [ ! -d "$root/data/all_outfits/items" ]; then
  echo "missing catalog images: data/all_outfits/items" >&2
  exit 1
fi

stage="$(mktemp -d)"
trap 'rm -rf "$stage"' EXIT

mkdir -p "$stage/catalog/img"
cp -R "$root/ai-service/app" "$stage/app"
cp "$root/ai-service/requirements.txt" "$stage/requirements.txt"
cp "$root/deploy/ai-service/Dockerfile" "$stage/Dockerfile"
cp -R "$root/data/all_outfits/items/." "$stage/catalog/img/"
find "$stage" -type d -name __pycache__ -prune -exec rm -rf {} +

image="$region-docker.pkg.dev/$project/$repository/ai-service:$tag"

echo "Building $image"
gcloud builds submit "$stage" --tag "$image" --timeout=45m --project "$project"

echo "Deploying $image to $service ($region)"
gcloud run deploy "$service" \
  --image "$image" \
  --region "$region" \
  --project "$project" \
  --platform managed \
  --allow-unauthenticated \
  --memory 4Gi \
  --cpu 2 \
  --concurrency 1 \
  --min-instances 0 \
  --max-instances 1 \
  --timeout 300 \
  --cpu-boost \
  --port 8080

url="$(gcloud run services describe "$service" --region "$region" --project "$project" --format='value(status.url)')"
echo "Deployed image $image"
echo "Service URL: $url"
