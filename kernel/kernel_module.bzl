# SPDX-License-Identifier: GPL-3.0-or-later

"""Bazel wrapper that builds the out-of-tree nksu module through Kbuild."""

def _nksu_kernel_module_impl(ctx):
    ko = ctx.actions.declare_file("nksu.ko")

    args = ctx.actions.args()
    args.add(ctx.info_file.path)
    args.add(ko.path)
    args.add_all([f.path for f in ctx.files.srcs])

    ctx.actions.run_shell(
        inputs = ctx.files.srcs + [ctx.info_file],
        outputs = [ko],
        arguments = [args],
        command = r"""
set -euo pipefail
info="$1"
out="$2"
shift 2

commit="$(awk '$1 == "STABLE_NKSU_GIT_COMMIT" { print $2 }' "$info")"
work="$(mktemp -d "${TMPDIR:-/tmp}/nksu-kbuild.XXXXXX")"
trap 'rm -rf "$work"' EXIT

for f in "$@"; do
    mkdir -p "$work/$(dirname "$f")"
    cp -L "$f" "$work/$f"
done

: "${KDIR:?KDIR must point to a prepared kernel tree}"

export ARCH="${ARCH:-arm64}"
export CROSS_COMPILE="${CROSS_COMPILE:-aarch64-linux-gnu-}"
export LLVM="${LLVM:-1}"
export LLVM_IAS="${LLVM_IAS:-1}"

debug="${NKSU_DEBUG_FLAG:-y}"
# External modules resolve unexported kernel symbols at runtime through
# kernel/lib/symbol, so modpost must warn rather than fail on missing exports.
make_args=(CONFIG_NKSU=m "CONFIG_NKSU_DEBUG=$debug" "KBUILD_MODPOST_WARN=1")
if [ -n "${CC:-}" ]; then
    make_args+=("CC=$CC")
fi
if [ -n "${HOSTCC:-}" ]; then
    make_args+=("HOSTCC=$HOSTCC")
fi
if [ -n "${HOSTCXX:-}" ]; then
    make_args+=("HOSTCXX=$HOSTCXX")
fi
if [ -n "$commit" ]; then
    make_args+=("NKSU_GIT_COMMIT=$commit")
fi

make -C "$work/kernel" "KDIR=$KDIR" "${make_args[@]}"
cp "$work/kernel/nksu.ko" "$out"
""",
        mnemonic = "KernelModule",
        progress_message = "Building nksu.ko with Kbuild for %{label}",
        # KDIR, CC, ccache and the rest of the DDK environment come from
        # --action_env entries in .bazelrc, which only reach the action when the
        # default shell environment is enabled.
        use_default_shell_env = True,
        execution_requirements = {
            "no-sandbox": "1",
        },
    )

    return [DefaultInfo(files = depset([ko]))]

nksu_kernel_module = rule(
    implementation = _nksu_kernel_module_impl,
    doc = "Builds kernel/nksu.ko against the prepared kernel tree in the KDIR environment variable.",
    attrs = {
        "srcs": attr.label_list(
            allow_files = True,
            mandatory = True,
            doc = "Kernel module sources, Kbuild files and the shared UAPI headers.",
        ),
    },
)
