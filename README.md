# BT AutoPlay

Community-утилита для Vivo X200 Ultra (CN / OriginOS) и похожих прошивок.

**Идея:** агент вокруг выбранного плеера (мод Звука / `com.spotify.music` и др.):
1. при подключении выбранного BT поднимает плеер и шлёт Play;
2. (опционально) держит MediaBrowserService плеера живым, чтобы **Origin Player** и AVRCP могли слать команды без ручного открытия приложения.

## Target в v1.2.1

- Application ID: `ru.btautoplay`
- Имя: **BT AutoPlay**
- Целевой плеер: выбирается в UI (по умолчанию `com.spotify.music`)
- Режимы:
  - **Автозапуск при подключении BT**
  - **Запускать службу выбранного плеера** (MediaBrowser keeper для Origin Player)
- Keeper: перебирает MediaBrowserService кандидатов, **Android Auto** в конец (они отклоняют обычных клиентов), backoff вместо шторма ретраев
- BT-триггер: ACL + A2DP/Headset `CONNECTION_STATE_CHANGED`

Мод Звука (package как у Spotify):  
https://4pda.to/forum/index.php?showtopic=1098336&view=findpost&p=144372582

> Если целевой package — `com.spotify.music` и установлен **оригинальный Spotify**, AutoPlay запустит его. На время теста Spotify лучше удалить, если нужен мод Звука.

## Что умеет

- выбор **целевого приложения**;
- BT AutoPlay при connect выбранных устройств;
- keeper: bind к `MediaBrowserService` плеера + `prepare()`, watchdog reconnect;
- foreground-служба + автозапуск после перезагрузки (если включён любой из двух режимов);
- задержка перед Play, «Тест Play», лог.

## Установка и разрешения (как у MiCTS)

1. (Опционально) Установите [мод Звука](https://4pda.to/forum/index.php?showtopic=1098336&view=findpost&p=144372582) с package `com.spotify.music`.
2. Установите `BT AutoPlay` (`ru.btautoplay`).
3. Выдайте: уведомления, Bluetooth, **автозапуск**, **фон без ограничений**.
4. Выберите целевой плеер.
5. Включите нужные тумблеры:
   - BT AutoPlay — для магнитолы;
   - «Запускать службу…» — чтобы Origin Player в шторке видел сессию плеера.
6. Один раз вручную откройте плеер / проверьте его фон.

## Готовый APK

Скачать с Releases (кнопка Assets):  
https://github.com/immasopro/Zvuk-BT-AutoPlay/releases/tag/v1.2.1

Прямая ссылка:  
https://github.com/immasopro/Zvuk-BT-AutoPlay/releases/download/v1.2.1/BT-AutoPlay-1.2.1.apk

Репозиторий **private** — нужен вход в GitHub под аккаунтом с доступом.  
APK подписан debug-keystore (для личного/community-теста).

Также в репо: [`releases/BT-AutoPlay-1.2.1.apk`](releases/BT-AutoPlay-1.2.1.apk)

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
