# Zira Emotions v1.0

Adds a controllable expression layer to the existing Zira Unity character controller.

## Included emotions
- neutral
- happy
- curious
- concerned
- sad
- surprised
- confident
- playful
- empathetic
- focused

## Unity setup
1. Replace the earlier `ZiraController.cs` with this version, or add this script to the rigged Zira character root.
2. Assign the face `SkinnedMeshRenderer`, body `Animator`, chest bone, head bone and optional voice `AudioSource` in the Inspector.
3. Inspect the imported model's blendshape list and assign the correct indices for blink, smile, brow raise, mouth open, brow furrow, frown, eye squint and cheek raise. Optional indices can remain `-1` if the model does not have those blendshapes.
4. Keep the Animator parameters `IsListening`, `IsThinking`, `IsSpeaking`, and `IsAttending` if the existing animator controller uses them.
5. Test each emotion in Play Mode before wiring Android calls.

## Calls from Android / Unity bridge
```java
UnityPlayer.UnitySendMessage("ZiraController", "SetEmotion", "happy");
UnityPlayer.UnitySendMessage("ZiraController", "SetEmotion", "curious");
UnityPlayer.UnitySendMessage("ZiraController", "SetEmotionIntensity", "playful:0.85");
UnityPlayer.UnitySendMessage("ZiraController", "SetState", "listening");
```

## Important limitations
- This is a Unity C# controller source package, not an APK or a complete Unity project.
- The expression weights are starter values. Blendshape indices and direction vary by model, so they must be mapped to the exported Tripo rig.
- If the model has no facial blendshapes, expressions cannot visibly deform the face until suitable blendshapes or a compatible facial rig are added.
- Emotion labels are explicit inputs. This package does not infer emotion from conversation text; the Zira Core / Android layer must choose and send the emotion.
- Mouth movement remains approximate amplitude-based movement, not phoneme-accurate lip sync.
- Not compiled or run in Unity in this environment because the actual Unity project and final exported rig are not available.
