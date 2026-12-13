<p align="center">
  <img src="docs/images/app-icon.png" width="88" alt="TinyModels app icon">
</p>

<h1 align="center">TinyModels</h1>

<p align="center">
  <b>On-device AI for Android.</b><br>
  Chat with downloaded models, speak out loud, explore AI research, and play six games.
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

TinyModels is an open-source Android app for running language models directly on your phone. Browse or import models, chat privately, ask about photos, use optional web search, and benchmark performance — without an account or a cloud chat service.

## Why TinyModels

- 🔒 **Private by default** — no account or cloud chat.
- ⚡ **Runs on your phone** — LiteRT-LM and GGUF inference stays on-device.
- 🧠 **Your models, your choice** — browse Hugging Face or import your own files.
- 🌍 **8 languages** — English, Tamil, Hindi, Spanish, Japanese, French, German, and Russian.

## Features

This table describes the source on this branch. The Play Store and GitHub Releases may still carry an earlier build.

| Feature | What it does |
|---|---|
| **Model catalog + device fit** | Browse Hugging Face, inspect files, check whether a model fits your phone, and download only what you need. |
| **LiteRT-LM + GGUF** | Run `.litertlm` and `.gguf` models in one app. GGUF vision works with `mmproj` projector files. |
| **Chat + vision** | Stream Markdown, branch an edited prompt into a new chat, retry the latest reply, and ask vision-capable models about a photo. Tap the status to see reply activity. |
| **Voice + Thinking Mode** | Switch between text and voice in the same session. Dictate into a draft, share the chat’s web-search switch, and decide separately whether supported models think and whether to show it. |
| **Web search on your terms** | Enable search per chat, see sources, or bring a Brave, Tavily, or SearXNG provider. Per-chat search is off by default. |
| **Benchmark** | Measure load time, time to first token (TTFT), tokens/sec, and peak memory with a repeatable test. |
| **Discover** | Browse AI papers and blogs, search and jump through PDFs, resume reading, and reopen cached content offline. |
| **Six games** | Play XO, Connect Four, Word Guess, Riddles, 20 Questions, and Paper Quiz, with game history and layouts that adapt to landscape. |
| **App Lock** | Protect app entry with an optional four-digit PIN. This does not encrypt the whole chat database. |
| **Home and widgets** | Resume a chat or open Today’s Paper from a widget. Track device and storage usage, and customize themes, fonts, and language. |

## Screenshots

<p align="center">
  <img src="docs/images/screenshots/tinymodels_05.png" width="31%" alt="Private chat with a photo attachment and an on-device answer">
  <img src="docs/images/screenshots/tinymodels_08.png" width="31%" alt="Live web search answer with sources">
  <img src="docs/images/screenshots/tinymodels_02.png" width="31%" alt="Model catalog with device-fit checks">
</p>

<p align="center">
  <sub>Chat with vision · Live web search · Model catalog</sub>
</p>

### Current UI previews

<p align="center">
  <img src="docs/images/screenshots/voice-mode-landscape.png" width="49%" alt="Voice Mode in landscape, with live captions and a waveform">
  <img src="docs/images/screenshots/xo-landscape.png" width="49%" alt="Tic-tac-toe with the board and game actions side by side">
</p>

These previews use sample data. The [website gallery](https://vengateshk18.github.io/TinyModels/#ui-previews) also shows App Lock and Chat Insights.

## Supported models

| Runtime | Formats | Vision | Notes |
|---|---|---|---|
| LiteRT-LM | `.litertlm` | Yes | Google's on-device runtime with GPU/CPU backends. |
| GGUF | `.gguf` | Yes, with `mmproj` | llama.cpp runtime for GGUF models. |

## Quick start

1. **Install TinyModels** from [Google Play](https://play.google.com/store/apps/details?id=com.ai.tinymodels).
2. **Pick a model** that fits your phone. Smaller models are a good start on 4–6 GB devices.
3. **Chat, attach a photo, or enable web search** for that chat.

> [!TIP]
> The app's device insights screen shows what your phone can comfortably run. For 3B models, 8 GB of RAM or more is recommended.

<details>
<summary><b>Other download options</b></summary>

- [PhonePe App Store](https://www.phonepeappstore.com/apps/productivity/tinymodels/com.ai.tinymodels/?page=details&id=com.ai.tinymodels)
- [APKPure](https://apkpure.com/p/com.ai.tinymodels)
- [GitHub Releases](https://github.com/vengateshk18/TinyModels/releases/latest)

</details>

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

**Local note:** if your JDK lacks `jlink`, add `-Pandroid.experimental.disableJdkImageTransform=true` to the build/test command. See `AGENTS.md` for the full local setup.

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

- Chats, photos, and model files stay on your device.
- TinyModels has no accounts or cloud chat service. Ads-enabled builds may show Google AdMob ads on selected online screens, not in Chat or Voice Mode. Downloaded models work without ads or an internet connection.
- Optional App Lock protects entry to the app. It does not encrypt the chat database, exported files, or Android backups.
- The network is also used for model downloads, Discover, optional web search and fonts, and Google Play updates.
- Voice input uses Android speech recognition; the installed speech service decides whether audio is processed on-device.
- Web search is opt-in per chat. Global always-search still requires search to be enabled for that chat.

> [!NOTE]
> When web search is enabled, a generated query can be sent to search providers. Full details are in the [Privacy Policy](https://vengateshk18.github.io/TinyModels/privacy.html) and [Security](https://vengateshk18.github.io/TinyModels/security.html).

## Roadmap

- [x] LiteRT-LM and GGUF support
- [x] Camera capture and photo vision
- [x] Optional web search
- [x] 8 languages
- [ ] RAG / document chat
- [x] Six games, with match history
- [x] Paper and blog readers
- [x] Optional PIN App Lock
- [ ] More tools and skills

## FAQ

<details>
<summary><b>Does TinyModels need internet?</b></summary>

Chat inference runs locally. Model downloads, fresh Discover content and ads, optional web search and fonts, and Google Play updates use the internet.

</details>

<details>
<summary><b>Are my chats private?</b></summary>

Yes. Chats and photos are stored in the app's private storage. TinyModels has no server that receives them. If you enable web search, a generated query can be sent to the selected search provider.

</details>

<details>
<summary><b>Which phones are supported?</b></summary>

Android 10 or newer on a 64-bit ARM (arm64) device. 4 GB of RAM is the practical minimum; 8 GB or more is recommended for 3B models.

</details>

<details>
<summary><b>Can I use GGUF models?</b></summary>

Yes. TinyModels runs `.gguf` models through llama.cpp. For vision, use a matching `mmproj` projector file.

</details>

<details>
<summary><b>Do I need a Hugging Face token?</b></summary>

Only for gated models. Most public models download without a token; gated models need one. You can add or remove the token in Settings.

</details>

## Contributing

Contributions are welcome — bug fixes, features, docs, and tests.

- Read [CONTRIBUTING.md](CONTRIBUTING.md).
- Follow the [Code of Conduct](CODE_OF_CONDUCT.md).
- Open an [issue](https://github.com/vengateshk18/TinyModels/issues) for bugs or feature requests.

## Credits

Built with [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM), [llama.cpp](https://github.com/ggml-org/llama.cpp), [Jetpack Compose](https://developer.android.com/jetpack/compose), and [Hugging Face](https://huggingface.co/).

## License

MIT — see [LICENSE](LICENSE).

<p align="center"><sub>Built for private, local AI on Android. If TinyModels is useful, a ⭐ helps others find it.</sub></p>
