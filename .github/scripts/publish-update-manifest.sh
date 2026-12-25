#!/usr/bin/env bash
set -euo pipefail

if [[ $# -lt 2 ]]; then
  echo "Usage: $0 <official|beta> <tag_name>" >&2
  exit 1
fi

CHANNEL="$1"
TAG_NAME="$2"
REPO="${GITHUB_REPOSITORY:-huimao28/rednote-notify-evo}"
BRANCH="update-manifests"

case "$CHANNEL" in
  official|beta) ;;
  *)
    echo "Unsupported channel: $CHANNEL (expected 'official' or 'beta')" >&2
    exit 1
    ;;
esac

JQ_RELEASE_FILTER='{
  tag_name,
  name,
  body,
  html_url,
  prerelease,
  created_at,
  assets: [
    (.assets // [])[]
    | {
        browser_download_url,
        content_type,
        created_at,
        id,
        name,
        size,
        state,
        url
      }
  ]
}'

fetch_tag_manifest() {
  local tag="$1"
  local attempt=1
  local payload=""
  while [[ $attempt -le 5 ]]; do
    if payload="$(gh api "repos/${REPO}/releases/tags/${tag}" 2>/dev/null)"; then
      local apk_count
      apk_count="$(jq '[(.assets // [])[] | select((.name // "") | endswith(".apk"))] | length' <<<"$payload")"
      if [[ "$apk_count" -gt 0 || $attempt -eq 5 ]]; then
        jq "$JQ_RELEASE_FILTER" <<<"$payload"
        return 0
      fi
    fi
    sleep 2
    attempt=$((attempt + 1))
  done
  echo "Failed to fetch release for tag ${tag}" >&2
  return 1
}

fetch_latest_channel_manifest() {
  local want_prerelease="$1"
  local releases
  releases="$(gh api "repos/${REPO}/releases?per_page=30")"
  jq --argjson pre "$want_prerelease" "
    [
      .[]
      | select((.draft // false) == false)
      | select((.prerelease // false) == \$pre)
      | select(([(.assets // [])[] | select((.name // \"\") | endswith(\".apk\"))] | length) > 0)
    ]
    | first
    | if . == null then empty else ${JQ_RELEASE_FILTER} end
  " <<<"$releases"
}

WORKTREE_DIR="$(mktemp -d)"
cleanup() {
  git worktree remove --force "$WORKTREE_DIR" >/dev/null 2>&1 || true
  rm -rf "$WORKTREE_DIR" >/dev/null 2>&1 || true
}
trap cleanup EXIT

if git ls-remote --exit-code --heads origin "$BRANCH" >/dev/null 2>&1; then
  git fetch origin "${BRANCH}:${BRANCH}" --depth=1
  git worktree add "$WORKTREE_DIR" "$BRANCH"
else
  git worktree add --orphan -b "$BRANCH" "$WORKTREE_DIR"
fi

fetch_tag_manifest "$TAG_NAME" > "${WORKTREE_DIR}/${CHANNEL}.json"

# Backfill the sibling channel if it does not exist yet on the manifest branch.
if [[ "$CHANNEL" == "official" && ! -f "${WORKTREE_DIR}/beta.json" ]]; then
  beta_payload="$(fetch_latest_channel_manifest true || true)"
  if [[ -n "$beta_payload" ]]; then
    printf '%s\n' "$beta_payload" > "${WORKTREE_DIR}/beta.json"
  fi
elif [[ "$CHANNEL" == "beta" && ! -f "${WORKTREE_DIR}/official.json" ]]; then
  official_payload="$(fetch_latest_channel_manifest false || true)"
  if [[ -n "$official_payload" ]]; then
    printf '%s\n' "$official_payload" > "${WORKTREE_DIR}/official.json"
  fi
fi

git -C "$WORKTREE_DIR" config user.name "github-actions[bot]"
git -C "$WORKTREE_DIR" config user.email "41898282+github-actions[bot]@users.noreply.github.com"
git -C "$WORKTREE_DIR" add -A

if git -C "$WORKTREE_DIR" diff --cached --quiet; then
  echo "Update manifest for ${CHANNEL} (${TAG_NAME}) is unchanged; skipping push."
  exit 0
fi

git -C "$WORKTREE_DIR" commit -m "chore(update-manifests): publish ${CHANNEL} ${TAG_NAME}"
git -C "$WORKTREE_DIR" push origin "HEAD:${BRANCH}"
echo "Published ${CHANNEL}.json for ${TAG_NAME} to ${BRANCH}."
