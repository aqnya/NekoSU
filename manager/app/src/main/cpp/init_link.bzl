# SPDX-License-Identifier: GPL-3.0-or-later

"""Helpers for static Android NDK C++ binaries."""

load("@rules_cc//cc:cc_binary.bzl", "cc_binary")

def static_android_binary(name, **kwargs):
    """Builds a fully static Android binary with the NDK sysroot search path.

    rules_android_ndk's clang driver only searches the API-specific sysroot
    directory (for example usr/lib/aarch64-linux-android/31), while NDK ships
    static libc/libm/libdl in its parent directory.
    """
    ndk_root = Label("@androidndk//toolchains/llvm/prebuilt/linux-x86_64/sysroot:BUILD.bazel").workspace_root
    linkopts = list(kwargs.pop("linkopts", []))
    linkopts.append(
        "-L%s/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android" % ndk_root,
    )
    cc_binary(
        name = name,
        linkopts = linkopts,
        **kwargs
    )
