package tv.nvgh;

import android.graphics.*;
import android.view.View;

final class Gear extends View {
    private final Main a;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path outline=new Path();

    Gear(Main a){
        super(a);
        this.a=a;
        setFocusable(true);
        setOnClickListener(v->a.settings.open(Preferences.ACCOUNT));
        setOnFocusChangeListener((v,f)->refresh());
        for(int i=0;i<8;i++){
            for(int j=0;j<4;j++){
                double angle=(i*45-22.5+j*11.25)*Math.PI/180;
                float r=j==1||j==2?10:7.7f;
                float x=(float)Math.cos(angle)*r,y=(float)Math.sin(angle)*r;
                if(i==0 && j==0)outline.moveTo(x,y);else outline.lineTo(x,y);
            }
        }
        outline.close();
        refresh();
    }
    void refresh(){
        setContentDescription(a.updater.available()?"Настройки · Доступно обновление":"Настройки");
        setBackground(a.bg(hasFocus()?a.colors.accent:a.colors.panel,12));
        invalidate();
    }
    @Override protected void onDraw(Canvas c){
        super.onDraw(c);
        c.save();c.translate(getWidth()/2f,getHeight()/2f);c.scale(a.scale,a.scale);
        paint.setColor(hasFocus()?a.colors.bg:Main.WHITE);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeWidth(1.7f);
        c.drawPath(outline,paint);c.drawCircle(0,0,3.2f,paint);
        if(a.updater.available()){
            paint.setStyle(Paint.Style.FILL);paint.setColor(hasFocus()?a.colors.bg:a.colors.accent);
            c.drawCircle(12,-12,3,paint);
        }
        c.restore();
    }
}
