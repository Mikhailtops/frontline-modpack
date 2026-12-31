package dev.frontline.client;

import dev.frontline.net.HqActionPacket;
import dev.frontline.net.ModNetwork;
import dev.frontline.net.SyncHqPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public final class HqScreen extends Screen {
    private SyncHqPacket state;

    public HqScreen(SyncHqPacket state) {
        super(Component.literal("Штабной терминал (КП)"));
        this.state = state;
    }

    public void refresh(SyncHqPacket next) {
        this.state = next;
        this.rebuildWidgets();
    }

    private void send(String action) {
        ModNetwork.CHANNEL.sendToServer(new HqActionPacket(action, state.consolePos()));
    }

    @Override
    protected void init() {
        int w = 310;
        int x = (width - w) / 2;
        int y = Math.max(20, (height - 220) / 2);

        if (state.factionId() == null || state.factionId().isBlank()) {
            addRenderableWidget(Button.builder(Component.literal("§9Западный Корпус (ЗК)"), b -> send("join_zk"))
                    .bounds(x + 12, y + 54, w - 24, 22).build());
            addRenderableWidget(Button.builder(Component.literal("§cВосточный Фронт (ВФ)"), b -> send("join_vf"))
                    .bounds(x + 12, y + 80, w - 24, 22).build());
            addRenderableWidget(Button.builder(Component.literal("§aСвободный Дивизион (СД)"), b -> send("join_sd"))
                    .bounds(x + 12, y + 106, w - 24, 22).build());
            addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose())
                    .bounds(x + w - 86, y + 144, 74, 20).build());
            return;
        }

        int rowY = y + 54;
        addRenderableWidget(Button.builder(
                Component.literal(state.hasHq() ? "Перенести ядро штаба сюда (r=64)" : "Установить ядро штаба здесь (r=64)"),
                b -> send("set_hq")).bounds(x + 12, rowY, w - 24, 20).build());
        rowY += 23;

        addRenderableWidget(upgradeBtn(x + 12, rowY, w - 24, "Ангар (техника)", state.garageLevel(), "up_garage"));
        rowY += 22;
        addRenderableWidget(upgradeBtn(x + 12, rowY, w - 24, "Казарма (охрана " + state.activeGuards() + "/" + state.maxGuards() + ")", state.barracksLevel(), "up_barracks"));
        rowY += 22;
        addRenderableWidget(upgradeBtn(x + 12, rowY, w - 24, "Узел связи (вышка)", state.commsLevel(), "up_comms"));
        rowY += 24;

        Button hire = Button.builder(Component.literal("+ Нанять охрану (350 кр.)"), b -> send("hire_guard"))
                .bounds(x + 12, rowY, (w - 28) / 2, 20).build();
        hire.active = state.activeGuards() < state.maxGuards();
        addRenderableWidget(hire);

        Button tech = Button.builder(
                Component.literal(state.techTier() >= 4 ? "Технологии MAX (T4)" : ("▲ Tech T" + (state.techTier() + 1))),
                b -> send("up_tech")).bounds(x + 16 + (w - 28) / 2, rowY, (w - 28) / 2, 20).build();
        tech.active = state.techTier() < 4;
        addRenderableWidget(tech);
        rowY += 24;

        addRenderableWidget(Button.builder(Component.literal("Открыть закупки техники / снабжения"), b -> send("open_terminal"))
                .bounds(x + 12, rowY, w - 106, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Закрыть"), b -> onClose())
                .bounds(x + w - 86, rowY, 74, 20).build());
    }

    private Button upgradeBtn(int x, int y, int w, String label, int lvl, String action) {
        String txt = lvl >= 3 ? (label + " — Lv3 (MAX)") : (label + " — Lv" + lvl + " → Lv" + (lvl + 1) + " (" + (lvl == 1 ? 1200 : 2600) + " кр.)");
        Button btn = Button.builder(Component.literal(txt), b -> send(action)).bounds(x, y, w, 20).build();
        btn.active = lvl < 3;
        return btn;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g);
        int w = 310;
        int h = (state.factionId() == null || state.factionId().isBlank()) ? 176 : 206;
        int x = (width - w) / 2;
        int y = Math.max(20, (height - 220) / 2);

        g.fill(x, y, x + w, y + h, 0xEA141A21);
        g.fill(x, y, x + w, y + 2, state.signalActive() ? 0xFF10B981 : 0xFFF59E0B);

        if (state.factionId() == null || state.factionId().isBlank()) {
            g.drawString(font, "§lFRONTLINE — ВЫБОР ФРАКЦИИ", x + 12, y + 12, 0xFFFFFF);
            g.drawString(font, "§7Нажмите кнопку, чтобы создать/войти в команду:", x + 12, y + 30, 0x9CA3AF);
        } else {
            g.drawString(font, "§lКП ШТАБА §r— " + state.factionName() + " §b[T" + state.techTier() + "]", x + 12, y + 10, 0xFFFFFF);
            String sig = state.signalActive() ? "§a● СВЯЗЬ АКТИВНА" : "§c● НЕТ СВЯЗИ (вышка выключена)";
            g.drawString(font, sig, x + 12, y + 24, 0xFFFFFF);
            g.drawString(font, "Казна: §a" + state.treasury() + "§r  |  Очки контроля: §b" + state.controlPoints(), x + 12, y + 38, 0xD1D5DB);
        }
        super.render(g, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
