# NX-01 runtime model bundle

Place the supplied `NX01_BUNDLE.zip` file in this directory. The Android renderer loads it from `nx01/NX01_BUNDLE.zip` at runtime.

The archive must contain:
- `nx01.mesh.gz` (NXQ1 quantized indexed mesh)
- `nx01_albedo.webp`
- `nx01_mrao.webp`
- `nx01_normal.webp`
- `nx01_emissive.webp`

Expected SHA-256 for the current prepared bundle:
`41aeb8593f11c4f9e7873c86b83152684320386a986b83ec94bc622420444a1b`
