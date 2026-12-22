#!/usr/bin/env bash
# SPDX-License-Identifier: GPL-3.0-or-later
#
# Stable workspace status consumed by tools/version_manifest.bzl.
# Mirrors the version/applicationId rules of the former Gradle build:
#   VERSION_CHANNEL=canary|beta|release  (default: canary)
#   VERSION_NAME=<override>              (optional, e.g. a release tag)
#   MANAGER_ID=<applicationId>           (default: me.aqnya.nekosu)
set -euo pipefail

repo_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$repo_root"

version_channel="$(printf '%s' "${VERSION_CHANNEL:-canary}" | tr '[:upper:]' '[:lower:]')"
case "$version_channel" in
canary) version_channel_code=0 ;;
beta) version_channel_code=1 ;;
release) version_channel_code=2 ;;
*)
	echo "unknown VERSION_CHANNEL: $version_channel (expected canary, beta or release)" >&2
	exit 1
	;;
esac

base_version="$(sed -n 's/^#define[[:space:]]\+NKSU_VERSION[[:space:]]\+"\([^"]*\)".*/\1/p' uapi/version.h | head -n1)"
if [ -z "$base_version" ]; then
	echo "failed to read NKSU_VERSION from uapi/version.h" >&2
	exit 1
fi

commit_count="$(git rev-list --count HEAD)"
commit_hash="$(git rev-parse --short=12 HEAD)"

version_name_override="${VERSION_NAME:-${VERSION_NAME_OVERRIDE:-}}"
if [ -n "$version_name_override" ]; then
	version_name="$version_name_override"
else
	case "$version_channel" in
	canary) version_name="$base_version-canary.$commit_count+$commit_hash" ;;
	beta) version_name="$base_version-beta.$commit_count+$commit_hash" ;;
	release) version_name="$base_version" ;;
	esac
fi

version_code=$((commit_count * 10 + version_channel_code))
manager_id="${MANAGER_ID:-me.aqnya.nekosu}"

printf 'STABLE_NKSU_VERSION_CHANNEL %s\n' "$version_channel"
printf 'STABLE_NKSU_APPLICATION_ID %s\n' "$manager_id"
printf 'STABLE_NKSU_VERSION_NAME %s\n' "$version_name"
printf 'STABLE_NKSU_VERSION_CODE %s\n' "$version_code"
printf 'STABLE_NKSU_GIT_COMMIT_COUNT %s\n' "$commit_count"
printf 'STABLE_NKSU_GIT_DESCRIBE %s\n' "$(git describe --tags --always 2>/dev/null | sed 's/^v//' || echo unknown)"
printf 'STABLE_NKSU_GIT_COMMIT %s\n' "$commit_hash"
