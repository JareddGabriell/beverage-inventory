#!/usr/bin/env bash
# Tests for commit-subject.sh.
here=$(cd "$(dirname "$0")" && pwd)
# shellcheck source=../lib/testlib.sh
source "$here/../lib/testlib.sh"
check="$here/commit-subject.sh"

# Accepted subjects.
expect_pass "plain type" "$check" --subject "docs: add testing guide"
expect_pass "type with scope" "$check" --subject "feat(sync): add push endpoint"
expect_pass "breaking change marker" "$check" --subject "refactor(server)!: rename sync cursor field"
expect_pass "hyphenated scope" "$check" --subject "fix(core-domain): round order quantity up"
all_types_pass() {
    local t
    for t in feat fix docs style refactor perf test build ci chore revert; do
        "$check" --subject "$t: do something" || return 1
    done
}
expect_pass "every allowed type" all_types_pass
expect_pass "exactly 72 characters" "$check" --subject "feat: $(printf 'a%.0s' $(seq 66))"
expect_pass "non-ASCII counted as characters" "$check" --subject "fix(android): show \"Contagem concluída\" in toast"

# Rejected subjects.
expect_fail "73 characters" "$check" --subject "feat: $(printf 'a%.0s' $(seq 67))"
expect_fail "unknown type" "$check" --subject "feature: add login"
expect_fail "missing type" "$check" --subject "add login screen"
expect_fail "uppercase type" "$check" --subject "Feat: add login"
expect_fail "missing space after colon" "$check" --subject "feat:add login"
expect_fail "empty description" "$check" --subject "feat: "
expect_fail "trailing period" "$check" --subject "feat: add login."
expect_fail "trailing whitespace" "$check" --subject "feat: add login "
expect_fail "uppercase scope" "$check" --subject "feat(Sync): add push"
expect_fail "empty scope" "$check" --subject "feat(): add push"
expect_fail "git default revert subject" "$check" --subject 'Revert "feat: add login"'
expect_fail "fixup subject" "$check" --subject "fixup! feat: add login"

# Squash suffix: GitHub appends " (#N)" to the PR title in a squash merge.
# The merge adds it, not the author, so a final " (#N)" is left out of the
# length limit; the format is still checked on the whole subject.
a66=$(printf 'a%.0s' $(seq 66))
expect_pass "72 characters plus the squash suffix" "$check" --subject "feat: ${a66} (#21)"
expect_pass "the subject that failed on main for #21" "$check" --subject "fix(server): set Hibernate schema management to none in every profile (#21)"
expect_fail "73 characters plus the squash suffix" "$check" --subject "feat: ${a66}a (#24)"
expect_output_contains "73 characters" "the length reported leaves the suffix out" "$check" --subject "feat: ${a66}a (#24)"
expect_fail "suffix not at the end still counts" "$check" --subject "feat: ${a66} (#21) x"
expect_fail "suffix without a number still counts" "$check" --subject "feat: ${a66} (#ab)"
expect_fail "format is checked on the whole subject" "$check" --subject "feature: add login (#21)"

# --format-only: the format rules without the length limit (Dependabot PR titles).
expect_pass "--format-only accepts a valid subject over 72 characters" "$check" --format-only "build(deps): bump gradle-wrapper from 9.9.0 to 9.9.3 in /server in the server group"
expect_fail "--format-only still rejects an unknown type" "$check" --format-only "Bump gradle-wrapper from 9.9.0 to 9.9.3"
expect_fail "--format-only still rejects a trailing period" "$check" --format-only "build(deps): bump the android group."
expect_status 2 "usage error without arguments" "$check"

# --file mode: subject is the first non-comment line.
tmp=$(mktemp -d)
trap 'rm -rf "$tmp" "${repo:-}"' EXIT
printf '# comment from git\nfeat(server): add ping endpoint\n\nBody line.\n' > "$tmp/good"
printf 'Added the ping endpoint\n\nBody.\n' > "$tmp/bad"
expect_pass "--file accepts a valid message" "$check" --file "$tmp/good"
expect_fail "--file rejects an invalid message" "$check" --file "$tmp/bad"

# --range mode.
repo=$(make_repo)
commit_with_message "$repo" "chore: initial commit"
base=$(git -C "$repo" rev-parse HEAD)
commit_with_message "$repo" "feat(sync): add outbox table"
commit_with_message "$repo" "fix(sync): retry on timeout"
expect_pass "--range with valid subjects" in_dir "$repo" "$check" --range "$base..HEAD"
commit_with_message "$repo" "WIP stuff"
expect_fail "--range with one invalid subject" in_dir "$repo" "$check" --range "$base..HEAD"
expect_output_contains "WIP stuff" "--range names the bad subject" in_dir "$repo" "$check" --range "$base..HEAD"
expect_status 2 "--range with an invalid range" in_dir "$repo" "$check" --range "nope..HEAD"
squash_base=$(git -C "$repo" rev-parse HEAD)
commit_with_message "$repo" "chore(android): set up the Android test architecture and core:domain (#24)"
expect_pass "--range accepts a squash commit within the limit without its suffix" in_dir "$repo" "$check" --range "$squash_base..HEAD"

finish
