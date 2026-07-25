# BT AutoPlay

Community-утилита для Vivo X200 Ultra (CN / OriginOS) и похожих прошивок.

**Идея:** агент вокруг выбранного плеера (мод Звука / `com.spotify.music` и др.):
1. при подключении выбранного BT поднимает плеер и шлёт Play;
2. (опционально) держит MediaBrowserService плеера живым, чтобы **Origin Player** и AVRCP могли слать команды без ручного открытия приложения.

## Target в v1.2.5

- Application ID: `ru.btautoplay`
- Старт плеера **в фоне** (startService / media keys / MediaSession), без разворота UI
- Опционально: «Открывать плеер на весь экран» (выкл. по умолчанию)
- Keeper + автоперезапуск + Notification Listener
- BT-триггер: ACL + A2DP/Headset

Скачать: https://github.com/immasopro/BT-AutoPlay/releases/tag/v1.2.5  
APK: https://github.com/immasopro/BT-AutoPlay/releases/download/v1.2.5/BT-AutoPlay-1.2.5.apk

Также в репо: [`releases/BT-AutoPlay-1.2.5.apk`](releases/BT-AutoPlay-1.2.5.apk)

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
