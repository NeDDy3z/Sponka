# ProCraft painting core

Vendored, unchanged, from https://github.com/artcraft-android/procraft

- Version: v0.0.9-beta
- Commit: 00cab1f7d02f193ec36780febdf0f990c05737cb (2026-12-14)
- Crates: `crates/engine` (procraft-engine), `crates/gpu` (procraft-gpu)
- License: MIT OR Apache-2.0 (see LICENSE-MIT, LICENSE-APACHE, NOTICE)

To update, check out the new commit in a procraft clone and run from this folder:

    rm -rf crates && mkdir crates && cp -R <procraft>/crates/engine <procraft>/crates/gpu crates/

Then bump the version and commit above, and the ProCraft version in `ui/AboutPane.kt`, `PaintCodec.ENGINE` and the README.
