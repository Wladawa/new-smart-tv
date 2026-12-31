# Промпт / Инструкция для Antigravity: автонастройка домашнего TorrServer на EachLink H6 Mini (без экрана, eMMC, Ethernet + Wi-Fi)

> **Как использовать в новом месте:** воткни **EachLink H6 Mini** в розетку (microSD не нужна — всё работает с надёжной внутренней 32 ГБ eMMC и заводским `3Gddr` загрузчиком). Сначала подключи к роутеру по кабелю Ethernet (или если нужен Wi-Fi — после подключения по кабелю за 10 секунд пропишем Wi-Fi и кабель можно вынуть!). Отправь этот файл другому Antigravity и напиши: **«Найди H6 в сети и настрой по инструкции»**.

---

## 1. Паспорт сервера (уже прошито в `/system` и работает автономно)
- **Железо:** EachLink H6 Mini (`Allwinner H6`, 3 ГБ ОЗУ `3Gddr`, 32 ГБ eMMC, Ethernet `eth0`, нативный Wi-Fi `RTL8723BS`).
- **ОС:** заводской Android 7.0 (`petrel_fvd_p1`, `3Gddr` — 100% стабильные тайминги ОЗУ и термопрофиль).
- **MAC-адрес Ethernet:** `E0:76:D0:BA:04:92`.
- **Автозапуск из коробки (без экрана и пульта):**
  - Нативный `init`-сервис `/system/etc/init/torrserver_h6.rc` + `/system/bin/h6_torrserver.sh`:
    - держит ядерный `wake_lock` (`h6_torrserver`) — приставка **никогда не засыпает**;
    - автоматически открывает **сетевой `root` ADB на порту `:5555`** (`service.adb.tcp.port=5555` + `persist.adb.tcp.port=5555`);
    - автоматически запускает **`/data/torrserver_srv/torrserver`** (`MatriX.152`, порт **`:8090`**, RAM-кэш **300 МБ** на поток, `UseDisk: false`, DLNA `H6 TorrServer`, автоперезапуск через `init` при любом сбое).
  - Настройки сна системы: `stay_on_while_plugged_in=7`, `wifi_sleep_policy=2` (Wi-Fi не засыпает никогда).

---

## 2. Пошаговая задача для Antigravity в новом доме

### Шаг 1. Найти H6 в новой локальной сети
1. Определи подсеть ПК (`ipconfig` / `Get-NetIPAddress`, например `192.168.1.*` или `192.168.0.*`).
2. Просканируй подсеть по портам **`:8090`** (TorrServer) и **`:5555`** (ADB), или найди в `arp -a` MAC `e0-76-d0-ba-04-92`.
3. Проверь работу:
   - `curl http://<NEW_IP>:8090/echo` → должно вернуть `MatriX.152` (или новее).
   - Подключись по ADB: `adb connect <NEW_IP>:5555` → `adb -s <NEW_IP>:5555 shell "id; uptime; ps | grep torrserver"`.

### Шаг 2. Если H6 в новом месте будет работать **по Wi-Fi (без кабеля Ethernet)**
Подключи H6 временно по кабелю к роутеру (или через экран), спроси у пользователя **имя Wi-Fi (SSID)** и **пароль**, затем выполни по ADB (`root`):
```bash
adb -s <NEW_IP>:5555 shell "svc wifi enable"
adb -s <NEW_IP>:5555 shell "wpa_cli -i wlan0 add_network"
# Подставь полученный ID (обычно 0 или 1):
adb -s <NEW_IP>:5555 shell "wpa_cli -i wlan0 set_network 0 ssid '\"<SSID>\"'"
adb -s <NEW_IP>:5555 shell "wpa_cli -i wlan0 set_network 0 psk '\"<PASSWORD>\"'"
adb -s <NEW_IP>:5555 shell "wpa_cli -i wlan0 enable_network 0"
adb -s <NEW_IP>:5555 shell "wpa_cli -i wlan0 save_config"
adb -s <NEW_IP>:5555 shell "wpa_cli -i wlan0 reconnect"
```
После этого проверь IP на `wlan0` (`adb -s <NEW_IP>:5555 shell "ifconfig wlan0"`), попроси пользователя выдернуть кабель Ethernet и проверь, что `http://<WIFI_IP>:8090/echo` и `adb connect <WIFI_IP>:5555` работают по Wi-Fi!

### Шаг 3. Закрепить постоянный IP и подключить телевизоры
1. Порекомендуй пользователю закрепить в роутере статический DHCP-адрес за H6 (по MAC `eth0` `E0:76:D0:BA:04:92` или MAC `wlan0` из `ifconfig wlan0`).
2. Выдай пользователю готовый адрес для **Lampa** (*Настройки → TorrServer → Основная ссылка*) на всех телевизорах и приставках в новом доме:
   `http://<H6_IP>:8090`
3. *(Опционально)* Обновление бинарника TorrServer:
   - Скачать свежий `TorrServer-android-arm7` (32-bit ARM) с `https://github.com/YouROK/TorrServer/releases/latest`, залить в `/data/torrserver_srv/torrserver`, выставить `chmod 755` и перезапустить `killall torrserver` (`init` поднимет новый бинарник сам через 1 секунду!).

### Шаг 4. Быстрая диагностика (если что-то спросит пользователь)
- Проверить память и температуру: `adb -s <H6_IP>:5555 shell "cat /proc/meminfo | head -n 3; cat /sys/class/thermal/thermal_zone*/temp"`
- Проверить `wake_lock`: `adb -s <H6_IP>:5555 shell "cat /sys/power/wake_lock | grep h6_torrserver"`
- Изменить настройки кэша TorrServer (через HTTP API): `POST http://<H6_IP>:8090/settings` (оптимально проверено 1-часовым тестом: `CacheSize: 314572800` / 300 МБ, `UseDisk: false`, `DisableUpload: true`, `ConnectionsLimit: 30`, `PreloadCache: 40`, `EnableRutorSearch: false`).
