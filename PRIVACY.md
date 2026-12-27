# Privacy Policy for ImmichHome

**Effective Date:** December 27, 2026  
**App Name:** ImmichHome (`com.jagapathi.immichhome`)  
**Developer:** Jagapathi Gondi  
**Hosted URL:** https://gondhijagapathi.github.io/ImmichHome/privacy/

ImmichHome is an unofficial, open-source Android TV client for browsing your self-hosted [Immich](https://immich.app) photo and video library. ImmichHome is designed to respect your privacy: **the developer does not collect, store, sell, or share any personal data.**

---

## 1. Data Collection and Sharing

- **Zero developer data collection:** ImmichHome does not send any personal information, usage analytics, telemetry, crash logs, or device identifiers to the developer or any third party.
- **No ads or trackers:** ImmichHome contains no advertising SDKs, no analytics libraries, and no third-party tracking services.
- **Direct connection to your server only:** ImmichHome communicates exclusively with the self-hosted Immich server URL that you configure. Outside of signing in and signing out, ImmichHome operates in strictly read-only mode and never uploads, edits, or deletes media on your server. The developer has no access to your server, account credentials, or media library.

---

## 2. Information Stored Locally on Your Device

To connect to your Immich server and remember your TV preferences, ImmichHome stores the following data **only on your Android TV device**:

- **Server connection details and credentials:** Your configured Immich server URL, session token or API key, and any optional custom HTTP headers you add for reverse proxies. When you sign in with email and password, your password is sent once to your Immich server's login endpoint and is never saved on the TV.
- **Profile metadata and PINs:** Display name, email address, cached profile avatar, and (if enabled) a salted PBKDF2-HMAC-SHA256 hash of your local 4-digit profile PIN.
- **App preferences and media cache:** Theme, viewer/slideshow/screensaver preferences, and cached photo thumbnails/previews for smooth browsing.

### Local Security Protections

- All saved settings, credentials, custom headers, and PIN hashes are encrypted at rest with **AES-256-GCM** using a key stored in the **Android Keystore** that cannot leave the device.
- Encrypted settings and cached profile avatars are excluded from Android cloud backups and device transfers (`allowBackup="false"` and explicit data extraction rules).
- Authentication and custom proxy headers are scoped strictly to the exact scheme, host, and port of your configured Immich server and are stripped automatically on cross-origin redirects.
- The optional Android TV Screensaver (`DreamService`) is disabled by default, requires per-profile opt-in, uses a memory-only image cache, and refuses to display photos from a PIN-locked profile unless you explicitly opt in for that profile.

---

## 3. Permissions Used

ImmichHome requests only the permissions required for its core Android TV features:

- **`INTERNET` and `ACCESS_NETWORK_STATE`:** Required to connect to your configured Immich server and display your photos and videos.
- **`ACCESS_LOCAL_NETWORK` (Android 17+):** Requested only when needed to connect to a self-hosted Immich server on your local home network, discover local Immich instances via mDNS (**Find on LAN**), or run the temporary local Wi-Fi QR phone sign-in page (**Sign in from phone**). Phone pairing runs strictly over your local LAN with a one-time token/code and a 5-minute timeout—credentials never pass through any external relay.
- **Optional TV Voice Search (`RECOGNIZE_SPEECH`):** If you choose to press the microphone button on the Search screen, Android TV's system speech recognizer handles voice input and returns only the resulting text query to ImmichHome to search your Immich server. ImmichHome never requests microphone permission directly and never records or stores audio.

---

## 4. Data Retention and Deletion

- Because the developer collects no personal data, there is no user data held on developer-operated servers to retain or delete.
- You can remove all locally stored data from your TV at any time by:
  - Clearing cached media under **Settings → Server & About → Clear photo cache**,
  - Signing out or removing a profile in ImmichHome (which deletes local credentials, clears cached photos, and revokes session tokens on your server), or
  - Clearing app data / uninstalling ImmichHome in Android TV Settings.
- ImmichHome does not create user accounts. Account management and server-side photo deletion are controlled directly on your self-hosted Immich server.

---

## 5. Children's Privacy

ImmichHome does not knowingly collect any personal information from anyone, including children under 13 (or the applicable age of digital consent in your jurisdiction).

---

## 6. Changes to This Policy

If ImmichHome's privacy practices change in a future release, this Privacy Policy will be updated at this URL with a new effective date and documented in the project's changelog.

---

## 7. Contact

If you have questions about this Privacy Policy or ImmichHome's privacy practices, please contact:

- **Developer:** Jagapathi Gondi
- **Email:** gondhijagapathi@gmail.com
- **Source Code & Issues:** https://github.com/gondhijagapathi/ImmichHome
- **Private Security Reports:** https://github.com/gondhijagapathi/ImmichHome/security/advisories/new
