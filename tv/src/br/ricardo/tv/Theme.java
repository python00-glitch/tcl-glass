package br.ricardo.tv;

/** Os modos da tela: uma cor lisa, a tinta e a cor padrão do ponto. */
enum Theme {
    BLACK("black", "OLED Black", 0xff000000, 0xffffffff, 0xffffb21a, 0xffe0325f, false, .72f),
    WHITE("white", "OLED White", 0xfff4f4f6, 0xff111114, 0xffff5a36, 0xff3d6bff, true, .30f),
    GREY("grey", "OLED Grey", 0xff1b1c20, 0xfff3f3f5, 0xff8fd0ff, 0xff8a6bff, false, .55f),
    KIDS("kids", "OLED Kids", 0xffffd02e, 0xff1c1d3a, 0xffff4d5e, 0xff2a80ff, true, .30f);

    final String id, label;
    final int paper, ink, dot, deep;      // deep: segunda cor do mar de pontos
    final boolean light;
    final float shade;       // força da sombra dos cartões
    Theme(String id, String label, int paper, int ink, int dot, int deep, boolean light, float shade) {
        this.id = id; this.label = label; this.paper = paper; this.ink = ink; this.dot = dot; this.deep = deep; this.light = light; this.shade = shade;
    }
    static Theme of(String id) {
        for (Theme t : values()) if (t.id.equals(id)) return t;
        return BLACK;
    }
    /** Cor do ponto e do LED que apareça neste fundo. */
    int visible(int c) {
        float l = (.3f * (c >> 16 & 255) + .59f * (c >> 8 & 255) + .11f * (c & 255)) / 255;
        return light && l > .72f ? ink : c;
    }
    static float[] rgb(int c) { return new float[]{(c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f, (c & 255) / 255f}; }
}
