package fi.nyja.ventapp.engine;

import java.util.*;

public final class PrivacyMask {
    public final int width,top,bottom;
    public static final int DEFAULT=252030;
    public static final int OFF=0;
    public PrivacyMask(int code) {
        if (code<0 || code>999999) throw new IllegalArgumentException("Ogiltigt skydd");
        width=code/10000;
        top=(code/100)%100;
        bottom=code%100;
        if (code!=0 && (width==0 || top+bottom==0)) throw new IllegalArgumentException("Ogiltig yta");
    }
    public static int encode(int width,int top,int bottom) {
        if(width<1 || width>99 || top<0 || top>99 || bottom<0 || bottom>99)
            throw new IllegalArgumentException();
        return top+bottom==0?OFF:width*10000+top*100+bottom;
    }
    public int left(int w) { return (int)Math.floor(w*(100-width)/100.0); }
    public int upper(int h) { return (int)Math.ceil(h*top/100.0); }
    public int lower(int h) { return (int)Math.floor(h*(100-bottom)/100.0); }

    public boolean coversTile(int x,int y,int tw,int th,int w,int h) {
        return width>0 && x>=left(w) && (top+bottom>=100 || y+th<=upper(h) || y>=lower(h));
    }

    // PDFBox y is the baseline. Reject whole words intersecting a protected edge.
    public List<OcrToken> visible(List<OcrToken> words,float w,float h) {
        List<OcrToken> result=new ArrayList<>();
        if (!(w>0 && h>0)) return result;
        for (OcrToken t:words) {
            double right=t.x+t.w/2+3;
            double y0=t.y-2*t.h-3, y1=t.y+t.h+3;
            if (!(t.x>=0 && t.x<=w && t.y>=0 && t.y<=h && t.w>0 && t.h>0)) continue;
            if (width>0 && right>=w*(100-width)/100.0 &&
                    ((top>0 && y0<=h*top/100.0) || (bottom>0 && y1>=h*(100-bottom)/100.0))) continue;
            result.add(t);
        }
        return result;
    }
}
