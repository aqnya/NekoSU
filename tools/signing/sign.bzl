# SPDX-License-Identifier: GPL-3.0-or-later

"""Sign NekoSU native payloads by appending the RSA-4096 SHA-256 signature."""

def _nksu_signed_binary_impl(ctx):
    src = ctx.file.src
    key_files = ctx.files.signing_key
    if len(key_files) > 1:
        fail("expected at most one signing key, got %d" % len(key_files))
    key = key_files[0] if key_files else None

    src_path = src.path
    if ctx.attr.src_subpath:
        src_path += "/" + ctx.attr.src_subpath

    out_name = ctx.attr.output_name or ctx.label.name
    out = ctx.actions.declare_file(out_name)
    args = ctx.actions.args()
    args.add(src_path)
    args.add(out.path)
    args.add(key.path if key else "-")

    ctx.actions.run_shell(
        inputs = [src] + key_files,
        outputs = [out],
        arguments = [args],
        command = r"""
set -euo pipefail
src="$1"
out="$2"
key="$3"
cp "$src" "$out"
chmod 755 "$out"
if [ "$key" != "-" ] && [ -n "${SIGNING_PASSWORD:-}" ]; then
  sig="$(mktemp "${TMPDIR:-/tmp}/nksu.sig.XXXXXX")"
  trap 'rm -f "$sig"' EXIT
  openssl dgst -sha256 -sign "$key" \
    -passin env:SIGNING_PASSWORD -out "$sig" "$out"
  size="$(stat -c%s "$sig")"
  if [ "$size" -ne 512 ]; then
    echo "expected a 512-byte RSA-4096 signature, got $size; check SIGNING_KEY" >&2
    exit 1
  fi
  cat "$sig" >> "$out"
  echo "signed $(basename "$out")"
else
  echo "warning: signing material missing; $out stays unsigned" >&2
fi
""",
        mnemonic = "SignBinary",
        progress_message = "Signing " + out_name,
        use_default_shell_env = True,
        execution_requirements = {
            "no-sandbox": "1",
        },
    )

    return [DefaultInfo(files = depset([out]))]

nksu_signed_binary = rule(
    implementation = _nksu_signed_binary_impl,
    doc = "Copies a native payload and appends its RSA-4096 SHA-256 signature when signing material is available.",
    attrs = {
        "src": attr.label(
            allow_single_file = True,
            mandatory = True,
            doc = "Built binary (or a tree artifact containing src_subpath) to sign.",
        ),
        "src_subpath": attr.string(
            doc = "Path of the binary inside a tree-artifact src; leave empty for a single file.",
        ),
        "output_name": attr.string(
            doc = "Output file name; defaults to the target name.",
        ),
        "signing_key": attr.label(
            allow_files = True,
            mandatory = True,
            doc = "Filegroup holding signing_key.pem, or empty when signing is unavailable.",
        ),
    },
)
