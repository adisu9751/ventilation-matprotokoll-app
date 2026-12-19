package fi.nyja.ventapp;

import android.graphics.*;
import fi.nyja.ventapp.engine.PrivacyMask;

final class PrivacyPaint {
    static void hide(Bitmap b,int code) {
        hide(b,new PrivacyMask(code),b.getWidth(),b.getHeight(),0,0);
    }
    static void hide(Bitmap b,PrivacyMask mask,int w,int h,int x,int y) {
        if (mask.width==0) return;
        Paint paint=new Paint();
        paint.setColor(Color.WHITE);
        paint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.SRC));
        draw(new Canvas(b),paint,mask,w,h,x,y,3);
    }
    static void draw(Canvas canvas,Paint paint,PrivacyMask mask,int w,int h,int x,int y,int pad) {
        if (mask.width==0) return;
        int left=mask.left(w)-x-pad;
        if (mask.top>0) canvas.drawRect(left,-y,w-x,mask.upper(h)-y+pad,paint);
        if (mask.bottom>0) canvas.drawRect(left,mask.lower(h)-y-pad,w-x,h-y,paint);
    }
}
