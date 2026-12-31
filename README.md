# Frontline (MC 1.20.1 / Forge 47.4.10)

Кооп/PvP военно-политическая сборка для 3 игроков-командиров в компактном городе:
**Superb Warfare** + **TaCZ 1.2.0-hotfix2** + **LesRaisins (lradd)** + **Easy NPC** + кастомный мод **`frontline`**.

## Быстрый старт сервера (Windows)
1. Установите **Java 17 (Temurin x64)**.
2. Положите готовую карту компактного города в папку `world/` (рядом со скриптами).
3. Укажите URL вашего `pack.toml` в `setup-server.bat` и `start-server.bat` (переменная `PACK_URL`).
4. Запустите `setup-server.bat` — он скачает `packwiz-installer-bootstrap.jar`, установит Forge `1.20.1-47.4.10`, создаст `user_jvm_args.txt`, `eula.txt`, `server.properties` и синхронизирует серверную сборку (`-g -s server`).
5. Для запуска используйте `start-server.bat` (перед стартом автоматически делает ротируемый бэкап `world/` через `backup-world.bat` и синхронизирует недостающие файлы из `defaultconfigs/` в `world/serverconfig/`).

## Сборка мода `frontline`
Никогда не патчите `.jar` через `.NET ZipFile`! Всегда собирайте через Gradle на Java 17:
```powershell
cd mods-src\frontline
.\gradlew.bat build --no-daemon
```
Готовый JAR (`build/libs/frontline-0.1.0.jar`) копируется в `mods/`, после чего нужно выполнить:
```powershell
packwiz refresh
```

## Обязательные технические правила
- `tacz/tacz-pre.toml` и `config/tacz-common.toml`: `DefaultPackDebug = false` (распаковка `lradd_default_gun`).
- Кастомные рецепты стволов TaCZ/lradd класть только в `kubejs/data/<ns>/recipes/gun/`.
- `config/item_obliterator.json5`: `use_hashmap_optimizations: true` — **только точные ID, без regex**.
- `worldedit`: строго `side = "server"`.
- НЕ ставить: `watut`, `immersive_aircraft`, `vc_gliders`.
- На Linux AMD Radeon Renoir (лимит атласа 8192) следите за `config/openloader/resources/fl_atlas_fix.zip`.
- Настройка аудита сервера (Discord/Telegram): `flaudit set <webhook_or_token> [chat_id]` из консоли сервера или RCON.

Подробная архитектура — в [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).
