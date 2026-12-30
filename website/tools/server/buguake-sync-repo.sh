#!/usr/bin/env bash
# bu gua ke: rebuild /var/www/buguake from source-of-truth locations and deploy it.
#
# Sources:
#   - Website pages / assets / data / downloads/update.json: salt-fishes/buguake-timetable main
#   - Current APK: GitHub Release asset (app-release.apk) for update.json versionName,
#     previous APKs already on the server are preserved
#   - Import-source mirrors: upstream shiguang_warehouse repos
#
# Layout served to the app:
#   /repo/<owner>/<name>/main/resources/...
#   /repo/<owner>/<name>/index-pb-release/school_index.pb
#
# Failure policy: any failure keeps the previous /var/www/buguake (or old mirror item);
# exit code 1 marks the systemd unit failed so the timer retries later.
set -u

export GIT_TERMINAL_PROMPT=0

REPOS=("salt-fishes/shiguang_warehouse" "ShiGuangSchedule/shiguang_warehouse")
SITE_REPO="salt-fishes/buguake-timetable"
ROOT=/var/www/buguake
TMP=$(mktemp -d /tmp/buguake-repo.XXXXXX)
trap 'rm -rf "$TMP"' EXIT

fail=0

# ---- 1. Website static files (always from the latest main branch) ----
if ! git clone --depth 1 --single-branch --branch main \
    "https://github.com/$SITE_REPO" "$TMP/site" >/dev/null 2>&1; then
  echo "[sync] $SITE_REPO: site clone failed, keep old site" >&2
  exit 1
fi

SITE="$TMP/site/website"
if [ ! -f "$SITE/downloads/update.json" ] || [ ! -f "$SITE/index.html" ]; then
  echo "[sync] $SITE_REPO: incomplete website snapshot, keep old site" >&2
  exit 1
fi

STAGE="$TMP/www"
mkdir -p "$STAGE/downloads"
for f in index.html faq.html changelog.html privacy.html; do
  if [ ! -f "$SITE/$f" ]; then
    echo "[sync] $SITE_REPO: missing website/$f, keep old site" >&2
    exit 1
  fi
  cp -a "$SITE/$f" "$STAGE/$f"
done
for d in assets data; do
  if [ -d "$SITE/$d" ]; then
    cp -a "$SITE/$d" "$STAGE/$d"
  fi
done

# Preserve previously downloaded APKs on the server for old download links
if [ -d "$ROOT/downloads" ]; then
  cp -a "$ROOT/downloads"/*.apk "$STAGE/downloads/" 2>/dev/null || true
fi

cp -a "$SITE/downloads/update.json" "$STAGE/downloads/update.json"
version=$(sed -n 's/.*"versionName"[[:space:]]*:[[:space:]]*"\([^"]*\)".*/\1/p' \
  "$STAGE/downloads/update.json" | head -n 1)
if [ -z "$version" ]; then
  echo "[sync] update.json: missing versionName, keep old site" >&2
  exit 1
fi

apk="$STAGE/downloads/buguake-v$version.apk"
if [ ! -f "$apk" ]; then
  if ! curl -fsSL --retry 3 --connect-timeout 20 \
      "https://github.com/$SITE_REPO/releases/download/v$version/app-release.apk" \
      -o "$apk"; then
    rm -f "$apk"
    echo "[sync] $SITE_REPO: APK v$version download failed, keep old site" >&2
    exit 1
  fi
fi

# ---- 2. Import-source mirrors (rebuild into staging; fall back to old copy per repo) ----
mkdir -p "$STAGE/repo"
for repo in "${REPOS[@]}"; do
  owner=${repo%%/*}
  name=${repo##*/}
  main="$TMP/$owner-$name-main"
  idx="$TMP/$owner-$name-idx"

  keep_old_mirror() {
    if [ -d "$ROOT/repo/$owner/$name" ]; then
      mkdir -p "$STAGE/repo/$owner"
      cp -a "$ROOT/repo/$owner/$name" "$STAGE/repo/$owner/"
    fi
  }

  if ! git clone --depth 1 --single-branch --branch main \
      "https://github.com/$repo" "$main" >/dev/null 2>&1; then
    echo "[sync] $repo: main clone failed, keep old mirror" >&2
    fail=1
    keep_old_mirror
    continue
  fi
  if [ ! -d "$main/resources" ]; then
    echo "[sync] $repo: no resources/, keep old mirror" >&2
    fail=1
    keep_old_mirror
    continue
  fi

  if ! git clone --depth 1 --single-branch --branch index-pb-release \
      "https://github.com/$repo" "$idx" >/dev/null 2>&1; then
    echo "[sync] $repo: index clone failed, keep old mirror" >&2
    fail=1
    keep_old_mirror
    continue
  fi
  if [ ! -f "$idx/school_index.pb" ]; then
    echo "[sync] $repo: missing school_index.pb, keep old mirror" >&2
    fail=1
    keep_old_mirror
    continue
  fi

  mirror="$TMP/mirror-$owner-$name"
  mkdir -p "$mirror/main" "$mirror/index-pb-release"
  cp -a "$main/resources" "$mirror/main/"
  cp "$idx/school_index.pb" "$mirror/index-pb-release/"
  mkdir -p "$STAGE/repo/$owner"
  mv "$mirror" "$STAGE/repo/$owner/$name"
  echo "[sync] $repo -> ok"
done

# ---- 3. Publish staged site to /var/www/buguake ----
rm -rf "$ROOT"
mv "$STAGE" "$ROOT"
chmod -R a+rX "$ROOT" 2>/dev/null || true

# ---- 4. Deploy the full site (including /repo) to Cloudflare Pages ----
if [ -x /usr/local/bin/buguake-deploy-pages.sh ] && [ -f /etc/buguake/cloudflare.env ]; then
  if ! /usr/local/bin/buguake-deploy-pages.sh; then
    echo "[sync] Cloudflare Pages deploy failed" >&2
    fail=1
  fi
fi

exit "$fail"
