package dev.frontline.client;

import dev.frontline.net.OperationsPacket.State;
import net.minecraft.client.gui.screens.Screen;

final class FieldOpsScreen extends OperationsScreen {
    FieldOpsScreen(State state, Screen parent) {
        super("Вылазка", state, parent);
    }
}
