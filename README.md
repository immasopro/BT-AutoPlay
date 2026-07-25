# Zvuk BT AutoPlay

Community-утилита для Vivo X200 Ultra (CN / OriginOS) и похожих прошивок.

**Идея:** при подключении выбранного Bluetooth-устройства (магнитола, гарнитура) приложение поднимает плеер и отправляет Play — чтобы сессия ожила и дальше работали кнопки AVRCP.

## Target в v1.0.1

- Application ID: `ru.zvuk.btautoplay`
- Плеер: **`com.spotify.music`** (модальная сборка Звука с подменой package)
- BT-триггер: ACL + A2DP/Headset `CONNECTION_STATE_CHANGED` (manifest `exported=true` + динамический receiver в FGS)

Мод Звука (package как у Spotify):  
https://4pda.to/forum/index.php?showtopic=1098336&view=findpost&p=144372582

> Если установлен **оригинальный Spotify**, AutoPlay может запустить его вместо мода Звука. Не проверялось — на время теста Spotify лучше удалить.

## Что умеет

- список **сопряжённых** BT-устройств с выбором галочками;
- foreground-служба + автозапуск после перезагрузки;
- задержка перед Play (по умолчанию 2500 мс);
- ручной «Тест Play»;
- лог событий.

## Установка и разрешения (как у MiCTS)

1. Установите [мод Звука](https://4pda.to/forum/index.php?showtopic=1098336&view=findpost&p=144372582) с package `com.spotify.music`.
2. Установите `Zvuk BT AutoPlay`.
3. Выдайте:
   - уведомления;
   - Bluetooth (Nearby devices);
   - **автозапуск**;
   - **фон без ограничений** / игнор оптимизации батареи.
4. В приложении отметьте магнитолу, включите тумблер автозапуска.
5. Один раз вручную запустите Звук и проверьте фон/уведомления у самого плеера.

## Готовый APK

Скачать с Releases (кнопка Assets):  
https://github.com/immasopro/Zvuk-BT-AutoPlay/releases/tag/v1.0.1

Прямая ссылка:  
https://github.com/immasopro/Zvuk-BT-AutoPlay/releases/download/v1.0.1/Zvuk-BT-AutoPlay-1.0.1.apk

Репозиторий **private** — нужен вход в GitHub под аккаунтом с доступом.  
APK подписан debug-keystore (для личного/community-теста).

Также в репо: [`releases/Zvuk-BT-AutoPlay-1.0.1.apk`](releases/Zvuk-BT-AutoPlay-1.0.1.apk)

## Сборка

```bash
./gradlew :app:assembleRelease
```

APK: `app/build/outputs/apk/release/app-release-unsigned.apk`  
(подпись — своим debug/release keystore).

Или из Android Studio: Open project → Run/Build APK.

## Ограничения

- Не заменяет whitelist OriginOS (остров/шторка) — это решается модом package плеера.
- Не эмулирует полноценный media-bridge.
- Vivo может убить службу при жёсткой очистке RAM — тогда снова нужны автозапуск/фон.
- После force-stop плеера холодный старт может не сработать, пока плеер не откроют вручную.

## Лицензия

Для сообщества 4PDA / личного использования. Без гарантий.

Собрано с помощью AI в Cursor на модели **Cursor Grok 4.5** — community-утилита, не «продукт с поддержкой». Тестируйте и пишите в Issues / на 4PDA.
