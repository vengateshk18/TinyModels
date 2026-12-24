<p align="center">
  <img src="docs/images/app-icon.png" width="88" alt="TinyModels app icon">
</p>

<h1 align="center">TinyModels</h1>

<p align="center">
  <b>Private, offline AI for Android.</b><br>
  Chat by voice or text, create images, understand photos, play games against your model, read AI papers, and share a model with your other devices — all from your phone.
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
  <img src="https://img.shields.io/badge/100%25_On--device-Private-7C3AED?style=flat-square" alt="100% on-device">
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

TinyModels is an open-source Android app for running language models on your phone. Download or import a model, then chat, talk, and play without an account.

**New in 1.2.1**

- **Image Studio** creates pictures from text on your phone and checks each one before saving it.
- **App Server** lets apps on your phone or trusted Wi-Fi use your model through an OpenAI-compatible API.
- **Tools and skills** give models exact math, a device snapshot, and your own `SKILL.md` instructions.
- **Our own GGUF engine**, built on official llama.cpp, runs newer models such as LFM and remembers a photo between questions.
- **Smarter games** with four levels, landscape layouts, and optional extras.

## Why TinyModels

- 🔒 **Private by default** — no account or cloud chat. Protect access to the app with an optional four-digit PIN.
- ⚡ **Runs on your phone** — LiteRT-LM and GGUF inference stays on-device.
- 🧠 **Your models, your choice** — browse Hugging Face or import your own files.
- 🎨 **Create images offline** — Image Studio draws from your words without a cloud service.
- 🎮 **Play with your model** — six games with match history, streaks, and win rates for each model.
- 📰 **Keep up with AI research** — read papers and blogs in Discover, search a paper's PDF, and reopen cached articles offline.
- 🌍 **8 languages** — English, Tamil, Hindi, Spanish, Japanese, French, German, and Russian.

## Features

| Feature | What it does |
|---|---|
| **Model catalog + device fit** | Browse Hugging Face, inspect files, check whether a model fits your phone, and download only what you need. |
| **LiteRT-LM + GGUF** | Run `.litertlm` and `.gguf` models in one app. GGUF vision works with `mmproj` projector files. |
| **Chat, voice + vision** | Describe photos on-device, review dictation before sending, and switch to Voice Mode without reloading the model. Edit earlier prompts in a new chat to keep the original. |
| **Web search on your terms** | Search is off by default and the setting follows the conversation between Chat and Voice Mode. Tap the chat status to see reply timings and which sites were opened. |
| **Tools + skills** | Let a model use a calculator, a device snapshot, or web search, and import your own `SKILL.md` files. Choose what each chat may use. |
| **Image Studio** | Turn a prompt into a picture on-device. Pick a built-in model or a compatible one from Hugging Face. Prompts and finished pictures are checked on the phone, and you can report a bad result. |
| **App Server** | Share a downloaded model with apps on this phone or devices on the same Wi-Fi. Each session has its own API key and stops after 30 minutes. |
| **Games** | Play Tic-tac-toe, Connect Four, Word Guess, Riddles, Twenty Questions, and Paper Quiz against your model. The two board games have Easy, Medium, Hard, and Master levels. Matches are saved with streaks and a win rate for each model. |
| **Discover** | Browse Hugging Face papers and blog posts. Open a paper's PDF, search it, jump to a page, and resume where you stopped. Read blog posts as in-app articles and reopen cached ones offline, with an optional daily digest. |
| **Benchmark** | Measure load time, time to first token (TTFT), tokens/sec, and peak memory with a repeatable test. |
| **Widgets, App Lock + customization** | Quick Chat and Today’s Top Paper home screen widgets, an optional four-digit PIN, themes, fonts, chat backgrounds, storage controls, and eight languages. |

## Screenshots

<p align="center">
  <img src="docs/images/screenshots/tinymodels_05.png" width="31%" alt="Private chat with a photo attachment and an on-device answer">
  <img src="docs/images/screenshots/tinymodels_12.png" width="31%" alt="Image Studio showing a picture of an astronaut in a mushroom forest, created on the phone">
  <img src="docs/images/screenshots/tinymodels_09.png" width="31%" alt="Voice Mode speaking a reply with a waveform and pause control">
</p>

<p align="center">
  <sub>Chat with photos · Image Studio · Voice Mode</sub>
</p>

<p align="center">
  <img src="docs/images/screenshots/tinymodels_02.png" width="31%" alt="Models tab with chat and image models, curated collections, and Hugging Face model cards">
  <img src="docs/images/screenshots/tinymodels_10.png" width="31%" alt="Games tab with win rate, streaks, and six games to play against a model">
  <img src="docs/images/screenshots/tinymodels_13.png" width="31%" alt="App Server screen with a chosen model and access for this phone or the same Wi-Fi">
</p>

<p align="center">
  <sub>Model catalog · Games · App Server</sub>
</p>

More screenshots are on the [website](https://vengateshk18.github.io/TinyModels/).

## Supported models

| Runtime | Formats | Vision | Notes |
|---|---|---|---|
| LiteRT-LM | `.litertlm` | Yes | Google's on-device runtime with GPU/CPU backends. |
| GGUF | `.gguf` | Yes, with `mmproj` | Our own engine on official llama.cpp. |
| Image Studio | Stable Diffusion `.gguf` | — | stable-diffusion.cpp, for creating images. |
| Import | `.litertlm`, `.gguf` | Depends on model | Copy a local model file into the app. |

## Quick start

1. **Install TinyModels** from [Google Play](https://play.google.com/store/apps/details?id=com.ai.tinymodels).
2. **Pick a model** that fits your phone. Smaller models are a good start on 4–6 GB devices.
3. **Chat, attach a photo, or enable web search** for that chat. Then play a game against your model or open **Discover** to read AI papers.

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
git submodule update --init --depth 1
git -C app/src/main/cpp/stable-diffusion.cpp submodule update --init --depth 1 -- ggml
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Install `app/build/outputs/apk/debug/app-debug.apk`, open the app, download a model that fits your device, and start chatting.

**Ads in debug builds:** debug builds use Google's sample ad units and test app ID, so you never serve live ads while developing.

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
llama-engine/  # GGUF engine for text and photos: official llama.cpp with a thin JNI layer
```

</details>

## Privacy

- Chats, photos, and model files stay on your device.
- Optional App Lock protects access with a PIN. It does not encrypt your chat database or backups.
- Image prompts and pictures are never uploaded. If you report a picture, only the reason, model name, and app version are sent, never the picture or prompt.
- App Server runs only when you start it. Over Wi-Fi it uses plain HTTP, so use a network you trust.
- Builds with ads may show Google AdMob ads on selected screens, never inside a conversation, in Voice Mode, or while a game is being played. Reward ads play only if you choose one. Where available, revisit your choices in Settings → Privacy & security → Ad privacy choices.
- Game results and match history stay on your device. No chat or game content is shared with the ad service.
- Voice input uses Android speech recognition; the installed speech service decides whether audio is processed on-device.
- Web search is opt-in per chat. Global always-search still requires search to be enabled for that chat.

> [!NOTE]
> When web search is enabled, a generated query can be sent to search providers. Full details are in the [Privacy Policy](https://vengateshk18.github.io/TinyModels/privacy.html) and [Security](https://vengateshk18.github.io/TinyModels/security.html).

## Roadmap

- [x] LiteRT-LM and GGUF support
- [x] Camera capture and photo vision
- [x] Optional web search
- [x] 8 languages
- [x] Six games with match history, streaks, and win rates by model
- [x] Discover for AI papers and blogs, with PDF search and offline articles
- [x] Optional App Lock and home screen widgets
- [x] Image Studio for on-device image creation
- [x] App Server with an OpenAI-compatible API
- [x] Tools and importable skills
- [ ] RAG / document chat

## FAQ

<details>
<summary><b>Does TinyModels need internet?</b></summary>

Downloaded models can chat offline. Downloads, fresh Discover content, web search, ads, optional fonts, and Google Play updates use the internet. Voice features depend on your installed speech services.

</details>

<details>
<summary><b>Does TinyModels show ads?</b></summary>

Builds with ads may show Google AdMob ads on selected screens, such as Home, the chat list, Discover, and model lists. A full-screen ad can appear after you leave a finished game, benchmark, or image. You can also choose to watch an ad for an extra, such as one more word hint, the best move, or special chat backgrounds for 24 hours. Ads never appear inside a conversation, in Voice Mode, while a game is being played, or in the paper and article readers. Where available, change your choices in Settings → Privacy & security → Ad privacy choices.

</details>

<details>
<summary><b>Can TinyModels create images?</b></summary>

Yes. Download an image model in Image Studio and describe what you want. Drawing happens on your phone. A one-time 22 MB safety model checks each picture before it is saved. Speed depends on your phone and the model.

</details>

<details>
<summary><b>What is App Server?</b></summary>

It lets other apps use a model on your phone through an OpenAI-compatible API. You start it, choose this phone or the same Wi-Fi, and share the API key. It stops after 30 minutes. Use trusted Wi-Fi, because prompts and keys travel over plain HTTP.

</details>

<details>
<summary><b>What is Discover?</b></summary>

A tab for AI papers and blog posts from Hugging Face. Open a paper's PDF, search inside it, and resume your page later. Blog posts open as in-app articles you can reopen offline once cached. Fresh content needs an internet connection.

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

Yes. TinyModels runs `.gguf` models through its own engine, built on official llama.cpp. For vision, use a matching `mmproj` projector file.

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

Built with [LiteRT-LM](https://github.com/google-ai-edge/LiteRT-LM), [llama.cpp](https://github.com/ggml-org/llama.cpp), [stable-diffusion.cpp](https://github.com/leejet/stable-diffusion.cpp), [Jetpack Compose](https://developer.android.com/jetpack/compose), and [Hugging Face](https://huggingface.co/).

## License

MIT — see [LICENSE](LICENSE).

<p align="center"><sub>Built for private, local AI on Android. If TinyModels is useful, a ⭐ helps others find it.</sub></p>
