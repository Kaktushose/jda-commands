#!/usr/bin/env bash
# Decides whether the snapshot built by a workflow run may be published.
#
# Publishes only when the run uploaded a pr-snapshot artifact, exactly one open pull request has the run's commit as
# head, and that pull request either comes from this repository or has a maintainer approval for that commit.
# Writes publish=true|false and number=<pull request> to GITHUB_OUTPUT.
#
# Environment: GH_TOKEN, REPO, RUN_ID, HEAD_OWNER, HEAD_BRANCH, HEAD_SHA, GITHUB_OUTPUT
set -euo pipefail

skip() {
  echo "$1"
  echo "publish=false" >> "$GITHUB_OUTPUT"
  exit 0
}

artifact_count() {
  gh api "repos/$REPO/actions/runs/$RUN_ID/artifacts" \
    --jq '[.artifacts[] | select(.name == "pr-snapshot")] | length'
}

pull_request_of_head() {
  gh api --method GET "repos/$REPO/pulls" -f state=open -f head="$HEAD_OWNER:$HEAD_BRANCH" \
    --jq "[.[] | select(.head.sha == \"$HEAD_SHA\")]
          | if length == 1 then .[0] | \"\(.number) \(.head.repo.full_name)\" else empty end"
}

maintainer_approvals() {
  gh api --paginate "repos/$REPO/pulls/$1/reviews" \
    --jq ".[] | select(.state == \"APPROVED\" and .commit_id == \"$HEAD_SHA\")
              | select(.author_association == \"OWNER\" or .author_association == \"MEMBER\" or .author_association == \"COLLABORATOR\")
              | .id" | wc -l
}

[[ "$(artifact_count)" == "1" ]] || skip "No snapshot was built in run $RUN_ID."

pull=$(pull_request_of_head)
[[ -n "$pull" ]] || skip "No open pull request has $HEAD_SHA as head."
read -r number head_repo <<< "$pull"

if [[ "$head_repo" != "$REPO" && "$(maintainer_approvals "$number")" -eq 0 ]]; then
  skip "Pull request #$number from $head_repo has no maintainer approval for $HEAD_SHA."
fi

echo "number=$number" >> "$GITHUB_OUTPUT"
echo "publish=true" >> "$GITHUB_OUTPUT"
