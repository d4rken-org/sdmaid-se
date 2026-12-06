#!/usr/bin/env bash
# Temporary measurement for the switch to the shared setup action (d4rken-org/.github android-setup):
# counts the dependency files a unit test job downloaded and the requests that reached Maven Central.
# Removed before merge.
#
# Usage:
#   dependency-report.sh snapshot
#   dependency-report.sh report <label> <gradle-log>
#
# report never fails the job: it always exits 0 and reports "unavailable" for a metric it cannot compute.

G="${GRADLE_USER_HOME:-$HOME/.gradle}"
FILES_DIR="$G/caches/modules-2/files-2.1"
ROBOLECTRIC_DIR="$HOME/.m2/repository/org/robolectric"
TEMP_DIR="${RUNNER_TEMP:-/tmp}"
DEPS_BEFORE="$TEMP_DIR/deps-before.txt"
ROBOLECTRIC_BEFORE="$TEMP_DIR/robolectric-before.txt"
MIRROR_INIT="$G/init.d/d4rken-org-android-setup-maven-mirror.gradle"

list_files() {
	find "$FILES_DIR" -type f 2>/dev/null | sort
}

list_robolectric_jars() {
	find "$ROBOLECTRIC_DIR" -name '*.jar' 2>/dev/null | sort
}

snapshot() {
	mkdir -p "$FILES_DIR" "$ROBOLECTRIC_DIR"
	list_files >"$DEPS_BEFORE"
	list_robolectric_jars >"$ROBOLECTRIC_BEFORE"
	echo "Snapshot: $(wc -l <"$DEPS_BEFORE") files-2.1 files, $(wc -l <"$ROBOLECTRIC_BEFORE") Robolectric jars"
}

# New lines in the current listing that the baseline lacks, or "unavailable" without a baseline.
count_new() {
	local baseline="$1" lister="$2"
	if [ ! -f "$baseline" ]; then
		echo "unavailable"
		return
	fi
	comm -13 "$baseline" <("$lister") | wc -l | tr -d ' '
}

# Lines of the log matching the pattern, or "unavailable" without a log. grep -c answers 0 and exits 1
# on no match, which is a count, not a failure.
count_log() {
	local pattern="$1" log="$2" n
	if [ ! -f "$log" ]; then
		echo "unavailable"
		return
	fi
	n=$(grep -aEc "$pattern" "$log" 2>/dev/null) || true
	echo "${n:-unavailable}"
}

report() {
	local label="$1" log="$2"
	local new_files central_downloads central_misses mirror_downloads failed_status codes new_jars mirror_init
	local robolectric_repo

	new_files=$(count_new "$DEPS_BEFORE" list_files)
	central_downloads=$(count_log '^Downloading https://(repo\.maven\.apache\.org|repo1\.maven\.org)/' "$log")
	central_misses=$(count_log 'Resource missing\. \[HTTP [A-Z]+: https://(repo\.maven\.apache\.org|repo1\.maven\.org)/' "$log")
	mirror_downloads=$(count_log '^Downloading https://maven-central\.storage-download\.googleapis\.com/' "$log")
	failed_status=$(count_log 'Received status code [0-9]+' "$log")
	if [ -f "$log" ]; then
		codes=$(grep -aEo 'Received status code [0-9]+' "$log" 2>/dev/null | awk '{print $4}' | sort -un | paste -sd, -)
		codes="${codes:-none}"
	else
		codes="unavailable"
	fi
	new_jars=$(count_new "$ROBOLECTRIC_BEFORE" list_robolectric_jars)
	if [ -f "$MIRROR_INIT" ]; then
		mirror_init="installed"
		# The init script hands Robolectric the mirror URL without its trailing slash.
		robolectric_repo=$(sed -n "s/^def mirrorUrl = '\(.*\)'$/\1/p" "$MIRROR_INIT" 2>/dev/null | head -n 1 | sed 's:/*$::')
		robolectric_repo="${robolectric_repo:-unavailable}"
	else
		mirror_init="absent"
		robolectric_repo="https://repo1.maven.org/maven2 (Robolectric default)"
	fi

	echo "::notice title=Dependency downloads (${label})::new files-2.1 files: ${new_files}; Gradle downloads from Central: ${central_downloads}; Gradle misses on Central: ${central_misses}; downloads from the mirror: ${mirror_downloads}; failed HTTP status lines: ${failed_status} (codes: ${codes}); new Robolectric jars: ${new_jars}; mirror init script: ${mirror_init}; Robolectric repository: ${robolectric_repo} (its requests are not in the Gradle counts)"

	if [ -n "${GITHUB_STEP_SUMMARY:-}" ]; then
		{
			echo "### Dependency downloads (${label})"
			echo
			echo "| Metric | Value |"
			echo "| --- | --- |"
			echo "| New files-2.1 files | ${new_files} |"
			echo "| Gradle downloads from Central | ${central_downloads} |"
			echo "| Gradle misses on Central | ${central_misses} |"
			echo "| Downloads from the mirror | ${mirror_downloads} |"
			echo "| Failed HTTP status lines | ${failed_status} (codes: ${codes}) |"
			echo "| New Robolectric jars | ${new_jars} |"
			echo "| Mirror init script | ${mirror_init} |"
			echo "| Robolectric repository | ${robolectric_repo} |"
			echo
			echo "The Gradle request counts exclude Robolectric's own downloads."
			echo
		} 2>/dev/null >>"$GITHUB_STEP_SUMMARY" || true
	fi
}

case "${1:-}" in
snapshot)
	snapshot
	;;
report)
	report "${2:-unlabeled}" "${3:-}"
	exit 0
	;;
*)
	echo "Usage: $0 snapshot | report <label> <gradle-log>" >&2
	exit 2
	;;
esac
