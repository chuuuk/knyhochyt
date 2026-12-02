<div align="center">

<img src="docs/icon.svg" alt="Книгочит" width="96" height="96" />

# Книгочит

🇺🇦 Українська · [🇬🇧 English](README.en.md)

**Затишний офлайн-застосунок для читання електронних книг на Android**

[![Реліз](https://img.shields.io/github/v/release/chuuuk/knyhochyt?label=%D0%A0%D0%B5%D0%BB%D1%96%D0%B7&color=7A5C3E)](https://github.com/chuuuk/knyhochyt/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.2-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)](https://developer.android.com/compose)
[![Room](https://img.shields.io/badge/Room-SQLite-3DDC84?logo=android&logoColor=white)](https://developer.android.com/training/data-storage/room)
[![Android](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?logo=android&logoColor=white)](https://developer.android.com/)

</div>

---

## Огляд

**Книгочит** — легкий, швидкий і повністю офлайн-застосунок для читання електронних книг на Android без реклами, трекерів і зайвого візуального шуму. Увесь фокус — на комфортному читанні, охайній типографіці, дбайливих для очей палітрах та впорядкованій бібліотеці.

---

## Скриншоти

<div align="center">
  <img src="docs/screenshots/library.png" alt="Бібліотека" width="23%" />
  <img src="docs/screenshots/reader.png" alt="Читалка" width="23%" />
  <img src="docs/screenshots/settings.png" alt="Налаштування читання" width="23%" />
  <img src="docs/screenshots/settings_themes.png" alt="Теми застосунку" width="23%" />
</div>

---

## Основні можливості

- **Повністю офлайн-читання:** підтримка **EPUB**, **FB2** (включно з `.fb2.zip`), **TXT** та **PDF** безпосередньо з пам’яті пристрою — без облікових записів, хмарних сервісів і доступу до інтернету.
- **Бібліотека-полиця та список:** віртуальні книжкові полиці й компактний список, власні вкладки з плавним горизонтальним гортанням, глобальний пошук по всіх книгах, автоматичне усунення дублікатів і двостороння синхронізація, яка безпечно прибирає видалені з пристрою файли.
- **Типографіка та комфорт для очей:** 5 кольорів сторінки (*Кремова*, *Біла*, *Сепія*, *Темна*, *OLED*), регульований фільтр теплого вечірнього світла, шрифти із засічками та без засічок, розмір тексту, міжрядковий інтервал і поля з інтерактивним попереднім переглядом у налаштуваннях.
- **Теми застосунку та власний колір:** 6 готових тем інтерфейсу (*Кремова*, *Як у системі*, *Лавандова*, *Блакитна*, *Синя*, *Бургунді*), а також власне коло вибору кольору (HSV) із регулятором яскравості та режимом **«Застосувати усюди»** для м’якого тонування сторінки.
- **Зручне керування гортанням:** гортання дотиком, свайпом і кнопками гучності, інверсія зон дотику для шульг та регульована **мертва зона по краях (0%–40%)** із градієнтним попереднім переглядом.
- **Локальне резервне копіювання у JSON:** збереження та відновлення всіх налаштувань читання й застосунку, метаданих книг, власних полиць і прогресу читання у переносний JSON-файл через системний провідник (Storage Access Framework).
- **Вбудовані оновлення з GitHub Releases:** легка фонова й ручна перевірка нових версій із завантаженням APK безпосередньо в застосунку та запуском системного інсталятора (мережа використовується виключно для оновлень).
- **Двомовний інтерфейс:** охайна **українська** та **англійська** локалізації з миттєвим перемиканням у налаштуваннях.

---

## Встановлення та оновлення

1. Завантажте найсвіжіший підписаний APK (`knyhochyt-*.apk`) зі сторінки [**GitHub Releases**](https://github.com/chuuuk/knyhochyt/releases/latest).
2. Відкрийте завантажений APK на пристрої з Android 8.0+ і дозвольте встановлення з браузера або файлового менеджера.
3. Наступні версії можна перевіряти й встановлювати безпосередньо в застосунку через **Налаштування → Перевірка оновлень** або автоматично після виходу нового релізу.

---

## Збірка з початкового коду

### Вимоги
- JDK 17
- Android SDK (`compileSdk 35`, `minSdk 26`)

### Збірка та тестування
```bash
# Запустити модульні тести та перевірку Android Lint
./gradlew :app:testDebugUnitTest :app:lintDebug --no-daemon

# Зібрати налагоджувальний APK
./gradlew :app:assembleDebug --no-daemon
```

### Збірка підписаного релізного APK
Створіть локальний файл `keystore.properties` у корені проєкту (ігнорується Git) або передайте відповідні змінні середовища (`KEYSTORE_FILE`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`):

```properties
storeFile=../your-release-keystore.jks
storePassword=your-store-password
keyAlias=your-key-alias
keyPassword=your-key-password
```

Після цього виконайте:
```bash
./gradlew :app:assembleRelease --no-daemon
```

Підписаний APK автоматично експортується у `apk/knyhochyt-<versionName>.apk`.

---

## Технології

- **Мова програмування:** Kotlin 2.2
- **Інтерфейс:** Jetpack Compose, Material 3, власні Canvas-компоненти
- **Збереження даних:** Room (SQLite), SharedPreferences, Storage Access Framework (SAF)
- **Завантаження зображень:** Coil Compose
- **Автоматизація збірки:** GitHub Actions — автоматична збірка підписаних релізів за тегами `v*.*.*`
