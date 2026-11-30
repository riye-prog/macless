package dev.riye.toolscreen;

import java.util.List;
import net.minecraft.util.profiling.ResultField;

public final class ProfilerSnapshot {
    private static final String[] EMPTY_NAMES = {};
    private static final double[] EMPTY_VALUES = {0};

    private ProfilerSnapshot() {}

    public static void clear() {
        NativeBridge.debugPie("", EMPTY_NAMES, EMPTY_VALUES);
    }

    public static void publish(String path, List<ResultField> fields) {
        if (fields.isEmpty()) {
            clear();
            return;
        }
        int count = fields.size() - 1;
        String[] names = new String[count];
        double[] values = new double[1 + count * 3];
        values[0] = fields.get(0).globalPercentage;
        for (int index = 0; index < count; index++) {
            ResultField row = fields.get(index + 1);
            int offset = 1 + index * 3;
            names[index] = row.name;
            values[offset] = row.percentage;
            values[offset + 1] = row.globalPercentage;
            values[offset + 2] = row.getColor();
        }
        NativeBridge.debugPie(path.replace('\u001e', '/'), names, values);
    }
}
