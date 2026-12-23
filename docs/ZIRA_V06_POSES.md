# Zira v0.6 — procedural pose animation

Base: v0.5 Privacy, f2f4368084eec7e62b6e33250b1874e875d289ad. Existing mesh, 65-joint skin, texture, binary vertex/skin data and original idle clip retained. A subtle emissive factor uses the existing artwork. The user's concept images are visual and pose references, not the actual model geometry.

## Poses
Relaxed standing, hands on hips, seated with raised knees, upright kneeling, crouching, open-hand greeting, listening, thinking and conversational speaking. Animation channels include pelvis translation, spine, head, clavicles, arms, hands, thighs, calves, feet and toe joints. All new loops key the same 23 channels. Existing static finger rig remains; facial blend shapes and true lip-sync are not included.

The app's Poses menu selects one pose until Automatic is restored. Exact typed or spoken visual commands (when existing wake-session and unlock rules permit): stand up, hands on hips, sit down, kneel, crouch, pose gesture, pose listen, pose think, pose speak, pose auto. Automatic changes on speaking/listening/thinking states; no audio or device action can be initiated by changing a pose.

Filament blends standing animations via eased cross-fading. Dedicated sampled mesh-grounded stand-to-seat, stand-to-kneel and stand-to-crouch transitions run forward or backward; moving between ground poses returns through standing. The renderer pauses animation time on lock or visibility loss. Procedural pose fitting is not motion capture or full-body collision physics; some limb/texture deformation or foot sliding is possible.

## Reproduce
Run the authored script against the v0.5 GLB:
`python tools/generate_zira_poses.py path/to/v05/zira.glb app/src/main/assets/zira.glb` (numpy and scipy).
The input has the correct original skin bind matrices and accessor arrays. The output preserves the original binary buffer prefix byte-for-byte and appends animation metadata and buffers. Do not overwrite the only copy of the input or rerun against the already-augmented output.

## Verification
Blender imports the actual asset and renders representative poses. CI builds the app and runs parser and pose-selection tests. Filament playback, pose transitions and device UI still require Honor Magic V5 testing.
