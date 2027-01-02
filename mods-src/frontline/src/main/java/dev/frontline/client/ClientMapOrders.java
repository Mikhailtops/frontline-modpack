package dev.frontline.client;

import dev.frontline.net.MapOrdersPacket.Snapshot;
import net.minecraft.Util;

public final class ClientMapOrders {
    static Snapshot snapshot;
    static String feedback = "";
    static boolean accepted;
    static long feedbackUntil;

    private ClientMapOrders() {}

    public static void update(Snapshot next) {
        snapshot = next;
        if (!next.feedback().isEmpty()) {
            feedback = next.feedback();
            accepted = next.accepted();
            feedbackUntil = Util.getMillis() + 3200;
        } else if (next.groups().isEmpty()) {
            feedback = "";
        }
    }

    public static void clear() {
        snapshot = null;
        feedback = "";
        feedbackUntil = 0;
    }
}
