package dev.frontline.client;

import dev.frontline.net.OperationsPacket.State;

final class BarracksScreen extends OperationsScreen {
    BarracksScreen(State state) {
        super("Казарма", state, null);
    }
}
