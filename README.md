# <img src="docs/icon.svg" width="40" height="40" align="absmiddle" alt=""> Joyride Multi

An AI that uses your Android phone for you. Speak or type a task, and it reads the screen, taps, swipes and types until the task is done.

This is a fork of [fun.inc's Joyride](https://github.com/fundotinc/joyride), which ports OpenAI's Skydive to Android. The fork adds other AIs and older Android versions.

## Choose your AI

| AI | What you need |
| --- | --- |
| ChatGPT Skydive | A ChatGPT Pro account in a supported region. [Eligibility](https://openai.com/index/meet-skydive/) |
| Claude | [Anthropic API key](https://platform.claude.com/settings/keys) |
| Gemini | [Google AI Studio key](https://aistudio.google.com/apikey) |
| OpenRouter | [OpenRouter key](https://openrouter.ai/settings/keys), one key for hundreds of models |
| OpenAI API | [OpenAI key](https://platform.openai.com/api-keys) |
| Groq | [Groq key](https://console.groq.com/keys) |
| Grok | [xAI key](https://console.x.ai) |
| Mistral | [Mistral key](https://console.mistral.ai/api-keys) |
| DeepSeek | [DeepSeek key](https://platform.deepseek.com/api_keys) |
| Local server on your PC | Ollama, LM Studio, llama.cpp or any OpenAI-compatible server. No key needed |
| On this phone | Android 12 or later, a 64-bit ARM phone, and 8 GB RAM for the smaller model |

Model names change often. Tap **Browse models** for the provider's current list, or type a name.

### Local AI on your PC

1. Start the server so other devices can reach it:
   - **Ollama:** set `OLLAMA_HOST=0.0.0.0` and `OLLAMA_CONTEXT_LENGTH=8192`, then restart Ollama. Pull a model that can see pictures.
   - **LM Studio:** open the Developer tab, start the server and turn on **Serve on Local Network**.
2. Put the phone on the same Wi-Fi and allow the server in the PC's firewall.
3. In the app, choose **Local server on your PC**, tap **Find my server on this Wi-Fi**, pick a model, and tap **Test and save**.

The search checks this phone and the addresses on your own Wi-Fi, on ports 11434, 1234 and 8080. It only runs when you tap it. If your server uses another port, type the address.

### Local AI on the phone

Choose **On this phone**, then download a model:

| Model | Download | Phone memory |
| --- | --- | --- |
| Gemma 4 E2B | 2.6 GB | 8 GB |
| Gemma 4 E4B | 3.7 GB | 12 GB |

You can also pick your own `.litertlm` file. The models come from Google's [LiteRT community](https://huggingface.co/litert-community) under the Apache 2.0 license. They work offline, but they are slower and make more mistakes than large online models. Use them for simple tasks.

### Auto-switch when a limit is reached

This is on by default. Turn it off under **Choose your AI**.

1. The app tries every other suitable model of the same AI. Gemini models have separate quotas, so all of them are tried.
2. Then it moves to the next AI you added with **Test and add as backup**, in the order you added them. Local models come last.
3. Limited models rest until the provider says they are ready, and your first choice returns by itself.

Things it will not do:

- It does not move from Claude, OpenAI, Grok, Mistral, DeepSeek or OpenRouter to a more expensive class of the same provider. With Gemini it tries all models, so larger ones can cost more if billing is on for your key.
- It does not use an online AI as a backup for a local one, because your screen would leave your network.
- It does not take a request that one model declined to another model.

### How the API providers differ from Skydive

Skydive streams live video and audio. The API providers work in steps: take a screenshot, ask the model, do one action, look again. Expect a few seconds per step. Each step is one billed request, and a task stops after 60 steps.

Voice uses the speech recognition and text-to-speech already on the phone.

## Requirements

- Android 8.0 or later
- ARM (32-bit or 64-bit) or x86_64

| Android | What changes |
| --- | --- |
| 13 or later | Everything works, including editors that hide their text from accessibility services |
| 11 and 12 | Text goes through the accessibility tree, so a few custom editors can't be typed into. The Quick Settings tile is added by hand |
| 8 to 10 | As above, and Enter must be tapped on the on-screen keyboard |

## How to use

1. Open the foil package.
2. Tap **Use Claude, Gemini or another AI**, pick a provider, paste your API key and tap **Test and save**. Or sign in with ChatGPT.
3. Tap **Enable app access** and turn on **Joyride Multi Controls** in Accessibility settings. If Android blocks it, the app shows how to allow restricted settings.
4. Tap **Start** and speak, or tap **Type a task**.

Tap **Stop** in the app, the notification or the Quick Settings tile to end a session at any time. Locking the phone also ends it. Skydive sessions end after 10 minutes, and API sessions after 30.

## Privacy and safety

- During a session, the provider you chose, and any backup that takes over, receives your request, the text on screen and screenshots. Turn off **Send screenshots** to send text only.
- Joyride stops reading and touching the screen while a password field is selected, a permission prompt is open or the phone is locked. It waits for you to finish.
- The model is told to ask before payments, purchases, deletions and account changes, and to treat on-screen text as information rather than instructions. No model follows rules perfectly, so watch the screen during anything important.
- API keys are encrypted with Android Keystore, stay on the phone and are excluded from backups.
- Plain `http://` is accepted only for addresses on your own network.

## Build

GitHub Actions builds the APK on every push to `main` and publishes it under **Releases**. See [build.yml](.github/workflows/build.yml).

To keep one signature across builds, add two repository secrets: `SIGNING_KEY` (a base64 PKCS#12 file whose key alias is `skydroid`) and `SIGNING_PASSWORD`. Without them each build uses a temporary debug key, and Android requires uninstalling the previous build first.

To build locally, use JDK 21, Android SDK 37, Build Tools 37.0.0 or 36.0.0, and Node 24+:

```sh
./gradlew assembleRelease
./gradlew testDebugUnitTest lintRelease
node --test tests/*.test.mjs
./gradlew connectedDebugAndroidTest  # Set ANDROID_SERIAL first
```

The [device benchmark](docs/benchmark.md) runs locally without an account.

## Code

- `kernel/runtime/skydive`: OpenAI's Skydive protocol
- `kernel/service/.../skydive`: screen, touch and session handling shared by every AI
- `kernel/service/.../agent`: the API providers. `LlmProvider.kt` lists them, `LlmClient.kt` speaks their formats, and `LlmRouter.kt` switches between them, `OnPhoneEngine.kt` runs a model in the app, and `AgentLoop.kt` runs a task
- `app`: setup, home screen, widget and tile

To add a provider with an OpenAI-compatible API, add one entry to `LlmProvider.kt`.

---

[MIT License](LICENSE). Original work by [fun.inc](https://fun.inc/). Not affiliated with OpenAI or any other AI provider.
