# BT AutoPlay

Community-утилита для Vivo X200 Ultra (CN / OriginOS) и похожих прошивок.

**Идея:** при подключении выбранного Bluetooth-устройства (магнитола, гарнитура) приложение поднимает выбранный плеер и отправляет Play — чтобы сессия ожила и дальше работали кнопки AVRCP.

## Target в v1.1.1

- Application ID: `ru.btautoplay`
- Имя: **BT AutoPlay**
- Целевой плеер: выбирается в UI (по умолчанию `com.spotify.music` — мод Звука с подменой package)
- BT-триггер: ACL + A2DP/Headset `CONNECTION_STATE_CHANGED`
- UI: edge-to-edge insets — контент не заходит под status/navigation bar

Мод Звука (package как у Spotify):  
https://4pda.to/forum/index.php?showtopic=1098336&view=findpost&p=144372582

> Если целевой package — `com.spotify.music` и установлен **оригинальный Spotify**, AutoPlay запустит его. На время теста Spotify лучше удалить, если нужен мод Звука.

## Что умеет

- выбор **целевого приложения** (любой launchable player);
- список **сопряжённых** BT-устройств с выбором галочками;
- foreground-служба + автозапуск после перезагрузки;
- задержка перед Play (по умолчанию 2500 мс);
- ручной «Тест Play»;
- лог событий.

## Установка и разрешения (как у MiCTS)

1. (Опционально) Установите [мод Звука](https://4pda.to/forum/index.php?showtopic=1098336&view=findpost&p=144372582) с package `com.spotify.music`.
2. Установите `BT AutoPlay` (`ru.btautoplay`). Это **новый** package — старое `ru.zvuk.btautoplay` можно удалить.
3. Выдайте:
   - уведомления;
   - Bluetooth (Nearby devices);
   - **автозапуск**;
   - **фон без ограничений** / игнор оптимизации батареи.
4. В приложении выберите целевой плеер, отметьте магнитолу, включите тумблер автозапуска.
5. Один раз вручную запустите плеер и проверьте фон/уведомления у него самого.

## Готовый APK

Скачать с Releases (кнопка Assets):  
https://github.com/immasopro/Zvuk-BT-AutoPlay/releases/tag/v1.1.1

Прямая ссылка:  
https://github.com/immasopro/Zvuk-BT-AutoPlay/releases/download/v1.1.1/BT-AutoPlay-1.1.1.apk

Репозиторий **private** — нужен вход в GitHub под аккаунтом с доступом.  
APK подписан debug-keystore (для личного/community-теста).

Также в репо: [`releases/BT-AutoPlay-1.1.1.apk`](releases/BT-AutoPlay-1.1.1.apk)

## Сборка

```bash
./gradlew :app:assembleRelease
```

APK: `app/build/outputs/apk/release/app-release-unsigned.apk`  
(подпись — своим debug/release keystore).

Или из Android Studio: Open project → Run/Build APK.

## Ограничения

- Не заменяет whitelist OriginOS (остров/шторка) — это решается модом package плеера (для Звука).
- Не эмулирует полноценный media-bridge.
- Vivo может убить службу при жёсткой очистке RAM — тогда снова нужны автозапуск/фон.
- После force-stop плеера холодный старт может не сработать, пока плеер не откроют вручную.

## Лицензия

Для сообщества 4PDA / личного использования. Без гарантий.

Собрано с помощью AI в Cursor на модели **Cursor Grok 4.5** — community-утилита, не «продукт с поддержкой». Тестируйте и пишите в Issues / на 4PDA.
