#!/bin/sh
# Check commit messages against the project's Linux kernel style.
# Usage: check-commit-message.sh <message-file>
#        check-commit-message.sh --range <git-range>
set -u

max=72

# $1: name shown in errors
# $2: "draft" also accepts the subjects Git writes for merges and fixups,
#     which must not remain as ordinary commits in a finished history.
check() {
	# With LC_ALL=C every awk counts bytes, so width() can count characters
	# the same way everywhere.
	LC_ALL=C awk -v max="$max" -v label="$1" -v draft="$2" '
		function fail(text) { print label ": " text; bad = 1 }
		function width(text) {
			gsub(/[\200-\277]/, "", text) # UTF-8 continuation bytes
			return length(text)
		}
		# A long word, such as a URL, cannot be wrapped.
		function wrappable(i) {
			for (i = 1; i <= NF; i++) if (width($i) > max) return 0
			return 1
		}
		/^# -+ >8 -+/ { exit }
		/^#/ { next }
		!started && /^[ \t]*$/ { next }
		{ sub(/\r$/, ""); n++; started = 1 }
		n == 1 {
			if ($0 ~ /^(Revert|Reapply) "/) exit
			if (draft && $0 ~ /^(fixup|squash|amend)! /) exit
			if (draft && $0 ~ /^Merge (branch|branches|remote-tracking branch|pull request|tag|commit) /) exit
			if (width($0) > max)
				fail("subject has " width($0) " characters, the limit is " max)
			if ($0 !~ /^[a-z0-9][a-z0-9_.\/-]*(: [a-z0-9][a-z0-9_.\/-]*)*: [A-Z]/)
				fail("subject must look like \"component: Summary\"")
			if ($0 ~ /^(feat|fix|chore|refactor|perf|style)(\(.*\))?!?: /)
				fail("use a component name, not a type such as feat or chore")
			if ($0 ~ /\.$/) fail("subject must not end with a period")
		}
		n == 2 && $0 != "" { fail("leave line 2 empty") }
		n > 2 && width($0) > max && wrappable() &&
		$0 !~ /^(Fixes|Closes|Link|Reported-by|Reviewed-by|Tested-by|Signed-off-by): / {
			fail("body line " n " has " width($0) " characters, the limit is " max)
		}
		END {
			if (!started) fail("message is empty")
			exit bad
		}
	'
}

if [ "${1:-}" = "--range" ] && [ $# -eq 2 ]; then
	commits=$(git rev-list --no-merges "$2") || exit 2
	status=0
	for commit in $commits; do
		git show -s --format=%B "$commit" |
			check "$(git rev-parse --short "$commit")" "" || status=1
	done
	exit $status
elif [ $# -eq 1 ] && [ -f "$1" ]; then
	check "commit message" draft <"$1"
else
	echo "usage: $0 <message-file> | --range <git-range>" >&2
	exit 2
fi
