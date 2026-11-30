package dev.riye.toolscreen;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

public final class GameplayRebinds {
    public record Key(int scan, int code, int requiredModifiers) {}
    public static final Key CONSUME = new Key(0, 0, 0);
    private static final int[] MODIFIER_BITS = {64, 1, 256, 1024, 128, 2, 512, 2048};
    private static final class Held {
        final Key key;
        final long repeatDelay;
        long lastPress;

        Held(Key key, int delayMillis, long now) {
            this.key = key;
            repeatDelay = delayMillis * 1_000_000L;
            lastPress = now;
        }

        Key repeat(long now) {
            if (now - lastPress < repeatDelay) return CONSUME;
            lastPress = now;
            return key;
        }
    }

    private static final Held canceled = new Held(CONSUME, 0, 0);
    private static final Map<Integer, Held> mapped = new HashMap<>();
    private static final Set<Integer> physical = new HashSet<>();

    private GameplayRebinds() {}

    public static void reset() {
        mapped.clear();
        physical.clear();
    }

    private static boolean stillHeld(int scan) {
        if (physical.contains(scan)) return true;
        for (Held held : mapped.values()) if (held.key.scan() == scan) return true;
        return false;
    }

    public static Key route(int scan, int code, int action, int modifiers, boolean gameplay,
                            boolean shortcut, Consumer<Key> release) {
        if (action == 0 && scan >= 224 && scan <= 231) modifiers &= ~MODIFIER_BITS[scan - 224];
        if (!mapped.isEmpty()) {
            for (var entry : mapped.entrySet()) {
                Key key = entry.getValue().key;
                if (key == CONSUME) continue;
                if (gameplay && (key.requiredModifiers() == 0 || (modifiers & key.requiredModifiers()) != 0)) continue;
                entry.setValue(canceled);
                if (!stillHeld(key.scan())) release.accept(key);
            }
        }
        if (action == 0) {
            Held held = mapped.remove(scan);
            Key key = held == null ? null : held.key;
            physical.remove(scan);
            if (key == CONSUME || stillHeld(key == null ? scan : key.scan())) return CONSUME;
            return key == null && shortcut ? CONSUME : key;
        }
        if (action == 2) {
            Held held = mapped.get(scan);
            if (held == null) return shortcut ? CONSUME : null;
            return held == canceled ? CONSUME : held.repeat(System.nanoTime());
        }
        if (shortcut) return CONSUME;
        if (!gameplay || action != 1 || scan <= 0) return null;
        int[] match = NativeBridge.remapKey(scan, code, modifiers);
        if (match == null) {
            physical.add(scan);
            return null;
        }
        Key key = new Key(match[0], match[1], match[2]);
        mapped.put(scan, new Held(key, match[3], System.nanoTime()));
        return key;
    }
}
