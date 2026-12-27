package br.ricardo.tv;

import android.graphics.drawable.Drawable;
import java.util.ArrayList;
import java.util.List;

/** Uma lista no painel de vidro. A palavra grande vira o título e o ponto marca a linha. */
final class Panel {
    static final int LINES = 9;
    static final float X = 812, Y = 112, W = 698, ROW = 62, PAD = 24;

    static final class Item {
        final String label;
        String detail = "";
        volatile Drawable icon;
        android.content.pm.ResolveInfo app;      // ícone carregado só quando a linha aparece
        boolean checked, stay;       // stay: não fecha o painel ao escolher
        int level = -1;              // 0..10: linha com medidor, mudada com as setas
        Runnable action;
        Changed changed;
        Item(String label, Runnable action) { this.label = label; this.action = action; }
        Item detail(String d) { detail = d; return this; }
        Item stay() { stay = true; return this; }
        Item checked(boolean c) { checked = c; return this; }
    }
    interface Changed { void to(int level); }

    String title, about = "", more = "";
    final List<Item> items = new ArrayList<>();
    int sel;
    Runnable closed;
    Panel(String title) { this.title = title; }
    Item add(String label, Runnable action) { Item i = new Item(label, action); items.add(i); return i; }

    static float height(int n) { return Math.min(n, LINES) * ROW + PAD * 2; }
    /** Primeira linha visível (em linhas) para a escolhida ficar no meio quando a lista rola. */
    static float scroll(int sel, int n) { return Math.max(0, Math.min(n - LINES, sel - LINES / 2)); }
}
