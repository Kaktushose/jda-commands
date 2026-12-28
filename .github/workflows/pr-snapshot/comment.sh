#!/usr/bin/env bash
# Posts the published snapshot versions on the pull request, updating the earlier snapshot comment if there is one.
#
# Environment: GH_TOKEN, REPO, NUMBER, HEAD_SHA, ARTIFACTS (one group:artifact:version per line)
set -euo pipefail

marker="<!-- pr-snapshot -->"

body() {
  cat <<EOF
$marker
Snapshot of $HEAD_SHA published to \`https://eldonexus.de/repository/maven-snapshots/\`:

\`\`\`
$ARTIFACTS
\`\`\`
EOF
}

existing_comment() {
  local ids
  ids=$(gh api --paginate "repos/$REPO/issues/$NUMBER/comments" \
    --jq ".[] | select(.user.login == \"github-actions[bot]\" and (.body | startswith(\"$marker\"))) | .id")
  echo "${ids%%$'\n'*}"
}

comment=$(existing_comment)
if [[ -n "$comment" ]]; then
  gh api --method PATCH "repos/$REPO/issues/comments/$comment" -f body="$(body)" > /dev/null
else
  gh api --method POST "repos/$REPO/issues/$NUMBER/comments" -f body="$(body)" > /dev/null
fi
