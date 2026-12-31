# Frontline — Архитектура и дизайн-документ

> **Платформа:** Minecraft `1.20.1` · Forge `47.4.10` · Java `17` · Packwiz `1.1.0`  
> **Рабочий репозиторий:** `C:\work\Frontline` (изолирован от `C:\work\Zombie World`)  
> **Формат:** Военно-политический кооп/PvP на 3 игроков-командиров (3 базы в компактном городе + AI-гарнизоны/отряды)  
> **Статус:** Архитектура v1.0 утверждена — идёт сборка репозитория `C:\work\Frontline`, базового Packwiz и мода `dev.frontline`.

## 0. Утверждённые решения
| Параметр | Решение |
|---|---|
| **3 фракции и дипломатия** | 3 настраиваемые фракции (`alpha` / `beta` / `gamma`, редактируются в `config/frontline-factions.json` и командой `/fl faction rename`), с поддержкой добора участников; названия/правила союзов можно поменять в любой момент. |
| **Стартовая карта** | **Готовая скачанная карта компактного города** (кладётся пользователем в `world/`). `the-lost-cities` **не включается**. |
| **Разрушения (SBW + TaCZ)** | **Гибрид:** в городе взрывы **включены** (`explosion_destroy = true`, `extra_explosion_effect = true`), но **ядра штабов фракций защищены** от разрушения взрывами (внутри `hqCoreRadius` через `ExplosionEvent.Detonate` + защита не-своих) + **автоматические бэкапы мира** (`backup-world.bat` / ротация в `backups/`). |
| **Захват точек** | **5 контрольных точек** (`center`, `depot`, `factory`, `bridge`, `airfield`) с пассивным доходом в казну, топливом для вышек и очками контроля (песочница со счётчиком). |
| **Экономика и техника** | **Гибрид:** физические кредиты (`frontline:credit_*` + кошелёк) + **казна фракции**; заказ техники через **терминал** (с лимитом и КД) или **аирдроп**. |
| **Опциональные моды** | ✅ `SecurityCraft`, декор баз (`Simply Light`, `Handcrafted`, `Refurbished Furniture`) + `fl_atlas_fix.zip`, модуль `audit/*` (Discord/Telegram). ❌ `Create + Copycats+`, ❌ `Open Parties and Claims` (защита штабов встроена в `frontline`). |

---

## 1. Игровой цикл и архитектура систем

```mermaid
flowchart LR
    subgraph HQ["База фракции (1 из 3)"]
        CMD["Командир (игрок)"]
        TOWER["Радиовышка (RadioTower)"]
        DEPOT["Экономика и склад"]
        NPC["Отряды / охрана (Easy NPC)"]
    end

    subgraph CITY["Компактный город (ТВД)"]
        CP["Контрольные точки"]
        CONV["Конвои / аирдропы"]
        VEH["Техника (Superb Warfare)"]
    end

    CMD -->|"Заказы / разведка / статус"| PDA["Военный терминал (КПК)"]
    PDA -->|"Требуется связь"| TOWER
    TOWER -->|"Уничтожение врагом"| JAM["Глушение: заказы, контракты и авиаудар OFF"]
    PDA -->|"Покупка / сбыт"| DEPOT
    DEPOT -->|"Динамические цены"| CP
    CP -->|"Доход / топливо / очки"| DEPOT
    CMD -->|"Маяк + активная вышка"| AIR["Авиаудар A-10 (3D пролёт)"]
    AIR -->|"Удар по базе/технике/точке"| CP
    CITY -->|"Патрули и контракты"| NPC
```

### Ключевые отличия от `Zombie World`
1. **Нет зомби-выживания и PvE-апокалипсиса:** вырезаем `the-hordes`, `zombies-plus-frenzied-horde`, `mutant-monsters`, `alexs-mobs`, `extra-gore`, `zombie-infection-vaccine`, `scaling-mobs`, `coroutil`, `bad-mobs`, `enhanced-celestials`, `serene-seasons` (опционально) и весь мусор из `Cursed Walking`.
2. **3 равноправные фракции игроков вместо NPC-фракций-работодателей:** фракция привязана к команде командира (`UUID` владельца + список участников на случай расширения состава).
3. **Стратегическая связка «Радиовышка ↔ Терминал ↔ Авиаудар»:** в `Zombie World` вышки были простым радиусом доставки и защищались от ломания не-креативом. В `Frontline` вышка — **уязвимый командный объект**: её разрушение/подрыв лишает фракцию заказов с терминала, контрактов/указаний и авиаударов до восстановления.
4. **Конфликт вокруг компактного города:** быстрый контакт между тремя базами, понятные маршруты для техники (танки/БМП/грузовики) и зоны для вертолётов/A-10.

---

## 2. Структура репозитория `C:\work\Frontline`

```text
C:\work\Frontline\
├── pack.toml                       # packwiz:1.1.0 (MC 1.20.1, Forge 47.4.10)
├── index.toml
├── .packwizignore
├── .gitignore
├── .gitattributes
├── setup-server.bat                # Идемпотентная установка Forge + packwiz -g -s server
├── start-server.bat                # Автосинхронизация + defaultconfigs -> world/serverconfig
├── setup-client.bat                # Установка/обновление клиентского инстанса
├── README.md
├── docs\
│   └── ARCHITECTURE.md             # Синхронная копия этого документа
├── mods\                           # *.pw.toml (только проверенные и нужные моды)
├── mods-src\
│   └── frontline\                  # ForgeGradle 6.0.54, Java 17, official mappings
│       ├── build.gradle
│       ├── gradle.properties
│       ├── settings.gradle
│       ├── gradlew / gradlew.bat
│       └── src\main\...
├── config\
│   ├── item_obliterator.json5      # Точные ID стволов SBW (hashmap = true, БЕЗ regex!)
│   ├── tacz-common.toml            # DefaultPackDebug = false
│   ├── frontline-*.json            # Экономика, терминал, вышки, контракты, отряды, зоны
│   └── openloader\resources\
│       └── fl_atlas_fix.zip        # Пережатие 256–2048px -> 128px (AMD Renoir 8192)
├── defaultconfigs\
│   └── superbwarfare-server.toml   # explosion_destroy + extra_explosion_effect (по решению!)
├── tacz\
│   └── tacz-pre.toml               # DefaultPackDebug = false (авто-распаковка lradd)
├── kubejs\
│   └── data\frontline\recipes\gun\ # Кастомные рецепты TaCZ/lradd класть ТОЛЬКО сюда
└── server-assets\                  # Пресеты Easy NPC, схемы баз/точек (после утверждения карты)
```

> [!NOTE]
> В `Zombie World` скрипт `setup-server.bat` генерировал `start-server.bat` при первом запуске (с маркером синхронизации `defaultconfigs -> world\serverconfig`). В `Frontline` держим **оба** файла (`setup-server.bat` и `start-server.bat`) прямо в репозитории, переведя все маркеры и заголовки на `FL_*` / `Frontline`.

---

## 3. Архитектура нового мода `frontline` (`dev.frontline`)

Сборка: **ForgeGradle `6.0.54`**, Java `17`, Forge `1.20.1-47.4.10`, mappings `official`, `reobfJar`, `reproducibleFileOrder = true`, `preserveFileTimestamps = false`.  
`compileOnly`: `maven.modrinth:xaeros-world-map:ATTRzxT3` (версия `1.39.12`).

### Структура пакетов и карта переноса из `C:\work\Zombie World`

| Пакет `dev.frontline.*` | Источник в `dev.zombieworld.*` | Действие | Что меняем под `Frontline` |
|---|---|---|---|
| `core/` | `ZombieWorld.java`, `ModCreativeTab.java`, `CurrencyItems.java` | Перенос + переименование | Mod ID `frontline`, нейтральная военная валюта (кредиты / догтеги / вексели — уточнить) |
| `factions/` | `factions/*` (`Faction`, `FactionData`, `FactionCommands`, `TrustTier`) | **Полная переработка** | 3 фракции игроков вместо NPC-фракций: цвет, флаг/префикс, спавн/штаб, состав участников, дипломатия (война / перемирие / союз), очки контроля |
| `radio/` | `blocks/RadioTowerBlock.java`, `blocks/RadioTowerData.java` | Перенос + расширение | Привязка вышки к **фракции** (а не только к UUID игрока); **разрушаемость взрывами/огнём** в режиме войны (убираем жёсткий `protectNonCreativeBreak` либо переводим в настраиваемый флаг); HP/броня вышки; API `hasSignal(factionId, pos)` для терминала и авиаудара; убрать хардкод `mcore:steel_ingot` / `mcore:titanium_ingot` / `kubejs:circuit_board` в конфиг |
| `terminal/` | `pda/PdaManager.java`, `pda/MarketCatalog.java`, `items/PdaItem.java`, `client/PdaScreen.java`, `client/ClientPda.java` | Перенос + редизайн | Военный терминал фракции: статус своей/засвеченных вражеских вышек, контроль точек, баланс казны, заказы снабжения/техники, лог радиоперехвата (без зомби-событий); блокировка функций при заглушенной вышке |
| `airstrike/` | `abilities/AirstrikeManager.java`, `abilities/AbilityManager.java`, `abilities/SuperbWarfareCompatibility.java`, `items/AirstrikeBeaconItem.java` | Перенос + адаптация | Сохраняем 3D пролёт `superbwarfare:a_10a`, 7 ковровых бомб, тайминги и КД. **Добавляем:** проверку активной радиовышки фракции, учёт friendly-fire/PvP, отказ от `ZoneManager` / `FactionNpcs` в пользу `frontline` зон и политических правил. `SuperbWarfareCompatibility` читает конфиг `frontline` вместо принудительного `false` |
| `economy/` | `economy/MarketEconomy.java`, `shop/ShopManager.java`, `shop/ShopCatalog.java`, `client/ShopScreen.java`, `client/ClientShop.java` | Перенос + адаптация | Динамические цены на ресурсы/боеприпасы/технику; казна фракции vs личный кошелёк; зависимость каталога от удержания контрольных точек и статуса радиовышки |
| `contracts/` | `quests/ContractManager.java`, `client/ContractScreen.java` | Перенос + переработка | Военные приказы/задачи вместо квестов выживания: захват/удержание точки, уничтожение вышки, сопровождение/перехват конвоя, ликвидация техники/отряда |
| `skills/` | `skills/*` (`SkillBranch`, `SkillCombat`, `SkillMedicine`, `SkillAllies`, `Skills`, `SkillsData`), `client/SkillsScreen.java`, `items/SpecResetTokenItem.java` | Перенос + ребаланс | 4 взаимоисключающие ветки: **Штурмовик**, **Разведчик** (с меткой `V`), **Медик**, **Инженер** (ремонт вышек/техники, расширение радиуса связи, бонус к строительству/контрактам) |
| `zones/` | `zones/*`, `client/XaeroWorldMapZones.java`, `client/ZoneBannerOverlay.java`, `client/EventHudOverlay.java`, `client/ClientZones.java`, `client/ClientEventWaypoints.java`, `client/EventColors.java` | Перенос + адаптация | Окрашивание чанков баз 3 фракций, спорных/захваченных контрольных точек и зон радиопокрытия на Xaero World Map (не забываем формат `0xBB_GG_RR_AA`!). Поддержка измерения города или Overworld |
| `squads/` | `patrols/EasyNpcSpawner.java`, `patrols/PatrolManager.java`, `patrols/PatrolConfig.java` | Перенос + адаптация | Переиспользуем reflection-обёртку над Easy NPC `7.18.0` (`PresetHandler`, `setFactionName`, `removeNPC` от раздувания бэкапов). Команды и терминал для заказа/размещения охраны, патрулей и штурмовых отрядов фракции |
| `blocks/` | `ModBlocks.java`, `AirdropCrateBlock*`, `EventCrateBlock*`, `SirenBoxBlock.java` | Выборочно | Берём `RadioTowerBlock`, `SirenBoxBlock` (сирена тревоги на базе!), `AirdropCrateBlock` (сброс снабжения/техники). Сейфы `Vault*` — опционально под бункеры/оружейки |
| `net/` | `net/ModNetwork.java` и пакеты `Sync*` / `*ActionPacket` | Перенос + очистка | Перевести на `frontline:main`, синхронизация фракций, вышек, точек, терминала, контрактов, специализаций и меток разведчика |
| `audit/` | `audit/*` (Discord/Telegram webhook) | Опционально | Полезно оставить для выделенного сервера (логи старта/стопа, смены gamemode, критических админ-команд) |

### Что НЕ переносим из `Zombie World`
- `loot/*` (автолут диких сундуков города с зомби-тирами) — либо не нужен, либо заменяется точками снабжения.
- `events/Skirmish.java`, кровавые волны (`horde`), `EventRewards` с зомби-репутацией.
- `factions/FactionNpcs.java` (хардкод «Оплот / Кордон / Стервятники / Чёрный Рассвет»).
- Привязки к `mcore`, `create_netherless`, `alexsmobs`, `mutantmonsters` и `zombieworld:city`.

---

## 4. Состав модов (черновой стек на проверенных версиях)

Все версии ниже подтверждены из `C:\work\Zombie World\mods\*.pw.toml`.

### Ядро боя, техники и NPC
| Мод | Файл / версия из `Zombie World` | Side | Роль |
|---|---|---|---|
| **Frontline** (наш) | `frontline-0.1.0.jar` | `both` | Фракции, вышки, терминал, авиаудары, экономика, точки, специализации |
| **Superb Warfare** | `superbwarfare-0.8.9.2-mc1.20.1-65d985a64-all.jar` | `both` | Танки, БМП, вертолёты, A-10, дроны, радары, ПТРК/ПЗРК |
| **TaCZ** | `tacz-forge-1.20.1-1.2.0-hotfix2.jar` | `both` | Основное стрелковое оружие |
| **LesRaisins Append Pack** | `lradd-1.20.1-0.3.0.jar` | `both` | 76 доп. стволов (автораспаковка через `DefaultPackDebug = false`) |
| **Easy NPC: Core** | `easy_npc-forge-1.20.1-7.18.0.jar` | `both` | Отряды, охрана, патрули, озвучка |
| **Easy NPC: Config UI** | `easy_npc_config_ui-forge-1.20.1-7.18.0.jar` | `both` | Настройка пресетов NPC |
| **Easy NPC TACZ** | `easynpc_tacz-1.1.0.jar` *(CurseForge)* | `both` | Оружие TaCZ в руках NPC |
| **Marbled's Arsenal** | `marbledsarsenal-1.20.1forge-2.4.0.0.jar` | `both` | Военная броня/экипировка |
| **Marbled's First Aid** | `marbledsfirstaid-1.20.1forge-1.2.0.0.jar` | `both` | Военная медицина (синергия с веткой Медика) |
| **Binoculars** | `binocularsmod-1.02.jar` | `both` | Бинокль для разведки |
| **Just Barricades** | `just_barricades-1.0.0.jar` | `both` | Фортификации, мешки с песком, заграждения |
| **SecurityCraft** | `[1.20.1] SecurityCraft v1.10.0.1.jar` | `both` | Камеры, двери с код-панелью, оборона баз |

### Карта, UI, управление сборкой и базы
| Мод | Файл / версия | Side | Роль |
|---|---|---|---|
| **Xaero's World Map** | `XaerosWorldMap_1.39.12_Forge_1.20.jar` | `both` | Тактическая карта с окраской зон (`frontline`) |
| **Xaero's Minimap (Fair Play)** | `Xaeros_Minimap_FP24.2.0_Forge_1.20.jar` | `both` | Миникарта |
| **Open Parties and Claims** | `open-parties-and-claims-forge-1.20.1-0.27.5.jar` | `both` | Опционально: если приваты баз делаем через OPAC |
| **FTB Teams / Library** | `ftb-teams-forge-2001.3.2.jar` | `both` | Опционально: если не ограничиваемся встроенными командами `frontline` |
| **KubeJS + Rhino + Architectury** | `2001.6.5-build.16` / `2001.2.3-build.10` / `9.2.14` | `both` | Рецепты `kubejs/data/<ns>/recipes/gun/` и склейка |
| **OpenLoader** | `OpenLoader-Forge-1.20.1-19.0.5.jar` | `both` | Подгрузка `fl_atlas_fix.zip` и ресурспаков |
| **Item Obliterator** | `Item-Obliterator-NeoForge-MC1.20.1-2.3.1.jar` | `both` | Вырезание ручных стволов Superb Warfare |
| **WorldEdit** | `worldedit-mod-7.2.15.jar` | **`server`** | Подготовка карты/города (**строго server-side!**) |
| **The Lost Cities** | `lostcities-1.20-7.4.11.jar` | `both` | *Опционально*, если выберем процедурный город вместо готовой карты |
| **Create + Copycats+** | `create-1.20.1-6.0.8.jar` / `copycats-3.0.7` | `both` | *Опционально*: логистика/инженерия/индустриальная база |
| **Simply Light / Handcrafted / Refurbished Furniture** | `1.4.6` / `3.0.6` / `1.0.20` | `both` | *Опционально*: декор штабов (учитывать атлас 8192!) |
| **Sophisticated Backpacks + Core** | `3.23.17.1246` / `1.2.60.987` | `both` | Рюкзаки для снабжения и рейдов |
| **Corpse** | `corpse-forge-1.20.1-1.0.23.jar` | `both` | Лут с погибших бойцов (вместо ванильного разброса) |
| **JEI + Jade** | `15.20.0.112` / `11.13.2` | `both` | Рецепты и инфо о блоках |
| **Curios / GeckoLib / PlayerAnimator / Cloth Config** | `5.14.1` / `4.8.3` / `1.0.2-rc1` / `11.1.136` | `both` | Зависимости |

### Оптимизация, сеть и отладка
- **Both:** `modernfix` (`5.27.51`), `ferritecore` (`6.0.1`), `packetfixer` (`3.3.1`), `spark` (`1.10.53`).
- **Client:** `embeddium` (`0.3.31`), `oculus` (`1.8.0`), `immediatelyfast` (`1.5.4`), `entityculling` (`1.9.5`), `sound-physics-remastered` (`1.4.10`).

### Жёстко запрещённые моды
- ❌ `watut`
- ❌ `immersive_aircraft`
- ❌ `vc_gliders` / `gliders`
- ❌ Клиентский `worldedit` (только `side = "server"` из-за конфликта `org.mozilla` с клиентским `musictriggers`; держим правило сразу как стандарт).

> [!IMPORTANT]
> **Проверка под Linux AMD Radeon Renoir (8192 atlas limit):** при добавлении любых новых модов с крупным декором/оружием (256–2048px текстуры) прогонять пережатие в `config/openloader/resources/fl_atlas_fix.zip` до 128px, чтобы не ловить `StitcherException`.

---

## 5. Обязательные технические фиксы (закладываем в день 1)

1. **`tacz/tacz-pre.toml` и `config/tacz-common.toml`:** `DefaultPackDebug = false` — автоматическая распаковка `lradd_default_gun` (76 стволов LesRaisins). Все кастомные рецепты стволов класть **только** в `kubejs/data/<ns>/recipes/gun/`.
2. **`config/item_obliterator.json5`:** `"use_hashmap_optimizations": true` → **только точные ID, никаких regex (`!...`)!**
   - Удаляем ручные стволы, чертежи и стрелковые патроны SBW (база берётся из проверенного списка в `Zombie World`).
   - **Оставляем:** `superbwarfare:rpg`, `superbwarfare:javelin`, `superbwarfare:igla_9k38`, `superbwarfare:m_79`, всю технику, дроны, радары, турели и их боеприпасы.
   - *(При сборке отдельно сверим `superbwarfare:heavy_ammo` и патроны к пулемётам техники, чтобы не сломать перезарядку танков/БМП и гранатомётов!)*
3. **Запрет `.NET ZipFile` для правки `.jar`:** любые изменения JAR только через пересборку Gradle (`./gradlew build --no-daemon`), иначе ломается `JarInputStream` (EXT descriptor → `ZipException`).
4. **Superb Warfare explosions:** в `defaultconfigs/superbwarfare-server.toml` контролируются **два** ключа:
   - `explosion.explosion_destroy`
   - `explosion.extra_explosion_effect`  
   *(В `Zombie World` оба принудительно глушились в `SuperbWarfareCompatibility.java`; в `Frontline` поведение настраиваем по твоему решению о разрушаемости.)*
5. **Синхронизация `defaultconfigs → world/serverconfig`:** в `start-server.bat` сохраняем блок проверки недостающих файлов из `defaultconfigs/`.
6. **Сеть / Tailscale:** держим на примете `packetfixer` и при уходе Tailscale в DERP relay — проброс UDP `41641` либо лёгкий VPS/Relay на этапе тестирования.

---

## 6. Разделение работы (Архитектура vs Codex)

| Зона ответственности | Кто выполняет |
|---|---|
| Архитектура, код мода `frontline` (Java 17 / ForgeGradle), конфиги, `item_obliterator`, KubeJS, Packwiz | **Этот чат** |
| Тяжёлые прогоны и smoke-тесты на выделенном Forge 47.4.10, проверка логов, регрессия с TaCZ/SBW/EasyNPC, Linux atlas-тест | **Чат Codex** |


---

## 7. Статус сборки v0.2.0 (готово к первому smoke-тесту Codex)

- **Мод:** `mods/frontline-0.2.0.jar` (ForgeGradle `6.0.54`, `reobfJar`, собран без ошибок).
- **Всего модов в `mods/`:** `68` (включая `sbw-npc.pw.toml` и `sbw-npc-squads.pw.toml`).
- **Фракции:** `zk` (Западный Корпус `ЗК`), `vf` (Восточный Фронт `ВФ`), `sd` (Свободный Дивизион `СД`), `garrison7` (Гарнизон-7 `Г-7`, AI-only, владеет 5 точками со старта).
- **Добавленные аддоны дронов / РЭБ / ПВО / техники / NPC:**
  - `[SBW] NPC Squads` (`sbwnpc-1.0.0-beta1-mc1.20.1-forge.jar`) — экипажи танков/вертолётов/миномётов/отряды.
  - `[SBW]NPCs` (`sbw_npc-1.2.jar`) — враждебные NPC с ПТРК и техникой.
  - `[SBW] Skyfront` (`skyfront-1.20.1-1.6.0.jar`) — Mavic 3 Pro/3T, FPV, перехватчики P1-SUN, Молния, Shahed-136/238, сирены, радар, РЭБ.
  - `[SBW] Electronic Warfare` (`sbw_ew_addon-1.1.1+1.20.1.jar`) — глушилки/РЭБ.
  - `[SBW] Advanced CIWS` (`SBW-Advanced-CIWS-Forge-1.20.1-SBW-0.8.9-final-v1.0.8-.jar`) — ПВО/ЗАК.
  - `[SBW] Drone HUD++` (`superbwarfaredronehud-1.20.1-forge-2.2.jar`).
  - `AshVehicle` (`ashvehicle-1.20.1-4.6-8.9.jar`) — T-90, M1A2 Abrams, Su-34, MiG-29, F-22, B-2.
  - `[SBW] Vintage Vehicle Pack` (`vvp-alpha-beta-1.20.1-0.2.1.jar`) — BTR-80, Stryker, Mi-24, AH-1, F-35.
  - `SmartBrainLib` (`1.15`, зависимость для `[SBW] NPC Squads`).
- **Убранные моды:** `LootJS`, `Let Me Despawn`, `Almanac Lib`.
- **Намеренно НЕ добавлены:** `[TaCZ/SBW] Combined Arms` (97.8 MB + требует `Simple Enemy`, конфликт концепта с Easy NPC/Гарнизоном-7).
- **Ручной шаг (CurseForge-only):** при необходимости докачать **`[SBW] NPCs`** и **`[SBW] NPC Squads`** с CurseForge.

### Чеклист smoke-теста для Codex (Forge 1.20.1-47.4.10)
1. Чистый старт выделенного сервера с `mods/` из `C:\work\Frontline`: проверить зависимости (`geckolib 4.8.6`, `xaeros-world-map 1.39.12` + `vvp 0.2.1`, `skyfront`, `sbw_ew_addon`, `SBW-Advanced-CIWS`).
2. Проверить отсутствие конфликтов РЭБ/сущностей между `skyfront` и `sbw_ew_addon`.
3. Проверить, что `lradd_default_gun` распаковался (`DefaultPackDebug = false`).
4. Проверить, что взрывы SBW / шахедов ломают блоки **в городе**, но **НЕ ломают** блоки внутри радиуса `/fl faction sethq zk 64` (и при этом наносят урон по HP радиовышке `frontline:radio_tower`).
5. Проверить реальные ID техники в `superbwarfare` / `ashvehicle` / `vvp` для расширения каталога `TerminalManager` (сейчас там базовые `superbwarfare:truck`, `superbwarfare:lav_150`).
6. Проверить размер текстурного атласа на Linux AMD Radeon Renoir (лимит `8192`) после добавления `Skyfront` + `AshVehicle` + `VVP` — при `StitcherException` дожать новые крупные текстуры в `config/openloader/resources/fl_atlas_fix.zip`.


---

## 8. Дорожная карта после smoke-теста: Визуал/Звук и Модуль защиты

### Ветка «Визуал и ощущения боя» (проверенные кандидаты 1.20.1 Forge)
- **Кровь:** `Blood Bits` / `Blood Bits: Flow` (CurseForge) *или* проверенный в `Zombie World` `Extra Gore` (`extragore-1.20.1-5.2.3.1.jar`).
- **Контузия, звон в ушах, кровь на экране:** `EnhancedVisuals` `1.8.2` (`client`, проверен в `ZW`, требует `CreativeCore` `2.12.35`).
- **Тряска и инерция камеры при беге/взрывах:** `Camera Overhaul` *(проверить точную сборку под `1.20.1`, не брать `1.20.4`!).*
- **Наклоны и тактические движения с оружием TaCZ:** `TACtical Movement` (`tacmove-1.3.0-forge-1.20.1.jar`, `0.1 MB`, проверить `gedNE4y2` dep).
- **Крутые взрывы и ударные волны:** `Explosive Enhancement: Reforged` `1.1.0` (`both`, проверен в `ZW`).
- **Звуки окружения:** `AmbientSounds` (`client`, `~52 MB`, проверен в `ZW`, требует `CreativeCore`) + `Better Block Sounds` `0.1.3` (`client`, проверен в `ZW`) + `Sound Physics Remastered` *(уже стоит!)*.

### Ветка «Модуль защиты и фортификаций»
- *(Уже стоят)*: `SecurityCraft v1.10.0.1`, `Just Barricades 1.0.0`, `[SBW] Advanced CIWS 1.0.8`, `[SBW] Electronic Warfare 1.1.1`.
- **К добавлению:**
  - `Simply Traps` `1.7` (`both`, проверен в `ZW`) — колючая проволока, колья, шипы для периметра.
  - `TACZ Turrets` `4.7.0` (`2.6 MB`, требует `Architectury` + `TaCZ` — оба уже стоят!) — автоматические турели для обороны баз и точек.
  - *(Опционально)* `MalisisDoors Reborn` (CurseForge) — тяжёлые гермодвери для бункеров.


---

## 9. Снимок v0.3.1 (готово к повторному smoke-тесту Codex)

- **Мод:** `mods/frontline-0.3.1.jar` (222 KB, ForgeGradle `reobfJar`).
- **Сборка:** **`80` модов**, **`92` записи** в `index.toml` (`/skins/` исключён в `.packwizignore`).
- **Ключевые правки после 1-го smoke-теста:**
  - Зафиксирована ветка **`SBW 0.8.9.2` + `AshVehicle` + `Skyfront` (`skyfront:reb`) + `Advanced CIWS` + 3 NPC-мода**.
  - Удалены конфликтующие `VVP 0.2.1` и `EW 1.1.1`.
  - Добавлены зависимости `mobs-tacz`, `neurolib`, `necronomicon`, `baguettelib`.
  - В `config/item_obliterator.json5` возвращены `rifle_ammo` / `rifle_ammo_box` для пулемётов техники.
  - В `defaultconfigs/superbwarfare-server.toml` и `frontline-factions.json` выставлено `extra_explosion_effect = false` (фикс обхода защиты штабов C4/RPG).
  - Добавлены визуал/звук/броня/защита: `CreativeCore`, `EnhancedVisuals`, `Explosive Enhancement: Reforged`, `AmbientSounds`, `Better Block Sounds`, `Blood Bits: Flow`, `TACtical Movement`, `Simply Traps`, `TACZ Turrets`, `LesRaisins Armor`.
  - Терминал обновлён до **25 проверенных позиций** (`Tier 1 → 4`, прокрутка, включая `F-22`, `F-35A`, `Су-34`, `ТОС-1А`, `Т-90А`, `M1A2`, `Панцирь`, `Ми-28`, `FPV`, `тепловизор`, `Shahed`, `РЭБ`, `Град`, `A-10`).
  - Добавлены `RegenerationManager` (`/flregen`), `GradBarrageManager` (`frontline:grad_beacon`), `TechManager` (`/fltech`).
- **Скины с лентами фракций:** `144` готовых PNG (`36 × 4`) в `server-assets/skins/{zk,vf,sd,garrison7}/` (оригиналы в `skins/` не тронуты; синий/красный/зелёный/янтарный скотч на базовом и overlay-слоях рукавов).

- **Итог повторного smoke-теста v0.3.2 (`C:\work\fl-server-test\frontline-0.3.2`): ЗЕЛЁНЫЙ ✅**
  - `CustomExplosionMixin` применился без `WARN`/`ERROR`.
  - `C4` и `RPG` (`explosion_destroy=true`, `extra_explosion_effect=false`): внутри штаба `zk` (`r=64`) блоки целы, HP вышек `1000 → 681 / 682`; вне штаба (`X=128`) блоки разрушены, `/flregen status`: `0 → 73 → 74` (все записи вне штаба).
  - `g7_rifleman → garrison7` и `zk_guard → zk` заспавнились; все 6 `SkinData.UUID` совпали с PNG-скинами.
  - Креатив-заказы `F-22` / `Т-90А` выдали технику без списания (`12 500` кр. не изменились).
