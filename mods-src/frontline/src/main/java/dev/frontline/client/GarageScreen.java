package dev.frontline.client;

import dev.frontline.net.OperationsPacket.Row;
import dev.frontline.net.OperationsPacket.State;
import dev.frontline.terminal.TerminalManager;
import java.util.List;

final class GarageScreen extends OperationsScreen {
    private static final List<String> TABS = List.of("Броня", "Авиация", "Дроны", "Отряды ИИ");

    GarageScreen(State state) { super("Ангар", state, null); }

    @Override protected List<String> tabs() { return TABS; }

    @Override protected List<Row> rows() {
        return state.rows().stream().filter(row -> switch (row.action()) {
            case "repair" -> true;
            case "dispatch" -> selectedTab == 3;
            case "order" -> {
                String id = row.argument();
                yield switch (selectedTab) {
                    case 0 -> !TerminalManager.isAir(id) && !TerminalManager.isDrone(id);
                    case 1 -> TerminalManager.isAir(id);
                    case 2 -> TerminalManager.isDrone(id);
                    default -> false;
                };
            }
            default -> false;
        }).toList();
    }
}
