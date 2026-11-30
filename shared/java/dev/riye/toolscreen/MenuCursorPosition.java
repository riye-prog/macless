package dev.riye.toolscreen;

public record MenuCursorPosition(long window, double x, double y) {
    public double windowX(int width) {
        return Math.max(0, Math.min(x, width - 1));
    }

    public double windowY(int height) {
        return Math.max(0, Math.min(y, height - 1));
    }
}
