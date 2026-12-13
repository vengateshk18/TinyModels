# Security Policy

Use the latest release or the current `main` branch when checking whether an
issue still applies. Include the exact app version or commit in your report.

## Report a vulnerability privately

Email [vengatesh00014@gmail.com](mailto:vengatesh00014@gmail.com). Please do not
open a public issue or include real prompts, chat history, tokens, API keys, or
a PIN in attachments. Use synthetic data, redact logs, and include the app
version, Android version, steps, and impact. Coordinate disclosure with the
maintainer before posting details.

## Security model

- TinyModels runs inference on-device and has no TinyModels chat server.
  Online features, Android speech services, and ads can contact third-party
  services. See the [Privacy Policy](https://vengateshk18.github.io/TinyModels/privacy.html).
- Optional App Lock protects opening the app with a PIN. Its credential and
  retry state are protected with Android Keystore-backed encryption and are
  not backed up. It does not encrypt chats, models, exports, or Android backups.
- App boundaries such as stored credentials, file import/export, widgets,
  deep links, notifications, web content, consent, and bundled dependencies
  are in scope. For issues wholly in a third-party service, contact that provider.

See [Security practices](https://vengateshk18.github.io/TinyModels/security.html)
for details and limitations.
