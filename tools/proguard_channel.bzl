# SPDX-License-Identifier: GPL-3.0-or-later

"""Generates channel-dependent R8 rules from the workspace status."""

_SCRIPT = r"""#!/usr/bin/env bash
set -euo pipefail
status="$1"
output="$2"

channel=""
while IFS=' ' read -r key value; do
    case "$key" in
        STABLE_NKSU_VERSION_CHANNEL) channel="$value" ;;
    esac
done < "$status"

if [ -z "$channel" ]; then
    echo "workspace status is missing STABLE_NKSU_VERSION_CHANNEL" >&2
    exit 1
fi

if [ "$channel" != "release" ]; then
    printf '%s\n' '-dontobfuscate' '-dontoptimize' > "$output"
else
    : > "$output"
fi
"""

def _channel_proguard_spec_impl(ctx):
    script = ctx.actions.declare_file(ctx.label.name + "_gen.sh")
    ctx.actions.write(
        output = script,
        content = _SCRIPT,
        is_executable = True,
    )

    output = ctx.actions.declare_file(ctx.label.name + ".pro")
    ctx.actions.run(
        executable = script,
        inputs = [ctx.info_file],
        outputs = [output],
        arguments = [
            ctx.info_file.path,
            output.path,
        ],
        mnemonic = "ChannelProguardSpec",
        progress_message = "Generating channel R8 rules for %s" % ctx.label,
    )
    return [DefaultInfo(files = depset([output]))]

channel_proguard_spec = rule(
    implementation = _channel_proguard_spec_impl,
    doc = "Generates R8 rules that disable obfuscation and optimization on non-release channels.",
)
