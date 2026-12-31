# Aurora Visualiser handoff

**Session date:** 31 December 2026  
**Repository:** `gamerinpink-code/AndroidAuroraOpenGL`  
**Branch:** `stardust-visual-upgrade`  
**Pull request:** [#3](https://github.com/gamerinpink-code/AndroidAuroraOpenGL/pull/3), draft/open/not merged.

## Current tested state

Aurora is an Android OpenGL ES 3.0 audio visualiser. Stardust Warp has five ships: Voyager (NCC-74656), original Enterprise (NCC-1701), Enterprise-D (NCC-1701-D), Discovery (NCC-1031), and Enterprise NX-01 (NX-01).

The user tested `bedtime.apk` on a Samsung Android phone:
- Discovery's two ring assemblies rotate correctly.
- Touch controls work.
- The side-profile/blueprint display is punctuation/ASCII art, not a proper silhouette.
- The ship identity text does not appear to fade away as intended.

## Confirmed code and build

Latest branch head inspected: `3833be11d2c3ba63f6fada93a502486e0f5b39a3`.

Prior successful push workflow run: `52876980692`. Artifact: `Aurora-Stardust-debug-APK`, ID `18293736810`. Its APK was extracted as `bedtime.apk` and tested by the user. **That APK does not contain the new Discovery GLB integration.**

Relevant commits:
- `b444ad34e68e8297f3cbfc9b70a0598ad874e053`: procedural Discovery ring pivot and independent rotation speeds.
- `3833be11d2c3ba63f6fada93a502486e0f5b39a3`: fleet identity overlay, touch/ship cycling, shuffle bag, visual refinements.

## Gemini Discovery asset

Archive: `lets-fly-ncc1031.zip`. It contains `lets-fly/discovery.glb`, OBJ/MTL/STL exports, preview, generator script, README, and six PBR texture maps.

The README documents:
- Self-contained binary glTF 2.0 with embedded 2048×2048 PBR textures.
- 19 named nodes/sub-meshes, 11 materials, 20,174 vertices and 19,736 triangles.
- Forward +Z, up +Y, port +X, starboard -X.
- Independent outer and inner saucer ring pivots at `(0, 14, 217.25)` metres, rotating around local Y.
- Named parts include `Saucer_Ring_Outer`, `Saucer_Ring_Inner`, `Saucer_Core`, `Nacelles_Hull`, `Nacelles_Grilles`, `Bussard_Collectors`, `Deflector_Dish`, `Pylons`, `Spore_Ring_Channels`, and navigation lights.

**Critical status:** the asset has been inspected but is not integrated into Aurora's Android renderer. The tested APK still uses the procedural Discovery mesh. Do not claim otherwise until implementation and device testing confirm it.

## Existing architecture

- `AuroraGLRenderer.kt`: Stardust Warp renderer; procedural fleet through `StarshipMesh`, imported NX-01 through `Nx01Model`.
- `Nx01Model.kt`: useful reference for an imported-model GLES 3.0 pipeline using a packed mesh bundle and PBR textures.
- `StarshipMesh.kt`: five ship specs and procedural hull/trail/beacon meshes.
- `MainActivity.kt`: fleet identity and touch controls. `updateFleetIdentity()` currently inserts ASCII-style text art. `changeFleetShip()` uses a delayed identity update (1050 ms), which is timing-sensitive.
- `app/build.gradle.kts`: Java/Kotlin 17, compile SDK 35, min SDK 26, target SDK 35.

## Remaining work

1. Convert `discovery.glb` into an Android-friendly packed asset or add a robust glTF loader. Preserve mesh attributes, indices, materials, textures, and node hierarchy/transforms.
2. Integrate the model into GLES. Keep outer and inner saucer rings as separate independently animated nodes using their documented local pivots. Do not apply the old procedural ring transform to the imported model.
3. Verify scale, orientation, normals, material/texture colour space, emissive lights, and camera framing on Android hardware.
4. Replace punctuation art with a genuine side-profile silhouette, preferably derived from the model or drawn as a proper vector path.
5. Implement a real idle fade for identity and silhouette, reset on ship change, while keeping touch controls usable.
6. Replace the 1050 ms delayed identity lookup with a renderer-to-UI callback fired when the ship swap actually commits.
7. Run the Android debug build, inspect the GitHub Actions result, download the artifact from that successful run, extract the APK, and name it `disco.apk`.
8. Install and test `disco.apk` on the user's phone. CI success proves compilation, not correct visual rendering or device behaviour.

## Next test target

The requested APK name is **`disco.apk`**. Only provide it as the completed Discovery integration build after the GLB is genuinely wired into the renderer and the artifact is fetched and extracted from a successful run. `bedtime.apk` is not a substitute.

## Resume notes

The user is a beginner with Android/GitHub and prefers one clear step at a time for phone-side actions. Avoid unnecessary uploads and repeated screenshots. Preserve working touch controls and music playback during ship changes. Do not merge PR #3 without explicit instruction.
