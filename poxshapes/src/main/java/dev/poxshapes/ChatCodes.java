package dev.poxshapes;

import dev.poxshapes.shape.Shape;
import net.minecraft.client.MinecraftClient;

import java.util.*;

/**
 * Shape and zone codes in chat: codes friends post are noticed and can be imported with one key or button.
 * Long codes are sent in several numbered parts ("PXS1 id 2/5 ...") with a pause between them, so the server's
 * spam protection does not kick in; the receiving side puts the parts back together.
 */
public final class ChatCodes {
    private ChatCodes() {}

    public record Received(String code, String from, String what, long at) {}

    /** The last code seen in chat, waiting to be imported. */
    public static Received pending;
    private static final Map<String, String[]> parts = new HashMap<>();
    private static final Set<String> mine = new HashSet<>();
    private static final ArrayDeque<String> outbox = new ArrayDeque<>();
    private static long nextSend;
    static final int PART = 200, MAX_PARTS = 25;
    private static final String PART_TAG = "PXS1 ";

    static void register() {
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.CHAT.register((message, signed, sender, params, time) -> {
            try { seen(message.getString(), sender == null ? null : sender.getName()); } catch (Throwable ignored) {}
        });
        net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents.GAME.register((message, overlay) -> {
            if (overlay) return;
            try { seen(message.getString(), null); } catch (Throwable ignored) {}
        });
    }

    static void seen(String text, String from) {
        if (text == null || !Settings.chatCodes) return;
        if (from == null) {
            int a = text.indexOf('<'), b = text.indexOf('>');
            if (a == 0 && b > 1 && b < 20) from = text.substring(1, b);
        }
        int p = text.indexOf(PART_TAG);
        if (p >= 0) {
            String[] f = text.substring(p + PART_TAG.length()).trim().split(" ", 3);
            if (f.length < 3) return;
            String id = f[0];
            String[] in = f[1].split("/");
            try {
                int i = Integer.parseInt(in[0]) - 1, n = Integer.parseInt(in[1]);
                if (n < 1 || n > MAX_PARTS || i < 0 || i >= n) return;
                String[] got = parts.computeIfAbsent(id, k -> new String[n]);
                if (got.length != n) return;
                got[i] = f[2].trim();
                for (String g : got) if (g == null) return;
                parts.remove(id);
                found(String.join("", got), from, mine.contains(id));
            } catch (NumberFormatException ignored) {}
            return;
        }
        int s = text.indexOf("POXSHAPES1:"), z = text.indexOf(Plan.ZONE_PREFIX);
        if (s >= 0) found(text.substring(s), from, mine.contains(text.substring(s).trim()));
        else if (z >= 0) found(text.substring(z), from, false);
    }

    private static void found(String code, String from, boolean own) {
        String what;
        List<Shape> l = Storage.fromCode(code);
        if (l != null) what = l.size() == 1 ? "shape \"" + l.get(0).name + "\"" : l.size() + " shapes";
        else {
            Plan.Zone zn = Plan.fromZoneCode(code);
            if (zn == null) return;
            what = "zone \"" + zn.name + "\"";
        }
        if (own) return;
        pending = new Received(code, from == null ? "chat" : from, what, System.currentTimeMillis());
        boolean bound = PoxShapes.IMPORT_CODE != null && !PoxShapes.IMPORT_CODE.isUnbound();
        Stats.toast("Code from " + pending.from() + ": " + what + (bound ? " - press " + PoxShapes.keyName(PoxShapes.IMPORT_CODE) + " to import" : " - import it in the menu (Shapes tab)"));
        Sounds.click();
    }

    /** Imports the waiting code. */
    public static void importPending() {
        if (pending == null) { Stats.toast("No code in chat yet"); return; }
        String code = pending.code();
        List<Shape> l = Storage.fromCode(code);
        if (l != null) ShapeManager.addShapes(l);
        else {
            Plan.Zone z = Plan.fromZoneCode(code);
            if (z == null) return;
            Plan.importZone(z);
            Stats.toast("Zone \"" + z.name + "\" added");
        }
        pending = null;
    }

    /** Sends a code to the chat, in parts if it is long. @return false if it is too long */
    public static boolean send(String code) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.player == null || mc.getNetworkHandler() == null) return false;
        if (code.length() <= 240) {
            mine.add(code.trim());
            outbox.add(code);
        } else {
            int n = (code.length() + PART - 1) / PART;
            if (n > MAX_PARTS) {
                Stats.toast("Too big for chat (" + n + " parts) - use Copy code instead");
                return false;
            }
            String id = Integer.toString(new Random().nextInt(36 * 36 * 36), 36);
            mine.add(id);
            for (int i = 0; i < n; i++)
                outbox.add(PART_TAG + id + " " + (i + 1) + "/" + n + " " + code.substring(i * PART, Math.min(code.length(), (i + 1) * PART)));
            Stats.toast("Sending the code in " + n + " parts...");
        }
        return true;
    }

    public static int sending() { return outbox.size(); }

    static void tick(MinecraftClient mc) {
        if (outbox.isEmpty()) return;
        if (mc.getNetworkHandler() == null) { outbox.clear(); return; }
        long now = System.currentTimeMillis();
        if (now < nextSend) return;
        mc.getNetworkHandler().sendChatMessage(outbox.poll());
        nextSend = now + 1300;
        if (pending != null && now - pending.at() > 10 * 60_000) pending = null;
    }
}
