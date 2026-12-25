# Ultron

Ultron is a voice and text assistant for Android. It reads your phone screen, asks an AI model what to do next, and acts on your commands.

You type or speak a command. Ultron reads the visible screen elements and sends them to the AI provider you choose. The AI replies with one action. Ultron runs that action, reads the screen again, and repeats. Each step appears in the Steps list.

No API keys are in this repository. Add your own key in the app.

## Download the APK

1. Open the [latest release](https://github.com/n2nalex12-droid/ultrona/releases/latest).
2. Download `app-debug.apk` from the Assets section.
3. Open the file on your phone and allow installs from unknown sources when Android asks.

This is a debug build, signed with the Android debug key. Use it for testing only. Do not upload it to the Play Store.

## Open the project and build it

You need:

- Android Studio (Ladybug or newer is fine) with Android SDK Platform 35 and Build-Tools 35.0.0.
- JDK 17.
- An Android device or emulator with Android 8.0 (API 26) or newer.

Steps in Android Studio:

1. Open Android Studio.
2. Choose **File > Open** and select the project root folder (the folder with `settings.gradle.kts`).
3. Wait for Gradle sync to finish. The project uses Gradle 8.9 and the wrapper downloads it if needed.
4. Connect a device with USB debugging on, or start an emulator.
5. Press **Run**.

Or build from a terminal in the project root:

```bash
# Linux or macOS
./gradlew assembleDebug

# Windows
gradlew.bat assembleDebug
```

The debug APK is written to:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Install it on a connected device:

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

If you install the APK by sideloading on Android 13 or newer and Android blocks the accessibility toggle, open **Settings > Apps > Ultron > three-dot menu > Allow restricted settings**, then try again.

## Setup

### 1. Pick a provider, add the key, choose the model

1. Open Ultron and tap the gear icon at the top right. The **Settings** screen opens.
2. Tap the **Provider** box and pick one of the **36 providers**. The list has a search field and a check mark on the current provider. Picking a provider saves it with that provider's default model and base URL.
3. Paste your API key into the key field and tap **Save**. The input is masked. When the save works, **Key saved** appears. The key is stored encrypted on this device and the input field is cleared. It is never logged.
4. Check the **Model** field. It starts with the provider default. Type another model name if you want, then tap **Save model**.
5. Leave **Base URL override** empty to use the provider default, or enter your own URL and tap **Save URL**. A few providers need a change to the default URL:
   - **Azure OpenAI**: replace `YOUR-RESOURCE` and `YOUR-DEPLOYMENT` in the URL. The deployment name in the URL is used for requests.
   - **Google Vertex AI**: replace `YOUR_PROJECT` in the URL. The key field takes a short-lived OAuth access token (about one hour), for example from `gcloud auth print-access-token`.
   - **Cloudflare Workers AI**: replace `YOUR_ACCOUNT_ID` in the URL.
   - **Amazon Bedrock**: paste `ACCESS_KEY_ID:SECRET_ACCESS_KEY` in the key field. Add `:SESSION_TOKEN` at the end if you use temporary credentials. The region comes from the URL (default `us-east-1`).
   - **Ollama** and **LM Studio**: no API key is needed. `10.0.2.2` reaches your computer from the Android emulator. On a real phone, replace it with your computer's LAN IP, for example `http://192.168.1.20:11434/v1`.

The 36 providers are: OpenAI, Anthropic, Google Gemini, Groq, Mistral AI, DeepSeek, xAI, OpenRouter, Together AI, Fireworks, Perplexity, Cohere, Cerebras, SambaNova, Nebius, Hyperbolic, DeepInfra, Novita AI, Replicate, Hugging Face, Ollama (local), LM Studio (local), Azure OpenAI, Amazon Bedrock, Google Vertex AI, AI21 Labs, Writer, Upstage, Zhipu (GLM), Moonshot (Kimi), Qwen (DashScope), MiniMax, Alibaba Cloud Model Studio, NVIDIA NIM, GitHub Models, and Cloudflare Workers AI.

### Test the connection

This build has no separate **Test connection** button yet. To check your key, model, and URL, go back to the command screen and run a harmless command such as:

```text
Reply with the word ready
```

If the key or URL is wrong, the state card shows a **Failed** message with the error. Fix the value in Settings and run the command again.

### 2. Turn on the accessibility service

1. On the command screen, tap **Turn on** in the **Accessibility is off** banner. This opens Android's accessibility settings. You can also open **Settings > Accessibility** yourself.
2. Open **Downloaded apps** (or **Installed services**) and tap **Ultron screen control**.
3. Turn the service on and accept the Android warning.
4. Go back to Ultron. The banner goes away when the service is connected.

Ultron needs the accessibility service to read the screen, tap, long-press, type, scroll, and press Back or Home. Without it, Ultron can only open apps and URLs, reply, and finish.

## How to use Ultron

1. Type a command in the command field, or tap the mic and speak. Speech uses your phone's system speech recognition; the recognized text is placed in the command field.
2. Tap the round **Run** button.
3. Ultron reads the screen, asks your AI provider for the next action, and runs it. Each step appears in the list, for example `Step 1: tap #3 -> Tapped element 3`.
4. If the AI asks for confirmation, a dialog shows the reason. Tap **Yes** to continue from the saved step history, or **No** to cancel.
5. Tap **Stop** while Ultron is thinking or acting to cancel the run.
6. The state card shows **Ready**, **Thinking**, **Acting**, **Confirm**, the reply, **Finished**, or **Failed**.

The loop stops on a reply, a finished task, a confirmation request, a failure, or after 15 steps.

### Action format

The AI must reply with one JSON object and nothing else:

```json
{"action":"...", "target": 0, "text":"...", "x":0, "y":0, "appName":"...", "url":"...", "reason":"..."}
```

`target` is the element index from the screen list. Allowed actions: `tap`, `long_press`, `type_text`, `scroll`, `swipe`, `back`, `home`, `open_app`, `open_url`, `read_screen`, `wait`, `reply`, `confirm_needed`, `done`.

## Risks and limits

- **Needs the accessibility service.** Screen actions return "Accessibility service is off" when it is not running. Opening apps and URLs, replying, and finishing still work.
- **May not read every app.** Games, secure windows (banking and password apps), some WebViews, and canvas-drawn screens show few or no elements. An action can fail or touch the wrong element. Watch the screen while Ultron works.
- **Confirm before sending or paying.** The system prompt tells the AI to use `confirm_needed` before it spends money, sends a message, deletes data, or changes settings. This is an instruction to the model, not a hard block. A model can still choose a risky action directly.
- **The "Confirm before risky actions" switch is saved but not enforced by the loop in this build.** Confirmation currently happens only when the AI sends `confirm_needed`. Do not treat the switch as a hard safety gate yet.
- **No connection-test button yet.** Use a simple command to check the key, as described above.
- **Screen capture helper is not in the loop yet.** `ScreenshotService.capture(context)` can take a screenshot through the accessibility service on Android 11 (API 30) and newer and save it as a PNG in the app cache folder `cache/screen/`. The agent loop does not use screenshots yet.
- **Wait action** always waits 800 ms.
- **Models change.** A default model name can stop working when a provider retires it. Type a current model name in Settings.
- **Your data goes to the provider you pick.** The goal and the screen's visible text are sent to that provider. API keys stay on the device in encrypted preferences and are never logged.
- **The AI chooses actions.** Only run commands you understand, and keep an eye on apps where a wrong tap can cost money or send something to other people.

## Project structure

```text
Ultron/
├── settings.gradle.kts, build.gradle.kts, gradle.properties
├── gradlew, gradlew.bat, gradle/wrapper/
├── README.md
└── app/
    ├── build.gradle.kts
    └── src/main/
        ├── AndroidManifest.xml
        ├── java/com/ultron/app/
        │   ├── MainActivity.kt          # entry activity, switches screens
        │   ├── UltronApp.kt             # Application class
        │   ├── agent/
        │   │   ├── Action.kt            # Action data class and JSON parser
        │   │   ├── ActionExecutor.kt    # runs each action
        │   │   ├── AgentLoop.kt         # read -> ask AI -> act loop
        │   │   └── Prompts.kt           # system prompt and message builders
        │   ├── data/
        │   │   ├── SecurePrefs.kt       # encrypted key storage
        │   │   └── SettingsRepository.kt
        │   ├── providers/
        │   │   ├── ChatProvider.kt, ChatRequest.kt
        │   │   ├── OpenAiCompatibleProvider.kt
        │   │   ├── AnthropicProvider.kt, GeminiProvider.kt
        │   │   └── ProviderRegistry.kt  # 36 providers and adapter factory
        │   ├── screen/
        │   │   ├── ScreenNode.kt, ScreenReader.kt
        │   │   ├── UltronAccessibilityService.kt
        │   │   └── ScreenshotService.kt
        │   └── ui/
        │       ├── CommandScreen.kt, SettingsScreen.kt
        │       └── theme/Theme.kt
        └── res/
            ├── drawable/                # launcher and notification icons
            ├── mipmap-anydpi-v26/       # adaptive launcher icons
            ├── values/                  # strings, colors, themes
            └── xml/                     # accessibility_service_config.xml, file_paths.xml
```
