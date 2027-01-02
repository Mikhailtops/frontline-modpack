# Frontline — План развития `0.15.0` → `0.17.0` и промпты для Codex

## 0. Что уже сделано (`7c1b0b3` + `0.14.1` — 109 модов в сборке)

В `origin/main` добавлены и проиндексированы через Packwiz **две пачки модов** (проверены зависимости, без конфликтов с `GeckoLib 4.8.3`, `tacz_turrets 4.4.0`, `XaerosWorldMap 1.39.12` и без тяжёлых блочных текстур под лимит атласа `8192` на Linux AMD Radeon Renoir). Всего в `mods/`: **109 модов** (`108 .pw.toml` + `frontline-0.14.1.jar`).

### Пачка 1 (`7c1b0b3`, 11 модов):

| Мод | Файл | Зачем нужен |
|---|---|---|
| **Sophisticated Storage** | `sophisticatedstorage-1.20.1-1.3.44.1157.jar` | Улучшаемые сундуки/бочки/склады базы в пару к `Sophisticated Backpacks` (совместим с установленным `sophisticated-core 1.2.60.987`) |
| **Macaw's Doors** | `mcw-doors-1.1.5-mc1.20.1forge.jar` | Ангарные, металлические, раздвижные и укрепительные ворота/двери |
| **Macaw's Fences and Walls** | `mcw-mcwfences-1.2.1-mc1.20.1forge.jar` | Заборы, стены, укреплённые ограждения для баз и блокпостов |
| **Macaw's Bridges** | `mcw-bridges-3.1.2-mc1.20.1forge.jar` | Мосты (металлические, каменные, верёвочные) для тактической логистики |
| **'Dustrial Decor** | `DustrialDecor-1.3.5-1.20.jar` | Листовой металл, сетка-рабица, гофрожелезо, промзона/бункер |
| **More Concrete** | `moreconcrete-1.4.7-1.20.1.jar` | Бетонные блоки, плиты, лестницы и стены разных оттенков |
| **Architect's Palette** | `Architects-Palette-1.20.1-1.3.6.1.jar` | Архитектурные/промышленные акценты и отделка баз |
| **[TaCZ] Tactical Breaching** | `tacz_tactical_breaching-forge-1.20.1-1.0.5.jar` | Выбивание дверей/стёкол, флешки, осколочные гранаты, дым, бронепластины, противогаз/фильтры, **наручники** для пленных |
| **Simple Night Vision Goggles** | `Night Vision V2-1.20.1.jar` | ПНВ в слот `Curios head` (не занимает слот шлема; `32 KB`, без `GeckoLib`) |
| **Ping Wheel** | `Ping-Wheel-1.13.1-forge-1.20.1.jar` | 3D-метки/пинги в мире для команды (отлично работает без войса) |
| **Comforts** | `comforts-forge-6.4.0+1.20.1.jar` | Полевые спальники для вылазок (не сбивают точку респавна в штабе) |

### Пачка 2 (`0.14.1`, 8 модов + 7 лёгких библиотек):

| Мод | Файл | Зачем нужен |
|---|---|---|
| **Supplementaries** (+ `Moonlight Lib`) | `supplementaries-1.20-3.1.45-forge.jar` | Флаги, указатели, сейфы, громкоговорители, верёвки, фонари, доски объявлений |
| **Rechiseled** (+ `SuperMartijn642 Core/Config`, `Fusion`) | `rechiseled-1.3.0-forge-mc1.20.1.jar` | Десятки вариаций бетона, стали и камня (`693` 16×16 текстуры, `0` ≥256px) |
| **RyoamicLights** (+ `ObsidianUI`) | `RyoamicLights-forge-0.2.3+mc1.20.1.jar` | Динамический свет для `Embeddium`/`Oculus` (фонарики, фары, взрывы) |
| **Daffa's Arsenal (TaCZ)** | `daffas_arsenal-4.0.1.jar` | Крупный оружейный пак для `TaCZ 1.2.0-hotfix2` (`tacz[1.1.5,]`, `24 MB`, 0 тяжёлых блок-текстур) |
| **Better Third Person** | `BetterThirdPerson-Forge-1.20-1.9.0.jar` | Свободная камера от 3-го лица в бою и укрытиях |
| **Item Borders** (+ `Iceberg`, `Prism`) | `ItemBorders-1.20.1-forge-1.2.2.jar` | Цветные рамки редкости предметов |
| **Legendary Tooltips** | `LegendaryTooltips-1.20.1-forge-1.4.5.jar` | Премиум-оформление всплывающих подсказок предметов |
| **Advancement Plaques** | `AdvancementPlaques-1.20.1-forge-1.6.9.jar` | Стильные плашки достижений |

### `Frontline 0.14.1` — клавиши v2 и настройка клиента

- `KeybindPreset.java` пересобран на `frontline-keybinds-v2.applied` с поддержкой `KeyModifier`:
  - `MMB` — 3D-пинг (`Ping Wheel`) и сортировка склада (`Sophisticated Storage`) внутри GUI; `F9` — настройки пингов;
  - `Shift+R` — устранить клин оружия (`TaCZ Tactical Breaching`);
  - `[` — фонарик (`TaCZ Tactical Breaching`).
- Автонастройка базовых опций Minecraft **один раз при первом запуске** (`autoJump=false`, `bobView=false`, `pauseOnLostFocus=false`, `skipMultiplayerWarning=true`, `renderDistance≤10`, `simulationDistance≤8`, `mipmapLevels=2`, `vsync=false`, `maxFps=120`, музыка `≤15%`).
- В **главном меню (`FrontlineTitleScreen`)** и в **`ManualScreen` (вкладка `КЛАВИШИ`)** добавлены кнопки **`КЛАВИШИ FRONTLINE V2`** (применить) и **`СБРОС`** (сбросить к дефолту), плюс `/flkeys apply|reset`.

**Осознанно НЕ добавляли:** `Lootr`, `Simple Voice Chat`, `Create`, `FramedBlocks`, `Macaw's Roofs/Trapdoors`, `Farmer's Delight`, `Waystones`, `Carry On`, `vision-goggles` (требовал `GeckoLib 4.8.4` поверх зафиксированного `4.8.3`).

**Примечание по текстурам:** 0 тяжёлых неанимированных блочных текстур ≥ 256px во всех 26 добавленных jar (`Supplementaries` — только `16×6400` полосы анимации `lumisene`; `Architect's Palette` — только `16×512` огонь; `Tactical Breaching` и `Night Vision V2` — только `entity`/`gui`/`screens`).

---

## Общие жёсткие правила для всех промптов Codex

- Проект: `C:\work\Frontline` (`origin/main` после `7c1b0b3`).
- **ЗАПРЕЩЕНО** трогать `C:\work\Zombie World` (read-only).
- **ЗАПРЕЩЕНО** патчить `.jar` через `.NET ZipFile` — только Gradle (`.\gradlew.bat build --no-daemon`, `JAVA_HOME=C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot`).
- **НЕ ЛОМАТЬ** фиксации версий: `GeckoLib 4.8.3`, `tacz_turrets 4.4.0`, `XaerosWorldMap 1.39.12`, `sophisticated-core 1.2.60.987`, `sophisticated-backpacks 3.23.17.1246`, `sophisticated-storage 1.3.44.1157`.
- **НЕ ДОБАВЛЯТЬ** в Git/Packwiz `frontlinesetup.bat` и `/graphify-out/`.
- **Инварианты:** `tacz/tacz-pre.toml` и `config/tacz-common.toml` (`DefaultPackDebug = false`), `config/item_obliterator.json5` (`use_hashmap_optimizations: true`, только точные ID без regex), `fl_atlas_fix.zip` сохранять.
- **Стиль UI:** использовать существующую тему `TacUi` (`dev.frontline.client.TacUi`).
- После каждого этапа: поднять версию, `./gradlew build --no-daemon`, обновить `mods/frontline-<ver>.jar`, `packwiz refresh`, smoke-тест на `C:\work\fl-server-test`, `git commit`, `git push origin main`.

---

## Промпт 1 для Codex — `Frontline 0.15.0` (Раздельные GUI + Скупка + Контракты + HUD + smoke-тест новых модов)

```text
Проект: Frontline (C:\work\Frontline, актуальный origin/main — после коммита 7c1b0b3 с 11 новыми модами).
СТРОГО: C:\work\Zombie World не трогать; без .NET ZipFile (только .\gradlew.bat build --no-daemon); не ломать фиксации версий (GeckoLib 4.8.3, tacz_turrets 4.4.0, XaerosWorldMap 1.39.12, sophisticated-core 1.2.60.987, sophisticated-backpacks 3.23.17.1246, sophisticated-storage 1.3.44.1157); не добавлять в git/packwiz frontlinesetup.bat и /graphify-out/.

ЗАДАЧА: Выпустить frontline-0.15.0.jar — разделить все игровые ситуации по отдельным удобным GUI (в стиле TacUi), добавить рабочий экран скупки, доску контрактов, лёгкий полевой HUD и проверить в smoke-тесте все 11 новых модов из коммита 7c1b0b3.

1. Smoke-тест совместимости всех 19 новых модов (+7 библиотек) и Frontline 0.14.1 на C:\work\fl-server-test (СЕРВЕР + проверка конфигов):
   - Запусти сервер со всеми новыми модами (Пачка 1: Sophisticated Storage 1.3.44.1157, Macaw's Doors/Fences/Bridges, 'Dustrial Decor, More Concrete, Architect's Palette, TaCZ Tactical Breaching 1.0.5, Simple Night Vision Goggles, Ping Wheel, Comforts; Пачка 2: Supplementaries + Moonlight, Rechiseled + SuperMartijn642 Core/Config + Fusion, RyoamicLights + ObsidianUI, Daffa's Arsenal 4.0.1, Better Third Person, Item Borders + Iceberg + Prism, Legendary Tooltips, Advancement Plaques).
   - Проверь логи на отсутствие ошибок/конфликтов версий с sophisticated-core 1.2.60.987, TaCZ 1.2.0-hotfix2, Embeddium/Oculus, CustomExplosionMixin и item_obliterator.json5.
   - Проверь, что RyoamicLights/Better Third Person/Item Borders/Legendary Tooltips/Advancement Plaques безопасно ведут себя на выделенном сервере (если какой-то из них чисто клиентский и крашит сервер — проставь side = "client" в его .pw.toml!).
   - Проверь KeybindPreset v2 (frontline-keybinds-v2.applied, MMB, Shift+R, [, F9) и кнопки применения/сброса в главном меню и ManualScreen.
   - Если гранаты/взрывы из TaCZ Tactical Breaching ломают защиту штаба (R=64) — закрой совместимостью с FactionProtection / CustomExplosionMixin.

2. Отдельные GUI вместо чата и «одного окна на всё» (все в единой теме TacUi):
   - RadioTowerScreen (ПКМ по RadioTowerBlock): топливо (мин/макс), радиус от высоты Y, целостность (integrity), статус глушения, кнопки/слоты заправки (coal/charcoal/coal_block/redstone_block из frontline-radio-towers.json) и ремонта (iron/copper/redstone), кнопка Вкл/Выкл.
   - BarracksScreen (ПКМ по BarracksPostBlock): слоты охраны (activeGuards/maxGuards — сохранить фикс 0.13.1, чтобы десант и полевая пехота не забивали лимит!), список живых охранников (HP, роль/оружие, координаты), кнопки найма, увольнения и перепривязки.
   - GarageScreen (ПКМ по GaragePadBlock — отделить от общего TerminalScreen): вкладки Броня / Авиация / Дроны / Отряды ИИ (apc/tank/air), карточки с ценой, кулдауном, тиром, скидкой ангара и проверкой сигнала связи; кнопка ремонта ближайшей повреждённой техники фракции.
   - ControlPointScreen (ПКМ по ControlPointBeaconBlock): владелец, прогресс захвата, доход (кр./топливо/очки за тик), бонус точки (например аэродром -20% к авиаудару).
   - Переработай TerminalScreen:
     * Вкладки: Снабжение / Оружие и тактика / Дроны / Техника / Резерв базы / Скупка.
     * Поле поиска по названию.
     * Подтверждение покупок дороже 2000 кр. (защита от мисклика).
     * Индикатор тренда цены MarketEconomy (0.65x–1.85x).
     * Полноценная вкладка «Скупка» (sellRatio из frontline-economy.json): продажа лута/патронов/оружия/бронепластин/чёрных ящиков/излишков из инвентаря в казну или кошелёк.
   - ContractsScreen (открывается из HqScreen и по /flcontract gui): активные и доступные контракты, прогресс (например 2/4), дневной лимит, награды, «Первый контракт», отмена в рамках cancelGraceSeconds.
   - Улучши CommandScreen: покажи цены и кулдауны прямо на кнопках БМП-ОТРЯД / ТАНК. ВЗВОД / АВИАЗВЕНО, плюс компактный список живых отрядов фракции с их статусом/HP.
   - Улучши FieldOpsScreen: покажи цены, остаток кулдауна на каждой кнопке, таймер до следующего случайного события и тип/координаты активного события (если идёт).
   - Лёгкий настраиваемый клиентский HUD (FrontlineHudOverlay, выключаемый клавишей/командой): фракция, казна, индикатор связи, кол-во своих точек, таймер ближайшего ивента/захвата.

3. Интеграция тактического снаряжения новых модов:
   - Добавь ключевые предметы tacz_tactical_breaching (flashbang, frag_grenade, ceramic/heavy/military plates, gas_mask, handcuffs + key) и ПНВ (night_vision_curios) в config/frontline-loot.json (полиция/военные/аирдроп) и в нужные вкладки TerminalManager (умеренные цены, без слома баланса).

4. Подними версию до 0.15.0, обнови ManualScreen, сделай .\gradlew.bat build --no-daemon, обнови mods/frontline-0.15.0.jar, packwiz refresh, проверь на C:\work\fl-server-test (сервер + клиентские проверки экранов без крашей), git commit, git push origin main.
```

---

## Промпт 2 для Codex — `Frontline 0.16.0` (Точки ресурсов, производство, обслуживание техники и свои конвои)

```text
Проект: Frontline (C:\work\Frontline, после 0.15.0).
СТРОГО: те же ограничения (Zombie World не трогать; только Gradle build; не ломать пины; без frontlinesetup.bat и graphify-out).

ЗАДАЧА: Выпустить frontline-0.16.0.jar — глубокая песочница ресурсов, производства и логистики, чтобы точки на карте были нужны не только ради пассивных кредитов.

1. Новый блок-маяк и система точек ресурсов (ResourceNodeBeaconBlock, ResourceNodeManager, config/frontline-resource-nodes.json):
   - Готовые текстуры 16x16 УЖЕ ЛЕЖАТ в assets/frontline/textures/:
     * block/resource_node_beacon.png
     * item/field_repair_kit.png
     * item/fuel_canister.png
     * item/scrap_metal.png
     * item/electronics_chip.png
     Подключи их в blockstate/models/item и НЕ создавай заглушки!
   - 6 типов узлов:
     * iron (железо, лом, стальные пластины) — ремонт вышек/техники, укрепления, бронепластины;
     * electronics (медь, редстоун, микросхемы) — РЛС, дроны, РЭБ, ПВО, апгрейды Tech;
     * fuel (уголь, канистры топлива, минуты топлива) — вышки, заправка техники, конвои;
     * ammo (порох, патроны TaCZ, rifle_ammo, heavy_ammo);
     * meds (бинты, аптечки, еда);
     * rare_parts (редкие детали T3–T4 + немного кредитов — «горячая» точка карты).
   - Добыча копится в БУФЕРЕ/СКЛАДЕ точки (не телепортируется бесплатно в казну!).
   - Офлайн-пауза: если во фракции никого нет онлайн — добыча не идёт.
   - Уровни узла Lv1→Lv3 (растут скорость добычи, ёмкость склада и защита/гарнизон).
   - Отдельный ResourceNodeScreen (ПКМ по маяку): владелец, тип, уровень, заполненность буфера, кнопки «Забрать», «Апгрейд», «Отправить конвой в штаб».
   - Иконки ресурсных узлов на карте Xaero (M) с цветом владельца и типом ресурса.
   - Админ-команда /flnode set <type> [id] и /flnode status (но в обычной игре всё ставится блоком без команд).

2. Производство и переработка на базе (ProductionScreen / блок или вкладка в КП/ангаре):
   - Переработка лома/меди/топлива/пороха в: патроны SBW/TaCZ, ремкомплекты техники, бронепластины (tacz_tactical_breaching), бинты/аптечки, канистры топлива, комплектующие для Tech T2–T4.

3. Обслуживание техники (полевой ремкомплект + ремонт/заправка в GarageScreen за железо/медь/топливо):
   - Повреждённую технику можно чинить на базе дешевле за ресурсы (вместо покупки новой за 14 000–26 000 кр.).

4. Свои конвои снабжения (SupplyConvoyManager):
   - Игрок запускает грузовик (superbwarfare:truck) с ресурсами из контролируемой точки к штабу фракции.
   - Грузовик реально едет и отмечен на карте (своим — зелёный/синий, врагу — предупреждение при обнаружении/перехвате).
   - Если доехал — ресурсы попадают в казну/склад базы + небольшой бонус; если уничтожен врагом — выпадает лут-ящик!

5. Обнови ManualScreen, версию до 0.16.0, build, packwiz refresh, smoke-тест на C:\work\fl-server-test (захват узла → накопление → апгрейд → конвой → переработка → рестарт сервера с сохранением состояния), git commit, git push origin main.
```

---

## Промпт 3 для Codex — `Frontline 0.17.0` (Живой мир PvE/PvP: аванпосты Г-7, засветка с дронов, FOB, дипломатия и журнал в GUI, пленники)

```text
Проект: Frontline (C:\work\Frontline, после 0.16.0).
СТРОГО: те же ограничения (Zombie World не трогать; только Gradle build; не ломать пины; без frontlinesetup.bat и graphify-out).

ЗАДАЧА: Выпустить frontline-0.17.0.jar — живой PvE/PvP-мир и социальная песочница для 3 фракций.

1. Аванпосты Гарнизона-7 (GarrisonOutpostManager):
   - Настраиваемые рейдовые лагеря Г-7 (координаты в config или установка админ-командой/маяком): периметр обороны, охрана G-7, турель/техника, командир, склад топ-лута и мини-вышка.
   - После зачистки/уничтожения командира выдаётся награда (кредиты, очки, редкие детали, шанс на маяк «Град»/A-10) и стартует таймер возрождения (конфиг).

2. Разведподсветка (ReconSpottingManager):
   - Когда игрок смотрит на вражеского бойца/технику через дрон Skyfront или бинокль Keerdm's Binoculars — цель подсвечивается меткой на карте Xaero (M) для ВСЕЙ фракции на 30–60 сек (и в пределах радиуса радиовышки).

3. Передовые базы (FOB) и фракционный сейф/арсенал:
   - Готовые текстуры 16x16 УЖЕ ЛЕЖАТ в assets/frontline/textures/:
     * block/fob_beacon.png
     * block/faction_armory.png
     * item/g7_intel.png (разведданные командира Г-7)
     Подключи их в blockstate/models/item и НЕ создавай заглушки!
   - Развёртываемый блок FOB (ограниченный радиус, точка респавна, мини-ретранслятор сигнала радиовышки, не заменяет главный штаб).
   - Общий защищённый арсенал фракции (доступ только своей фракции и союзникам).

4. Дипломатия и журнал штаба в GUI:
   - DiplomacyScreen (кнопка из HqScreen): просмотр отношений ЗК/ВФ/СД/Г-7, отправка предложений перемирия/союза/войны (с подтверждением второй стороны для союза/перемирия!), передача кредитов и ресурсов между фракциями.
   - Внутриигровая вкладка «Журнал штаба» (последние 40 событий из AuditEvents: покупки, захваты, потери, контракты, ивенты, дипломатия).

5. Новые контракты и интересные механики песочницы:
   - Новые типы контрактов: RECON_SPOT (отметить врагов дроном/биноклем), SUPPLY_RUN (довезти свой конвой), OUTPOST_RAID (зачистить аванпост Г-7), BLACKBOX_RECOVER (добыть чёрный ящик).
   - Бонус за пленных/разведданные: наручники tacz_tactical_breaching — задержание или сдача спец-предмета/разведданных командира Г-7 на КП даёт кредиты и очки.
   - Опциональный выбор специализации бойца (Штурмовик / Снайпер / Инженер / Пилот / Медик / Командир) с лёгким пассивным бонусом (инженер быстрее/дешевле чинит вышки и технику, медик улучшает лечение, пилот/оператор дрона увеличивает время засветки).

6. Обнови ManualScreen, версию до 0.17.0, build, packwiz refresh, smoke-тест на C:\work\fl-server-test, git commit, git push origin main.
```
