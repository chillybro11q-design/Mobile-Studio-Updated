# Changes in this revision

**Not compiled or run.** The sandbox had no Android SDK/javac, so everything below is untested.
Build it (`./gradlew assembleDebug`) and send me the first error list.

## New
- **Animation Editor** (View > Windows > Animation): timeline with draggable keyframes, per-part
  X/Y/Z pose sliders (auto-key), per-key easing, loop/length, Left/Right mirror, R6/R15 rigs,
  2D side-view preview, Import from / Export to a `KeyframeSequence` in the Explorer.
  Files: `engine/AnimEditorModel.java`, `ui/AnimationEditorPanel.java`, `AnimClip.getKeys()`.
- **AI Assistant** (View > Windows > AI Assistant): chat + "Insert script" buttons, and an
  *Animation maker* mode whose JSON reply loads straight into the Animation Editor.
  Provider chosen in Settings: Claude (Anthropic) or any OpenAI-compatible URL (OpenAI, OpenRouter,
  Groq, local Ollama). Key is stored in app-private SharedPreferences.
  Files: `core/AiConfig.java`, `net/AiClient.java`, `ui/AiAssistantPanel.java`.
  (`AiClient` uses its own connection because `net/Http` strips `x-api-key` for non-Roblox hosts.)
- Panels registered in `MainActivity` (hidden by default, wrapped in try/catch so a failure can't block startup).

## Fixed
- **Swallowed exceptions (30 sites in 9 files):** the decompiler dropped the `throw` at the end of try/finally handlers, so errors in PlaySession, SceneRenderer, ViewportView, GuiOverlay, AvatarUi, ScriptEditor, ToolboxPanel, LuaRuntime and SolidModeling vanished silently. They now rethrow. `PlaySession.stepBodies` also resets its `writing` flag on failure (it could stay stuck on). Side effect: bugs that were hidden may now show up as crashes in the Crash Detector, which is what you want for finding them.
- `gradle-wrapper.properties` pointed at a Tencent mirror; now uses services.gradle.org.

## Known / not fixed
- The 35 hand-reconstructed methods from RECOVERY_NOTES.md are unverified against the original APK.
- `Enums.typeForProp` was rebuilt from guesses and ignores its `cls` argument.
- `gradle.properties` still has the Termux `aapt2FromMavenOverride` line (CI strips it; remove it for desktop builds).
- Animation preview is 2D only; exported sequences have no upload step (AnimationId needs Roblox upload).
