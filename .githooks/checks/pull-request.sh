#!/usr/bin/env bash
# Checks the title and description of a pull request. Used by the pr-title
# workflow (.github/workflows/pr-title.yml).
#
# PRs are squash-merged with squash_merge_commit_title=PR_TITLE and
# squash_merge_commit_message=PR_BODY, so the title becomes the commit subject
# on main and the description becomes the commit body. Both get the commit
# message rules:
#   - title: commit-subject.sh --subject, no emoji, no AI attribution
#   - description: no emoji and no AI attribution on any line ("#" Markdown
#     headings included), and no HTML comments ("<!--"), which GitHub hides
#     when it renders the PR but which would land in the commit body
#
# Dependabot PRs (PR author exactly "dependabot[bot]") are merged with
# gh pr merge --subject and --body (docs/ci.md), so neither their title nor
# their description reaches main. Their description is third-party release
# notes and is not checked; their title is checked for format and emoji but
# not for the 72-character limit.
#
# LANDMINE: the Dependabot exemption is safe only because those PRs are merged
# with --subject and --body. A plain squash merge of one would put the long
# title and the release notes on main (the policy job on the push to main
# still catches an invalid subject, after the merge).
#
# The check is textual: a literal "<!--" fails even inside a code span. Write
# "HTML comment" in prose instead.
#
# Usage:
#   pull-request.sh --author <login> --title <title> --body <path>
#     <login> is the PR author (github.event.pull_request.user.login), never
#     the title or the branch name; --body "-" reads the description from stdin.
#
# Exit status: 0 when clean, 1 when a rule is broken, 2 on usage errors.
set -euo pipefail
export LC_ALL=C.UTF-8

readonly DEPENDABOT='dependabot[bot]'
here=$(cd "$(dirname "$0")" && pwd)

usage() {
    sed -n '2,/^set -euo/{/^#/s/^# \{0,1\}//p}' "$0" >&2
    exit 2
}

[[ $# -eq 6 && $1 == --author && $3 == --title && $5 == --body ]] || usage
author=$2 title=$4 body_path=$6

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
body="$tmp/body"
if [[ $body_path == - ]]; then
    cat > "$body"
else
    [[ -r $body_path ]] || { echo "pull-request: cannot read $body_path" >&2; exit 2; }
    cp "$body_path" "$body"
fi
printf '%s\n' "$title" > "$tmp/title"

status=0
if [[ $author == "$DEPENDABOT" ]]; then
    "$here/commit-subject.sh" --format-only "$title" || status=1
else
    "$here/commit-subject.sh" --subject "$title" || status=1
fi
"$here/no-emoji.sh" --text "$tmp/title" || status=1
"$here/no-ai-coauthor.sh" --text "$tmp/title" || status=1

if [[ $author == "$DEPENDABOT" ]]; then
    echo "pull-request: ${DEPENDABOT} PR: description not checked, title length not checked." \
        "Merge it with gh pr merge <n> --squash --delete-branch --subject \"<at most 72 characters>\" --body \"<short summary>\" (docs/ci.md)."
    exit "$status"
fi

"$here/no-emoji.sh" --text "$body" || status=1
"$here/no-ai-coauthor.sh" --text "$body" || status=1
if hits=$(grep -n -e '<!--' "$body"); then
    echo "pull-request: description has an HTML comment, which would land in the commit body on main (remove it):" >&2
    printf '  %s\n' "$hits" >&2
    status=1
fi
exit "$status"
