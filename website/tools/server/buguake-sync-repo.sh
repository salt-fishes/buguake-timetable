#!/usr/bin/env bash
# bu gua ke: sync the import-source mirror (shiguang_warehouse) into the web root.
#
# Layout served to the app:
#   /repo/<owner>/<name>/main/resources/...
#   /repo/<owner>/<name>/index-pb-release/school_index.pb
#
# Failure policy: a repo whose clone fails keeps its previous mirror.
# Exit code 1 if any repo failed (systemd marks the run failed; timer retries later).
set -u

export GIT_TERMINAL_PROMPT=0

REPOS=("salt-fishes/shiguang_warehouse" "ShiGuangSchedule/shiguang_warehouse")
ROOT=/var/www/buguake/repo
TMP=$(mktemp -d /tmp/buguake-repo.XXXXXX)
trap 'rm -rf "$TMP"' EXIT

fail=0
for repo in "${REPOS[@]}"; do
  owner=${repo%%/*}
  name=${repo##*/}
  main="$TMP/$owner-$name-main"
  idx="$TMP/$owner-$name-idx"

  if ! git clone --depth 1 --single-branch --branch main \
      "https://github.com/$repo" "$main" >/dev/null 2>&1; then
    echo "[sync] $repo: main clone failed, keep old mirror" >&2
    fail=1
    continue
  fi
  if [ ! -d "$main/resources" ]; then
    echo "[sync] $repo: no resources/, keep old mirror" >&2
    fail=1
    continue
  fi

  if ! git clone --depth 1 --single-branch --branch index-pb-release \
      "https://github.com/$repo" "$idx" >/dev/null 2>&1; then
    echo "[sync] $repo: index clone failed, keep old mirror" >&2
    fail=1
    continue
  fi
  if [ ! -f "$idx/school_index.pb" ]; then
    echo "[sync] $repo: missing school_index.pb, keep old mirror" >&2
    fail=1
    continue
  fi

  staging="$TMP/stage-$owner-$name"
  mkdir -p "$staging/main" "$staging/index-pb-release"
  cp -a "$main/resources" "$staging/main/"
  cp "$idx/school_index.pb" "$staging/index-pb-release/"

  dest="$ROOT/$owner/$name"
  rm -rf "$dest"
  mkdir -p "$ROOT/$owner"
  mv "$staging" "$dest"
  echo "[sync] $repo -> $(du -sh "$dest" | cut -f1)"
done

chmod -R a+rX "$ROOT" 2>/dev/null || true

# Deploy the refreshed site (including /repo) to Cloudflare Pages when an API token is configured.
if [ -x /usr/local/bin/buguake-deploy-pages.sh ] && [ -f /etc/buguake/cloudflare.env ]; then
  if ! /usr/local/bin/buguake-deploy-pages.sh; then
    echo "[sync] Cloudflare Pages deploy failed" >&2
    fail=1
  fi
fi

exit "$fail"
