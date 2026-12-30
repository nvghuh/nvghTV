package tv.nvgh;

/** Fixed dark canvases keep video, overlay controls and QR codes readable on TVs. */
enum Palette {
    GRAPHITE("Графит", 0xff101113, 0xff17191c, 0xff1d1f22, 0xff263c34, 0xffa1f3cc, 0xffaaaeb5),
    MIDNIGHT("Полночь", 0xff080f1c, 0xff101d31, 0xff17263c, 0xff1d4264, 0xff8ad9ff, 0xffb1c3de),
    PLUM("Слива", 0xff160f1d, 0xff22182e, 0xff2e203c, 0xff4a2d5a, 0xffe6afff, 0xffcbb9d5),
    AMBER("Янтарь", 0xff18130f, 0xff241c16, 0xff31261c, 0xff52391f, 0xffffce82, 0xffd5c2ae);

    final String title;
    final int bg, surface, panel, selected, accent, muted;
    Palette(String title,int bg,int surface,int panel,int selected,int accent,int muted){
        this.title=title;this.bg=bg;this.surface=surface;this.panel=panel;
        this.selected=selected;this.accent=accent;this.muted=muted;
    }
    static Palette read(String value){
        for(Palette p:values()) if(p.name().equals(value))return p;
        return GRAPHITE;
    }
    int translate(int value,Palette next){
        if(value==bg)return next.bg;
        if(value==surface)return next.surface;
        if(value==panel)return next.panel;
        if(value==selected)return next.selected;
        if(value==accent)return next.accent;
        return value==muted?next.muted:value;
    }
}
