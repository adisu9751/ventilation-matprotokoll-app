package fi.nyja.ventapp;

import android.app.*;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.view.*;
import android.widget.*;
import java.io.*;
import fi.nyja.ventapp.engine.*;

final class DrawingDetail {
    private final Activity host;
    private final DrawingEntry entry;
    private final ProtocolRow row;
    private final ImageView image;
    private final TextView status;
    private final AlertDialog dialog;
    private int request;

    DrawingDetail(Activity host, DrawingEntry source, ProtocolRow row) {
        this.host=host;
        this.entry=source;
        this.row=row;
        LinearLayout body=new LinearLayout(host);
        body.setOrientation(LinearLayout.VERTICAL);
        status=new TextView(host);
        status.setPadding(24,12,24,12);
        status.setMaxLines(4);
        body.addView(status);
        image=new ImageView(host);
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        image.setContentDescription("Ritningsutsnitt med donets läge markerat");
        body.addView(image,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout controls=new LinearLayout(host);
        body.addView(controls);
        String[] names={"Översikt","Rum","Detalj"};
        float[] spans={750,320,145};
        for(int i=0;i<names.length;i++) {
            Button button=new Button(host);
            button.setAllCaps(false);
            button.setText(names[i]);
            final float span=spans[i];
            button.setOnClickListener(v->load(span));
            controls.addView(button,new LinearLayout.LayoutParams(0,-2,1));
        }
        dialog=new AlertDialog.Builder(host).setTitle("Sida "+row.page+" · "+row.room)
                .setView(body).setPositiveButton("Tillbaka till rättning",null).create();
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d->{ request++; image.setImageDrawable(null); });
        dialog.show();
        dialog.getWindow().setLayout(-1,(int)(host.getResources().getDisplayMetrics().heightPixels*.86));
        load(320);
    }

    private void load(float span) {
        int id=++request;
        status.setText("Läser ritningen…");
        new Thread(()->{
            Bitmap result;
            try { result=render(span); }
            catch(Exception | OutOfMemoryError ex) { result=null; }
            Bitmap bitmap=result;
            host.runOnUiThread(()->{
                if(id!=request || !dialog.isShowing() || host.isDestroyed()) {
                    if(bitmap!=null) bitmap.recycle();
                    return;
                }
                image.setImageBitmap(bitmap);
                status.setText(bitmap==null?"Kan inte öppna originalet. Läs in ritningen på nytt.":
                        "Orange markering vid donet · Avläst text\n"+row.raw);
            });
        }).start();
    }

    private InputStream open() throws IOException {
        return DrawingEntry.KIND_PHOTO.equals(entry.kind) && entry.photoPath!=null
                ?new FileInputStream(entry.photoPath)
                :host.getContentResolver().openInputStream(Uri.parse(entry.uri));
    }

    private synchronized Bitmap render(float span) throws Exception {
        int index=row.page-1;
        PrivacyMask mask=new PrivacyMask(entry.mask(index));
        if(entry.isPdf()) {
            try(ParcelFileDescriptor fd=host.getContentResolver().openFileDescriptor(Uri.parse(entry.uri),"r");
                PdfRenderer pdf=new PdfRenderer(fd);
                PdfRenderer.Page page=pdf.openPage(index)) {
                if(pdf.getPageCount()!=entry.masks.length) throw new IOException();
                return crop(page,null,mask,span);
            }
        }
        BitmapFactory.Options opts=new BitmapFactory.Options();
        opts.inJustDecodeBounds=true;
        try(InputStream in=open()){ BitmapFactory.decodeStream(in,null,opts); }
        opts.inJustDecodeBounds=false;
        opts.inSampleSize=1;
        while(Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>3500 && opts.inSampleSize>0)
            opts.inSampleSize*=2;
        Bitmap input;
        try(InputStream in=open()){ input=BitmapFactory.decodeStream(in,null,opts); }
        try { return crop(null,input,mask,span); } finally { if(input!=null) input.recycle(); }
    }

    private Bitmap crop(PdfRenderer.Page page,Bitmap src,PrivacyMask mask,float span) throws IOException {
        int w=page!=null?page.getWidth():src.getWidth(),h=page!=null?page.getHeight():src.getHeight();
        float units=page!=null?1:Math.max(w,h)/1000f;
        float x=(float)row.mark().x*units,y=(float)row.mark().y*units;
        if(!(x>=0 && x<=w && y>=0 && y<=h)) throw new IOException();
        int side=1440;
        float scale=side/(span*units);
        int width=Math.round(w*scale),height=Math.round(h*scale);
        int left=Math.round(x*scale)-side/2,top=Math.round(y*scale)-side/2;
        Matrix matrix=new Matrix();
        matrix.setScale(scale,scale);
        matrix.postTranslate(-left,-top);
        Bitmap out=Bitmap.createBitmap(side,side,Bitmap.Config.ARGB_8888);
        out.eraseColor(Color.WHITE);
        Canvas canvas=new Canvas(out);
        if(page!=null) page.render(out,null,matrix,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
        else canvas.drawBitmap(src,matrix,new Paint(Paint.FILTER_BITMAP_FLAG));
        PrivacyPaint.hide(out,mask,width,height,left,top);
        Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(0xffee6100);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(7);
        float radius=Math.max(50,side*13/span);
        canvas.drawCircle(side/2,side/2,radius,p);
        return out;
    }
}