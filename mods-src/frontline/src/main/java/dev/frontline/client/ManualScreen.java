package dev.frontline.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class ManualScreen extends Screen {
    private static final String[] TABS = {
        "СТАРТ", "ШТАБ", "ОТРЯДЫ", "ТЕХНИКА", "КЛАВИШИ", "КОМАНДЫ"
    };

    private static final String[][] PAGES = {
        // 0: СТАРТ
        {
            "§lПЕРВЫЕ 5 ШАГОВ КОМАНДИРА",
            "§e1. §fНа старте выдаётся набор: §aТерминал§f, §aПланшет приказов§f,",
            "   §aКошелёк§f, §aКП штаба§f и эта книжка (§bF4§f).",
            "§e2. §fПоставь §aКП штаба§f (hq_console) на своей базе и ПКМ по нему,",
            "   чтобы выбрать фракцию: §9ЗК§f, §cВФ§f или §aСД§f.",
            "§e3. §fВ меню КП установи ядро штаба. При первом развёртывании",
            "   фракция получит вышку, площадку ангара и пост казармы.",
            "§e4. §fПоставь §aРадиовышку§f (для связи/терминала/авиаударов),",
            "   §aПлощадку ангара§f (техника) и §aПост казармы§f (охрана).",
            "§e5. §fЗахвати точку с карты (§bM§f). В КП нажми §aПервый контракт§f",
            "   и получи двух бойцов у казармы. Приказы отдавай с планшета.",
            "§bМаяк §7(frontline:control_point_beacon) §fставит контрольную точку.",
            "§7В КП открой «Вылазка» для комплекта и точки сбора."
        },
        // 1: ШТАБ
        {
            "§lШТАБ, СВЯЗЬ И ЭКОНОМИКА",
            "§bКП штаба (hq_console) §7— панель улучшений базы (уровни 1→3):",
            "  • Ангар (garage_pad) — открывает тяжёлую технику и авиацию.",
            "  • Казарма (barracks_post) — наём бойцов охраны (350 кр.).",
            "  • Связь (comms) — дальность и стабильность радиосигнала.",
            "§bРадиовышка §7— критически важный объект!",
            "  • При потере связи терминал принимает заказ новой вышки.",
            "    Остальные заказы, авиаудары и десант требуют связи.",
            "§bТехнологии (Tier 1→4) §7— открывают F-22, F-35A, Su-34, T-90A.",
            "§bЭкономика §7— кредиты (1–500) + полевой кошелёк + казна.",
            "§bРегенерация города §7— воронки и разрушения вне штабов",
            "  начинают восстанавливаться через §a20 минут§f (24 бл./с).",
            "§bАвтолут §7— пустые городские сундуки пополняются вне штабов.",
            "§6Военные события §7— аирдроп, конвой, штурм и чёрный ящик.",
            "  Аирдроп и конвой можно вызвать через «Вылазку» в КП."
        },
        // 2: ОТРЯДЫ
        {
            "§lПЛАНШЕТ ПРИКАЗОВ И ОПОЗНАВАНИЕ (IFF)",
            "§aПланшет приказов (ПКМ) §7управляет вашим отрядом:",
            "  §e[1] КО МНЕ§f — бойцы идут за командиром.",
            "  §e[2] В ТОЧКУ ПРИЦЕЛА§f — выдвижение на дистанции до 120 м.",
            "  §e[3] СТОП / ДЕРЖАТЬ§f — оборона текущей позиции.",
            "  §e[4] АТАКОВАТЬ ЦЕЛЬ§f — фокус на враге под прицелом (96 м).",
            "  §e[5] ДЕСАНТ (900 кр.)§f — вертолёт AH-6 + 3 бойца + ящик.",
            "  §e[6] ПОМЕТИТЬ ТЕХНИКУ§f — присвоить цвет фракции.",
            "§bБМП-ОТРЯД / ТАНК. ВЗВОД / АВИАЗВЕНО§7 — вызов из ангара.",
            "  Наведи прицел на цель. Экипажи атакуют по пути к точке.",
            "  §bПКМ§7 по вышке, казарме, ангару или маяку открывает свой экран.",
            "  §bКП → Контракты§7 — задания. Терминал → Скупка — продажа лута.",
            "  §b/flhud§7 — включить или скрыть HUD. /flhud left|right — сторона.",
            "  §bF6§7 — последующие приказы технике, вызванной тобой.",
            "  §bM → ПРИКАЗЫ§7: ЛКМ — отряд, выбери приказ, ПКМ — цель.",
            "§6СКРЫТЫЕ НИКИ ВРАГОВ:§f",
            "  • Ники чужих фракций §cскрыты§f — определяй по цвету:",
            "    §9ЗК (синий) §7| §cВФ (красный) §7| §aСД (зелёный) §7| §6Г-7 (янтарь)§f",
            "  • Смотри на ленты на руках, полосу на шлеме и нашивку сзади."
        },
        // 3: ТЕХНИКА
        {
            "§lТЕХНИКА, АВИАЦИЯ, ДРОНЫ И РЭБ",
            "§bЗаказ через Терминал:§f",
            "  • Броня: T-90A, M1A2 Abrams, БМП-2, Bradley, ТОС-1А.",
            "  • ПВО: Панцирь-С1, CIWS-комплексы ПВО.",
            "  • Авиация: Ми-28, Su-34, F-22 Raptor, F-35A.",
            "  • Огневая поддержка: Маяк «Град» (20 ракет), Маяк A-10.",
            "§bДроны (Skyfront) и РЭБ:§f",
            "  • FPV-дроны, тепловизионные Mavic, Bayraktar, Shahed.",
            "  • §b[~]§f — настройки рации/РЭБ; §b[Tab]§f — запуск моторов.",
            "  • §b[J]§f — тепловизор; §b[K]§f — дальномер; §b[L]§f — орбита.",
            "§7Важно: пулемёты танков используют §frifle_ammo§7 / коробки.",
            "§7Техника автоматически метится цветом фракции при посадке."
        },
        // 4: КЛАВИШИ
        {
            "§lЧИСТАЯ РАСКЛАДКА FRONTLINE v2 (БЕЗ КОНФЛИКТОВ)",
            "§aE / Q / F / T§f — Инвентарь / Выбросить / Вторая рука / Чат",
            "§aZ / X§f — Наклон влево / вправо  |  §aC§f — Лечь  |  §aV§f — Удар",
            "§aR / Shift+R§f — Перезарядка / Устранить клин  |  §aY§f — Разрядить",
            "§aG / H / P / O§f — Режим огня / Осмотр / Обвесы / Взаимод.",
            "§a[§f — Фонарик  |  §aMMB§f — 3D-пинг / Сортировка склада",
            "§aLeft Alt§f — Прицел / Камера дрона  |  §aB / I§f — Рюкзак / Curios",
            "§aM / N / ]§f — Карта зон / Метка / Настройки карты",
            "§aJ / K / L / ~§f — Тепловизор / Дальномер / VTOL / Рация РЭБ",
            "§aF4§f — Справочник  |  §aF6§f — Отряды SBW  |  §aF9§f — Пинги",
            "§aF7§f — История смертей  |  §aF8§f — Достижения",
            "§7Ниже можно применить раскладку v2 или сбросить на дефолт."
        },
        // 5: КОМАНДЫ
        {
            "§lОСНОВНЫЕ КОМАНДЫ И АДМИНИСТРИРОВАНИЕ",
            "§b/fl faction list §7— список фракций, казна, штабы",
            "§b/fl faction join <zk|vf|sd> §7— вступить во фракцию",
            "§b/fl faction sethq <id> <64> §7— [оп] задать штаб и защиту",
            "§b/fl faction treasury add <id> <n> §7— [оп] выдать кредиты",
            "§b/fl faction diplomacy <a> <b> <war|truce|ally> §7— [оп]",
            "§b/fltech status §7— текущий уровень технологий (Tier 1–4)",
            "§b/flregen status §7— очередь восстановления города",
            "§b/flcontract starter §7— прогресс первого контракта фракции",
            "§b/flsquad status §7— статус интеграции Easy NPC",
            "§b/flevent status | start | stop | reload §7— события [оп]",
            "§b/flarms spawn <фракция> <apc|tank|air> [точка] §7— отряд [оп]",
            "§b/flarms clear §7— убрать вызванные отряды [оп]",
            "§b/flfield recover §7— вернуть терминал, планшет и кошелёк",
            "§b/flmanual §7— открыть этот справочник",
            "§7В консоли Azure: §fop Ник§7 — дать права админа."
        }
    };

    private int activeTab = 0;
    private final long openedAtMs = System.currentTimeMillis();
    private final Screen parent;

    public ManualScreen() {
        this(null);
    }

    public ManualScreen(Screen parent) {
        super(Component.literal("Полевой справочник Frontline"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        int w = 408, h = 258;
        int x = (width - w) / 2;
        int y = Math.max(10, (height - h) / 2);

        int tabW = (w - 28 - (TABS.length - 1) * 3) / TABS.length;
        for (int i = 0; i < TABS.length; i++) {
            final int idx = i;
            int col = (i == activeTab) ? TacUi.ACCENT_OK : TacUi.BORDER_MID;
            addRenderableWidget(new TacUi.TacButton(font, x + 14 + i * (tabW + 3), y + 40, tabW, 18,
                    TABS[i], col, null, 0, null, b -> {
                        activeTab = idx;
                        rebuildWidgets();
                    }));
        }

        if (activeTab == 4) {
            addRenderableWidget(new TacUi.TacButton(font, x + 14, y + h - 30, 196, 20,
                    "ПРИМЕНИТЬ РАСКЛАДКУ V2", TacUi.ACCENT_WARN, "!", TacUi.ACCENT_WARN, "1 КЛИК",
                    b -> {
                        KeybindPreset.apply(Minecraft.getInstance(), true);
                        rebuildWidgets();
                    }));
            addRenderableWidget(new TacUi.TacButton(font, x + 216, y + h - 30, 92, 20,
                    "СБРОС ДЕФОЛТ", TacUi.TEXT_MUTED, null, 0, null,
                    b -> {
                        KeybindPreset.resetToDefaults(Minecraft.getInstance(), true);
                        rebuildWidgets();
                    }));
        }

        addRenderableWidget(new TacUi.TacButton(font, x + w - 92, y + h - 30, 78, 20,
                "ЗАКРЫТЬ", TacUi.TEXT_MUTED, null, 0, null, b -> onClose()));
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        float ease = TacUi.openEase(openedAtMs);
        TacUi.drawBackdrop(g, width, height, ease);

        int w = 408, h = 258;
        int x = (width - w) / 2;
        int y = Math.max(10, (height - h) / 2) + Math.round((1.0f - ease) * 10.0f);

        TacUi.drawFrame(g, x, y, w, h, TacUi.ACCENT_WARN, ease);
        g.fill(x + 1, y + 2, x + w - 1, y + 34, TacUi.withAlpha(TacUi.BG_HEADER, ease));
        g.fill(x + 1, y + 34, x + w - 1, y + 35, TacUi.withAlpha(TacUi.BORDER_MID, ease));
        TacUi.drawSignalDot(g, x + 16, y + 18, true);

        g.drawString(font, "ПОЛЕВОЙ СПРАВОЧНИК // FRONTLINE v0.15.0", x + 28, y + 10, TacUi.TEXT_MAIN, false);
        g.drawString(font, "Раздел: " + TABS[activeTab] + "  ·  Открыть в любой момент: [F4] или /flmanual",
                x + 28, y + 21, TacUi.TEXT_MUTED, false);

        // Content card
        g.fill(x + 14, y + 64, x + w - 14, y + h - 36, TacUi.BG_CARD);
        TacUi.drawBorder(g, x + 14, y + 64, w - 28, h - 100, TacUi.BORDER_DIM);

        String[] lines = PAGES[activeTab];
        int ly = y + 72;
        int lineHeight = lines.length > 13 ? 10 : 12;
        for (int i = 0; i < lines.length; i++) {
            int col = i == 0 ? TacUi.ACCENT_WARN : TacUi.TEXT_MAIN;
            g.drawString(font, lines[i], x + 22, ly, col, false);
            ly += (i == 0 ? 13 : lineHeight);
        }

        if (activeTab != 4) {
            g.drawString(font, "Сервер: 74.241.247.46  ·  Вся документация также на Google Диске",
                    x + 14, y + h - 24, TacUi.TEXT_MUTED, false);
        } else {
            String st = KeybindPreset.recentStatus();
            if (!st.isEmpty()) {
                g.drawString(font, st, x + 14, y + h - 46, TacUi.ACCENT_OK, false);
            }
        }

        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
