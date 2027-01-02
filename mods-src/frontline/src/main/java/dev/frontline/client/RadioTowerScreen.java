package dev.frontline.client;

import dev.frontline.net.OperationsPacket.State;

final class RadioTowerScreen extends OperationsScreen {
    RadioTowerScreen(State state) {
        super("Радиовышка", state, null);
    }
}
