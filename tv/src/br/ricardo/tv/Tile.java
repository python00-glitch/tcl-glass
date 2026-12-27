package br.ricardo.tv;

import android.content.Intent;
import android.graphics.drawable.Drawable;

final class Tile {
    final String label;
    final Drawable art;      // ícone ou banner do app
    final String icon;       // ou o nome do desenho em icons.txt
    final Intent intent;     // null = ação da própria tela (ver MainActivity)
    String about = "";       // linha pequena abaixo da palavra
    int led = 0xffffffff;
    Tile(String label, Drawable art, String icon, Intent intent) {
        this.label = label; this.art = art; this.icon = icon; this.intent = intent;
    }
}
