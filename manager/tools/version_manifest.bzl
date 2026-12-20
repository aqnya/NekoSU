# SPDX-License-Identifier: GPL-3.0-or-later

"""Generates Android manifests stamped with the workspace status values."""

_MANIFEST_SCRIPT = r"""#!/usr/bin/env bash
set -euo pipefail
template="$1"
status="$2"
output="$3"

application_id=""
version_name=""
version_code=""
while IFS=' ' read -r key value; do
    case "$key" in
        STABLE_NKSU_APPLICATION_ID) application_id="$value" ;;
        STABLE_NKSU_VERSION_NAME) version_name="$value" ;;
        STABLE_NKSU_VERSION_CODE) version_code="$value" ;;
    esac
done < "$status"

for name in application_id version_name version_code; do
    if [ -z "${!name}" ]; then
        echo "workspace status is missing $name" >&2
        exit 1
    fi
done

sed \
    -e "s/{{APPLICATION_ID}}/$application_id/g" \
    -e "s/{{VERSION_NAME}}/$version_name/g" \
    -e "s/{{VERSION_CODE}}/$version_code/g" \
    "$template" > "$output"
"""

def _version_manifest_impl(ctx):
    script = ctx.actions.declare_file(ctx.label.name + "_manifest.sh")
    ctx.actions.write(
        output = script,
        content = _MANIFEST_SCRIPT,
        is_executable = True,
    )

    output = ctx.actions.declare_file(ctx.label.name + "/AndroidManifest.xml")
    ctx.actions.run(
        executable = script,
        inputs = [
            ctx.file.template,
            ctx.info_file,
        ],
        outputs = [output],
        arguments = [
            ctx.file.template.path,
            ctx.info_file.path,
            output.path,
        ],
        mnemonic = "VersionManifest",
        progress_message = "Generating AndroidManifest for %s" % ctx.label,
        use_default_shell_env = True,
    )
    return [DefaultInfo(files = depset([output]))]

version_manifest = rule(
    implementation = _version_manifest_impl,
    doc = "Expands the version and applicationId placeholders in an Android manifest.",
    attrs = {
        "template": attr.label(
            allow_single_file = [".xml"],
            mandatory = True,
            doc = "Manifest template containing {{APPLICATION_ID}}, {{VERSION_CODE}} and {{VERSION_NAME}}.",
        ),
    },
)
