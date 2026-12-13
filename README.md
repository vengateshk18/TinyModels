<p align="center">
  <img src="docs/images/app-icon.png" width="88" alt="TinyModels app icon">
</p>

<h1 align="center">TinyModels</h1>

<p align="center">
  <b>Run AI models on your Android phone.</b><br>
  Download a model once, then chat offline. No account required.
</p>

<p align="center">
  <a href="https://play.google.com/store/apps/details?id=com.ai.tinymodels">
    <img src="https://img.shields.io/badge/Google_Play-Download-01875F?style=for-the-badge&logo=googleplay&logoColor=white" alt="Download on Google Play">
  </a>
</p>

<p align="center">
  <a href="https://github.com/vengateshk18/TinyModels/releases/latest">GitHub Releases</a> ·
  <a href="https://vengateshk18.github.io/TinyModels/">Website</a> ·
  <a href="https://github.com/vengateshk18/TinyModels/issues">Issues</a> ·
  <a href="CONTRIBUTING.md">Contributing</a>
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Android_10%2B-arm64-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android 10+ on arm64">
  <img src="https://img.shields.io/badge/On--device_Inference-Private-7C3AED?style=flat-square" alt="On-device inference">
  <img src="https://img.shields.io/badge/LiteRT--LM_%2B_GGUF-Supported-0EA5E9?style=flat-square" alt="LiteRT-LM and GGUF supported">
  <img src="https://img.shields.io/badge/Languages-8_Supported-F59E0B?style=flat-square" alt="8 languages supported">
  <img src="https://img.shields.io/badge/License-MIT-blue?style=flat-square" alt="MIT License">
  <a href="https://github.com/vengateshk18/TinyModels/actions/workflows/ci.yml"><img src="https://github.com/vengateshk18/TinyModels/actions/workflows/ci.yml/badge.svg" alt="Android CI"></a>
</p>

<p align="center">
  <a href="#quick-start">Quick start</a> ·
  <a href="#features">Features</a> ·
  <a href="#screenshots">Screenshots</a> ·
  <a href="#supported-models">Models</a> ·
  <a href="#build-from-source">Build</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="#roadmap">Roadmap</a> ·
  <a href="#faq">FAQ</a>
</p>

---

## Quick start

1. [Install TinyModels](https://play.google.com/store/apps/details?id=com.ai.tinymodels) on a 64-bit ARM phone running Android 10 or later.
2. Choose a model that fits your available RAM and storage. Download it from Hugging Face or use **Settings → Import Model** if you already have a file.
3. Open **New chat**, select your model and send a message. To try it offline, turn on airplane mode and ask a follow-up question.

<details>
<summary><b>Other download options</b></summary>

- [PhonePe App Store](https://www.phonepeappstore.com/apps/productivity/tinymodels/com.ai.tinymodels/?page=details&id=com.ai.tinymodels)
- [APKPure](https://apkpure.com/p/com.ai.tinymodels)
- [GitHub Releases](https://github.com/vengateshk18/TinyModels/releases/latest)

</details>

## Features

These features reflect the current source. Store releases may not include all of them yet.

### Chat by text, photo or voice

- **Ask about a photo.** Tap **+** to take a picture or attach one. A model with vision support can describe it on your phone.
- **Switch between typing and speaking.** The chat microphone puts your words in a draft you can edit. Open Voice Mode for a spoken conversation with live captions, then return to the same chat.
- **Try a different question.** Edit an earlier message and choose **Continue in a new chat** to keep the original conversation. If you edit in place, TinyModels shows how many messages it will remove.
- **Search the web.** Turn on web search from **+** to let the model look up current information. Tap **Sources** to check the results. Search is off by default and shared with Voice Mode in that chat.

### See how a model responds

- **Chat activity.** Tap the status under the chat title to see how long the latest reply took. The timeline separates search results from pages the model actually opened.
- **Thinking mode.** On supported models, choose **Think first** or **Answer directly**. You can hide thinking details in Settings without changing how the model answers.
- **Chat insights and benchmarks.** Check estimated context use and reply speed in a conversation. Run a benchmark to compare model load time, time to first token, tokens per second and peak memory on your phone.

### Read, play and pick up where you left off

- **Discover.** Browse AI papers and blog posts, follow topics or authors in a daily digest, and resume saved articles and PDFs offline.
- **Games.** Play Tic-tac-toe, Connect Four, Word Guess, Riddles or 20 Questions. For a different challenge, try Paper Quiz with today’s saved papers. Track your streak and compare win rates by model.
- **Home and widgets.** Review the last seven days of chat activity and see how much space your models use. Add **Quick Chat** or **Today’s top paper** to your Android home screen.
- **Appearance and language.** Choose a theme, font and interface language. TinyModels supports English, French, German, Hindi, Japanese, Russian, Spanish and Tamil.

## Screenshots

<p align="center">
  <img src="docs/images/screenshots/tinymodels_05.png" width="31%" alt="Private chat with a photo attachment and an on-device answer">
  <img src="docs/images/screenshots/tinymodels_08.png" width="31%" alt="Live web search answer with sources">
  <img src="docs/images/screenshots/tinymodels_02.png" width="31%" alt="Model catalog with search and curated Hugging Face collections">
</p>

<p align="center">
  <sub>Chat with vision · Live web search · Model catalog</sub>
</p>

See the [website screenshot gallery](https://vengateshk18.github.io/TinyModels/#screenshots) for Voice Mode, Games, Papers, and device tools.

## Supported models

| Format | File | Runtime | To ask about photos |
|---|---|---|---|
| LiteRT-LM | `.litertlm` | Google LiteRT-LM (CPU or GPU) | Choose a bundle that supports image input. |
| GGUF | `.gguf` | llama.cpp | Pair a vision model with its matching `mmproj` projector file. |

Device fit is an estimate. If a model struggles to load, try a smaller file or close other apps to free up RAM.

## Build from source

<details>
<summary><b>Build and test locally</b></summary>

**Requirements:** Android Studio (recent), JDK 17, Android SDK 37, and an arm64 Android device or emulator with at least 4 GB of RAM.

```bash
git clone https://github.com/vengateshk18/TinyModels.git
cd TinyModels
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Install `app/build/outputs/apk/debug/app-debug.apk`, open the app, download a model that fits your device, and start chatting.

If your JDK lacks `jlink`, add `-Pandroid.experimental.disableJdkImageTransform=true` to the build or test command.

</details>

<details>
<summary><b>Project structure</b></summary>

```text
app/src/main/java/com/ai/tinymodels/
├── feature/   # screens, view models, and UI state
├── core/      # inference, network, database, and shared utilities
├── data/      # repository implementations
└── domain/    # models and repository interfaces
```

</details>

## Privacy

TinyModels runs the model on your phone and saves conversations in the app’s private storage. There’s no TinyModels account or cloud chat service. Android may include app data in your device backup.

Under **Settings → Privacy & security → App lock**, you can set a four-digit PIN. If you add a hint, anyone can reveal it after two wrong attempts. Repeated failures temporarily lock the app. App Lock protects entry to TinyModels. It doesn’t encrypt your chats or backups.

Some features use the internet:

- **Web search** sends a generated query to a search provider. It can include text from your current or recent messages. You can use DuckDuckGo and Bing without a key, or configure Brave, Tavily or SearXNG.
- **Speech** uses Android services that may process audio or text online, depending on your device and settings.
- **Ads** may appear on selected screens, but not in Chat or Voice Mode. TinyModels doesn’t send chats, photos, voice recordings or model files to Google AdMob. Where available, review **Settings → Privacy & security → Ad privacy choices**.

Read the [Privacy Policy](https://vengateshk18.github.io/TinyModels/privacy.html) and [Security overview](https://vengateshk18.github.io/TinyModels/security.html) for details.

## Roadmap

- Chat with documents using retrieval-augmented generation (RAG).
- Give local models more tools to work with.

## FAQ

<details>
<summary><b>What works offline?</b></summary>

Once you have a model, you can chat, analyze photos with a compatible model and run benchmarks offline. You can also reopen saved reading material. Model downloads, new Discover content, web search, downloadable fonts, ads and Play updates need a connection. Voice features depend on your installed speech services.

</details>

<details>
<summary><b>Which phones are supported?</b></summary>

Android 10 or newer on a 64-bit ARM (arm64) device. 4 GB of RAM is the practical minimum; 8 GB or more is recommended for 3B models.

</details>

<details>
<summary><b>Do I need a Hugging Face token?</b></summary>

Most public models download without a token. For gated models, request access on Hugging Face and add your token in Settings.

</details>

## Contributing

We welcome bug fixes, features, documentation and tests.

- Read [CONTRIBUTING.md](CONTRIBUTING.md).
- Follow the [Code of Conduct](CODE_OF_CONDUCT.md).
- Open an [issue](https://github.com/vengateshk18/TinyModels/issues) for bugs or feature requests.

## Credits

Built with [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM), [llama.cpp](https://github.com/ggml-org/llama.cpp), [Jetpack Compose](https://developer.android.com/jetpack/compose), and [Hugging Face](https://huggingface.co/).

## License

TinyModels is open source under the [MIT License](LICENSE).

<p align="center"><sub>Built for private, local AI on Android. If TinyModels is useful, a ⭐ helps others find it.</sub></p>
