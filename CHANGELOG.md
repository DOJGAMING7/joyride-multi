# Changelog

## 0.2.0 (Joyride Multi)

- Choose the AI that drives the phone: ChatGPT Skydive, Claude, Gemini, OpenRouter, OpenAI API, Groq,
  Grok, Mistral, DeepSeek, or any OpenAI-compatible server such as Ollama or LM Studio.
- Browse each provider's live model list, or type any model name. Models without vision work from the
  on-screen text alone.
- Speak with every AI through the phone's own speech services, or type a task instead.
- Install on Android 8.0 or later (previously Android 13), and on x86_64 emulators and Chromebooks.
- API keys are encrypted with Android Keystore and are never logged or backed up.
- Uses its own app ID, so it installs next to the original Joyride.
- Build and publish the APK with GitHub Actions.

## 0.1.27

- Install the same APK on 32-bit and 64-bit ARM phones running Android 13 or later.
- Pens and captions now use Skydive’s desktop color palette. Orange and pink no longer appear blue.

## 0.1.26

- Choose **••• → Mute microphone** while connecting or during a session. Screen sharing and control continue while muted.
- Show “Skydive usage limit reached” when the service reports a usage limit.
- Fix a disconnect that could happen when the video encoder delivered two frames in the same millisecond.

## 0.1.25

- Switch ChatGPT accounts or workspaces from the **•••** menu. Joyride now sends
  the selected workspace ID when starting a Skydive session, if available.

- Show an English Galaxy walkthrough only in the existing help video area after returning
  from Accessibility with the service off. Keep Joy and the app icons on the introduction
  and retry screens. Allow a direct return to Accessibility if no restriction warning appeared.
- Label debug builds **Joyride Dev** and their accessibility service **Joyride Controls (Dev)**.
- Match the Galaxy menu icons, adjacent rows and spacing to Android 13–17 examples.
  Scroll to Installed apps and center the animated highlight on each target.
