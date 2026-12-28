package br.ricardo.tv;
import java.util.*;
public final class Demo {
    public static Pill pill(final int[] got) {
        Pill p = new Pill(new Pill.Act() { @Override public void done(Pill.Item i, int o) { got[0] = i.id; got[1] = o; } });
        p.items.add(new Pill.Item(0, "Som", Icons.SOUND).options(Arrays.asList("Som original", "Vozes claras", "Cinema"), 1));
        p.items.add(new Pill.Item(1, "Wi-Fi", Icons.WIFI)); p.items.add(new Pill.Item(2, "Ajustes da TCL", Icons.TUNE));
        return p;
    }
}
