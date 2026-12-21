# SPDX-License-Identifier: GPL-3.0-or-later

"""Helpers for static Android NDK C++ binaries."""

load("@rules_cc//cc:cc_binary.bzl", "cc_binary")

def static_android_binary(name, **kwargs):
    """Builds a fully static Android binary with the NDK sysroot search path.

    rules_android_ndk's clang driver only searches the API-specific sysroot
    directory (for example usr/lib/aarch64-linux-android/31), while NDK ships
    the static libc/libm/libdl archives in its parent directory.  That parent
    directory is not part of the toolchain's linker inputs, so stage the
    sysroot explicitly or Bazel's sandbox hides the archives from the linker.
    """
    ndk_root = Label("@androidndk//toolchains/llvm/prebuilt/linux-x86_64/sysroot:all_files").workspace_root
    linkopts = list(kwargs.pop("linkopts", []))
    linkopts.append(
        "-L%s/toolchains/llvm/prebuilt/linux-x86_64/sysroot/usr/lib/aarch64-linux-android" % ndk_root,
    )
    additional_linker_inputs = list(kwargs.pop("additional_linker_inputs", []))
    additional_linker_inputs.append(
        "@androidndk//toolchains/llvm/prebuilt/linux-x86_64/sysroot:all_files",
    )
    cc_binary(
        name = name,
        additional_linker_inputs = additional_linker_inputs,
        linkopts = linkopts,
        **kwargs
    )
