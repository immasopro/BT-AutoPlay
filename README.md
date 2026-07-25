# BT AutoPlay

Community-утилита для Vivo X200 Ultra (CN / OriginOS) и похожих прошивок.

**Идея:** агент вокруг выбранного плеера (мод Звука / `com.spotify.music` и др.):
1. при подключении выбранного BT поднимает плеер и шлёт Play;
2. (опционально) держит MediaBrowserService плеера живым, чтобы **Origin Player** и AVRCP могли слать команды без ручного открытия приложения.

## Target в v1.2.6

- Application ID: `ru.btautoplay`
- **MEDIA_PLAY только** у «Автозапуск при подключении BT»
- Keeper / автоперезапуск — только подъём службы (без Play)
- UI: материнский «Запускать службу…» → дети: автоперезапуск (+задержка) и «только при выбранном BT»
- Фоновый старт без fullscreen (опционально разрешить UI)

Скачать: https://github.com/immasopro/BT-AutoPlay/releases/tag/v1.2.6  
APK: https://github.com/immasopro/BT-AutoPlay/releases/download/v1.2.6/BT-AutoPlay-1.2.6.apk

Также в репо: [`releases/BT-AutoPlay-1.2.6.apk`](releases/BT-AutoPlay-1.2.6.apk)

## Экран настроек (аннотированный)

Краткий мануал по опциям UI:

![BT AutoPlay — экран настроек](docs/settings-annotated.png)

Исходник макета: [`docs/settings-annotated.html`](docs/settings-annotated.html)

## Сборка

```bash
./gradlew :app:assembleRelease
```

APK: `app/build/outputs/apk/release/app-release-unsigned.apk`  
(подпись — своим debug/release keystore).

Или из Android Studio: Open project → Run/Build APK.

## Ограничения

- Origin Player whitelist по package плеера не обходится — для Звука нужен мод с `com.spotify.music`.
- Keeper поднимает/биндит MediaBrowserService; если у плеера его нет, делается throttled cold-wake Activity.
- Vivo может убить службу при жёсткой очистке RAM — нужны автозапуск/фон.
- Cross-app `startService` часто запрещён системой — основной путь именно MediaBrowser bind.

## Лицензия

Для сообщества 4PDA / личного использования. Без гарантий.

Собрано с помощью AI в Cursor на модели **Cursor Grok 4.5** — community-утилита, не «продукт с поддержкой». Тестируйте и пишите в Issues / на 4PDA.
