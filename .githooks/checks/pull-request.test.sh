#!/usr/bin/env bash
# Tests for pull-request.sh.
# Emoji are built from UTF-8 byte escapes so this file itself contains none.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../lib/testlib.sh
source "$here/../lib/testlib.sh"
check="$here/pull-request.sh"
template="$here/../../.github/pull_request_template.md"

beer=$(printf '\xf0\x9f\x8d\xba') # U+1F37A beer mug
arrow=$(printf '\xe2\x86\x92')    # U+2192, typographic, allowed

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
body() { printf '%s\n' "$2" > "$tmp/$1"; printf '%s\n' "$tmp/$1"; }

title="docs(ci): document the repository settings"
long_title="build(deps): bump gradle-wrapper from 9.9.0 to 9.9.3 in /server in the server group"
valid=$'## What\n\nAdd the outbox '"${arrow}"$' worker.\n\n## Why\n\nCounts must survive a lost connection.\n\nCloses #12'
comment=$'## What\n\n<!-- What changes, in a few lines. -->\nAdd the outbox.'
multiline_comment=$'## What\n\nAdd the outbox.\n<!--\nleft over from the template\n-->'
emoji=$'## What\n\nAdd the outbox '"${beer}"
emoji_heading=$'## Why '"${beer}"$'\n\nRetries.'
attribution=$'## What\n\nAdd the outbox.\n\n# Generated with Claude Code'

# Human PRs: the description becomes the commit body on main.
expect_pass "valid description" "$check" --author maria --title "$title" --body "$(body ok "$valid")"
expect_pass "empty description" "$check" --author maria --title "$title" --body "$(body empty "")"
expect_pass "description from stdin" pipe_to "$valid" "$check" --author maria --title "$title" --body -
expect_pass "the PR template itself" "$check" --author maria --title "$title" --body "$template"
expect_fail "description with an HTML comment" "$check" --author maria --title "$title" --body "$(body c1 "$comment")"
expect_output_contains "<!--" "report shows the HTML comment line" "$check" --author maria --title "$title" --body "$(body c2 "$comment")"
expect_fail "description with a multi-line HTML comment" "$check" --author maria --title "$title" --body "$(body c3 "$multiline_comment")"
expect_fail "description with an emoji" "$check" --author maria --title "$title" --body "$(body e1 "$emoji")"
expect_fail "description with an emoji in a heading" "$check" --author maria --title "$title" --body "$(body e2 "$emoji_heading")"
expect_fail "description with AI attribution" "$check" --author maria --title "$title" --body "$(body a1 "$attribution")"
expect_fail "HTML comment from stdin" pipe_to "$comment" "$check" --author maria --title "$title" --body -

# Human PRs: the title becomes the commit subject on main.
expect_fail "title over 72 characters" "$check" --author maria --title "$long_title" --body "$(body t1 "$valid")"
expect_fail "title that is not Conventional Commits" "$check" --author maria --title "Add login" --body "$(body t2 "$valid")"
expect_fail "title with an emoji" "$check" --author maria --title "feat: add login ${beer}" --body "$(body t3 "$valid")"
expect_fail "title with AI attribution" "$check" --author maria --title "feat: generated with Claude Code" --body "$(body t4 "$valid")"

# Dependabot PRs: the description is third-party content and the title may be long,
# because they are merged with --subject and --body (docs/ci.md).
expect_pass "Dependabot: long title" "$check" --author "dependabot[bot]" --title "$long_title" --body "$(body d1 "$valid")"
expect_pass "Dependabot: description with an HTML comment" "$check" --author "dependabot[bot]" --title "$long_title" --body "$(body d2 "$comment")"
expect_pass "Dependabot: description with an emoji" "$check" --author "dependabot[bot]" --title "$long_title" --body "$(body d3 "$emoji")"
expect_pass "Dependabot: description with AI attribution" "$check" --author "dependabot[bot]" --title "$long_title" --body "$(body d4 "$attribution")"
expect_output_contains "--subject" "Dependabot: output names the merge rule" "$check" --author "dependabot[bot]" --title "$long_title" --body "$(body d5 "$comment")"
expect_fail "Dependabot: title that is not Conventional Commits" "$check" --author "dependabot[bot]" --title "Bump gradle-wrapper from 9.9.0 to 9.9.3" --body "$(body d6 "$valid")"
expect_fail "Dependabot: title with an emoji" "$check" --author "dependabot[bot]" --title "build(deps): bump ${beer}" --body "$(body d7 "$valid")"

# Dependabot is identified by the PR author only.
expect_fail "human author with a Dependabot-like title" "$check" --author maria --title "$long_title" --body "$(body i1 "$valid")"
expect_fail "human author, Dependabot-like title, HTML comment" "$check" --author maria --title "build(deps): bump the server group" --body "$(body i2 "$comment")"
expect_fail "author dependabot without [bot] is not exempt" "$check" --author dependabot --title "$title" --body "$(body i3 "$comment")"
expect_fail "author with dependabot[bot] as a substring is not exempt" "$check" --author "x-dependabot[bot]" --title "$title" --body "$(body i4 "$comment")"

# Usage.
expect_status 2 "usage error without arguments" "$check"
expect_status 2 "usage error without --body" "$check" --author maria --title "$title"
expect_status 2 "unreadable description file" "$check" --author maria --title "$title" --body "$tmp/missing"

finish
