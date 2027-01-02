package dev.frontline.client;

import dev.frontline.net.OperationsPacket.State;
import net.minecraft.client.gui.screens.Screen;

final class ContractsScreen extends OperationsScreen {
    ContractsScreen(State state, Screen parent) {
        super("Доска контрактов", state, parent);
    }
}
