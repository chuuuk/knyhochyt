<div align="center">

<img src="docs/icon.svg" alt="Книгочит" width="96" height="96" />

# Книгочит

**Затишний офлайн-застосунок для читання електронних книг на Android**  
*Minimalist, eye-friendly offline e-book reader for Android*

[![Release](https://img.shields.io/github/v/release/chuuuk/knyhochyt?label=Release&color=7A5C3E)](https://github.com/chuuuk/knyhochyt/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Room](https://img.shields.io/badge/Room-SQLite-3DDC84?logo=android&logoColor=white)](https://developer.android.com/training/data-storage/room)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)

</div>

---

## Огляд / Overview

**Книгочит** — легкий, швидкий і повністю офлайн-застосунок для читання електронних книг без реклами, трекерів та зайвого візуального шуму. Увесь фокус — на комфортному читанні, чистій типографіці та впорядкованій бібліотеці.

**Knyhochyt** is a clean, offline-first Android e-book reader built with Kotlin and Jetpack Compose. Designed for distraction-free reading with warm eye-care color palettes, customizable typography, local JSON backups, and built-in GitHub Releases OTA updates.

---

## Скриншоти / Screenshots

<div align="center">
  <img src="docs/screenshots/library.png" alt="Бібліотека" width="23%" />
  <img src="docs/screenshots/reader.png" alt="Читалка" width="23%" />
  <img src="docs/screenshots/settings.png" alt="Налаштування читання" width="23%" />
  <img src="docs/screenshots/settings_themes.png" alt="Теми застосунку" width="23%" />
</div>

---

## Основні можливості / Key Features

- **100% Offline-First Reading:** Supports **EPUB**, **FB2** (including `.fb2.zip`), **TXT**, and **PDF** directly from device storage without any cloud account or internet connection.
- **Bookshelf & List Library:** Virtual bookshelves and compact list view, custom user shelves/tabs with smooth horizontal swiping, global search across all books, automatic duplicate removal, and two-way sync that prunes deleted files safely.
- **Eye-Care Typography & Appearance:** 5 reading page themes (*Cream*, *White*, *Sepia*, *Dark*, *OLED*), adjustable warm night light filter, Serif/Sans fonts, text size, line spacing, and margins with a sticky live preview in Settings.
- **App Themes & Custom Color Picker:** 6 UI themes (*Cream*, *System*, *Lavender*, *Sky Blue*, *Blue*, *Burgundy*) plus a native Compose HSV color wheel with brightness control and **«Застосувати усюди»** (*Apply everywhere*) soft-tinted reading surfaces.
- **Thoughtful Page Controls:** Tap-to-turn, swipe-to-turn, volume key navigation, left-handed zone inversion, and a customizable **edge dead-zone slider (0%–40%)** with live gradient preview.
- **Local JSON Backup & Restore:** Export and restore all reader/app settings, books metadata, custom shelves, and reading progress as a portable JSON file via Storage Access Framework.
- **Built-in GitHub OTA Updates:** Lightweight background and manual update checks against GitHub Releases with in-app APK download progress and package installer launch (network is used exclusively for updates).
- **Bilingual UI:** Clean **Ukrainian** and **English** localization switchable at runtime.

---

## Встановлення та оновлення / Installation & OTA Updates

1. Download the latest signed APK (`knyhochyt-1.0.0.apk`) from the [**GitHub Releases**](https://github.com/chuuuk/knyhochyt/releases/latest) page.
2. Open the APK on your Android 8.0+ device and allow installation from your browser or file manager.
3. Future releases can be checked and installed directly inside the app via **Налаштування → Перевірка оновлень** (*Settings → Update status*) or automatically when a new release is published.

---

## Збірка з вихідного коду / Building from Source

### Prerequisites
- JDK 17
- Android SDK (compileSdk 35, minSdk 26)

### Build & Test
```bash
# Run unit tests and Android Lint
./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon

# Build debug APK
./gradlew :app:assembleDebug --no-daemon
```

### Signed Release Build
Create a local `keystore.properties` file in the project root (ignored by Git) or provide the corresponding environment variables (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`):

```properties
storeFile=../your-release-keystore.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

Then run:
```bash
./gradlew :app:assembleRelease --no-daemon
```

The signed APK is automatically exported to `apk/knyhochyt-<versionName>.apk`.

---

## Технології / Tech Stack

- **Language:** Kotlin 2.2
- **UI:** Jetpack Compose, Material 3, Custom Canvas components
- **Persistence:** Room (SQLite) + SharedPreferences + Storage Access Framework (SAF)
- **Image Loading:** Coil Compose
- **CI/CD:** GitHub Actions automated signed release builds on `v*.*.*` tags
