#!/usr/bin/env bash
# Deploy /var/www/buguake to Cloudflare Pages (project schedule) with an API token.
# Token file: /etc/buguake/cloudflare.env (root-only, chmod 600)
#   CLOUDFLARE_API_TOKEN=...
#   CLOUDFLARE_ACCOUNT_ID=...   # optional, defaults to the project account
set -u

ENV_FILE=/etc/buguake/cloudflare.env
if [ ! -f "$ENV_FILE" ]; then
  echo "[deploy] missing $ENV_FILE (CLOUDFLARE_API_TOKEN)" >&2
  exit 1
fi

set -a
# shellcheck disable=SC1090
. "$ENV_FILE"
set +a

if [ -z "${CLOUDFLARE_API_TOKEN:-}" ]; then
  echo "[deploy] CLOUDFLARE_API_TOKEN is empty" >&2
  exit 1
fi

export CLOUDFLARE_ACCOUNT_ID="${CLOUDFLARE_ACCOUNT_ID:-b8445dde38061d1df56669f05c086650}"
export WRANGLER_HIDE_BANNER=true
export CI=true

WRANGLER_BIN="${WRANGLER_BIN:-$(command -v wrangler || true)}"
if [ -z "$WRANGLER_BIN" ]; then
  echo "[deploy] wrangler not found in PATH" >&2
  exit 1
fi

echo "[deploy] deploying /var/www/buguake to Cloudflare Pages (schedule)..."
"$WRANGLER_BIN" pages deploy /var/www/buguake \
  --project-name schedule \
  --branch main \
  --commit-dirty=true
