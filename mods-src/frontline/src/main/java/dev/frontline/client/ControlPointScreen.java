package dev.frontline.client;

import dev.frontline.net.OperationsPacket.State;

final class ControlPointScreen extends OperationsScreen {
    ControlPointScreen(State state) {
        super("Контрольная точка", state, null);
    }
}
