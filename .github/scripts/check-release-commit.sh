#!/usr/bin/env bash
# Refuses to release a commit that isn't a tested nightly: the tagged commit must be on main,
# and WORKFLOW must have passed on main for it. Its path filters skip main pushes that change
# nothing it covers, so the commit stands on the newest passing run of an ancestor when nothing
# those paths cover changed since. Releases then skip the tests that run already passed.
#
# Usage: check-release-commit.sh WORKFLOW_FILE   (e.g. build.yml)
# Needs GH_TOKEN (actions: read), GITHUB_REPOSITORY, GITHUB_SHA, GITHUB_REF_NAME, yq (mikefarah)
# and a full-history checkout that can fetch origin.
set -euo pipefail

workflow="${1:?usage: $0 WORKFLOW_FILE}"
sha="${GITHUB_SHA:?}"

git fetch --quiet --no-tags origin main
if ! git merge-base --is-ancestor "$sha" FETCH_HEAD; then
	echo "::error::$GITHUB_REF_NAME ($sha) is not on main: tag a commit main has built" >&2
	exit 1
fi

# the workflow's push paths as git pathspecs ("!x" excludes); none means every push runs it
mapfile -t pathspecs < <(yq '(.on.push.paths // [])[]' ".github/workflows/$workflow" \
	| sed -E 's/^!(.*)/:(glob,exclude)\1/; t; s/^/:(glob)/')

for run_sha in $(gh api "repos/$GITHUB_REPOSITORY/actions/workflows/$workflow/runs?branch=main&event=push&status=success&per_page=100" --jq '.workflow_runs[].head_sha'); do
	git merge-base --is-ancestor "$run_sha" "$sha" 2>/dev/null || continue
	if git diff --quiet "$run_sha" "$sha" -- "${pathspecs[@]}"; then
		echo "$GITHUB_REF_NAME: $sha is on main and passed $workflow there (run of $run_sha)"
		exit 0
	fi
	break
done
echo "::error::main's $workflow hasn't passed for $sha: tag the commit of a nightly you tested" >&2
exit 1
