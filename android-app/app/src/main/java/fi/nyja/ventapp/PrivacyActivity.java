package fi.nyja.ventapp;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.pdf.PdfRenderer;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.util.Arrays;
import java.io.*;
import java.util.concurrent.*;
import fi.nyja.ventapp.engine.PrivacyMask;

public final class PrivacyActivity extends Activity {
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private DrawingEntry source;
    private int[] codes;
    private int page, position;
    private PageView preview;
    private Button previous,next,save,all;
    private TextView title,description;
    private CheckBox off;
    private SeekBar width,top,bottom;
    private boolean ready,setting;
    private int dp(int value) { return Math.round(value*getResources().getDisplayMetrics().density); }
    private LinearLayout row() {
        LinearLayout l=new LinearLayout(this);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }
    private void flex(LinearLayout l,View child) { l.addView(child,new LinearLayout.LayoutParams(0,-2,1)); }
    private TextView label(String text) {
        TextView t=new TextView(this);
        t.setText(text); t.setTextSize(15); t.setTextColor(Color.rgb(24,49,64));
        return t;
    }
    private Button button(String text,View.OnClickListener action) {
        Button b=new Button(this);
        b.setText(text); b.setAllCaps(false); b.setOnClickListener(action);
        return b;
    }
    private SeekBar slider(LinearLayout root,String text,int max) {
        LinearLayout r=row();
        r.addView(label(text),new LinearLayout.LayoutParams(dp(94),-2));
        SeekBar s=new SeekBar(this);
        s.setMax(max); s.setContentDescription(text);
        s.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar s){}
            public void onStopTrackingTouch(SeekBar s){}
            public void onProgressChanged(SeekBar s,int progress,boolean user) { if(user) changed(); }
        });
        r.addView(s,new LinearLayout.LayoutParams(0,dp(40),1));
        root.addView(r);
        return s;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        source=getIntent().getParcelableExtra("drawing");
        position=getIntent().getIntExtra("position",-1);
        if (source==null) { finish(); return; }
        codes=source.masks;
        LinearLayout root=row();
        root.setOrientation(LinearLayout.VERTICAL);
        root.setId(View.generateViewId());
        root.setBackgroundColor(Color.rgb(245,248,250));
        setContentView(root);
        SystemBarInsets.apply(this,root.getId());
        LinearLayout nav=row();
        previous=button("‹",v->load(page-1));
        next=button("›",v->load(page+1));
        previous.setContentDescription("Föregående sida");
        next.setContentDescription("Nästa sida");
        nav.addView(previous); title=label("Läser sida…"); title.setGravity(Gravity.CENTER);
        flex(nav,title); nav.addView(next); root.addView(nav);
        preview=new PageView();
        root.addView(preview,new LinearLayout.LayoutParams(-1,0,1));
        ScrollView controls=new ScrollView(this);
        LinearLayout panel=row();
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(12),dp(4),dp(12),0);
        controls.addView(panel);
        root.addView(controls,new LinearLayout.LayoutParams(-1,0,1));
        description=label("Blå yta hoppas över. Håll på bilden för att se originalet.");
        panel.addView(description);
        width=slider(panel,"Bredd",89);
        top=slider(panel,"Övre hörn",99);
        bottom=slider(panel,"Nedre hörn",99);
        off=new CheckBox(this);
        off.setText("Läs hela sidan utan skydd");
        off.setTextColor(Color.rgb(136,47,24));
        off.setOnCheckedChangeListener((b,on)->changed());
        panel.addView(off);
        all=button("Använd samma skydd på alla sidor",v->{
            if (!ready || !valid()) return;
            new AlertDialog.Builder(this).setMessage("Ersätt markeringarna på alla "+codes.length+
                    " sidor i den här filen? Kontrollera att ritningshuvudet ligger på samma plats.")
                    .setPositiveButton("Använd på alla",(d,i)->{Arrays.fill(codes,code()); finishWithMasks();})
                    .setNegativeButton("Avbryt",null).show();
        });
        panel.addView(all);
        save=button("Godkänn sida",v->{
            if (!ready || !valid()) return;
            codes[page]=code();
            for(int j=1;j<codes.length;j++) {
                int i=(page+j)%codes.length;
                if(codes[i]<0) {load(i);return;}
            }
            finishWithMasks();
        });
        save.setBackgroundResource(R.drawable.bg_button_primary);
        save.setTextColor(Color.WHITE);
        root.addView(save,new LinearLayout.LayoutParams(-1,dp(54)));
        load(0);
    }

    private int code() {
        return off.isChecked()?0:PrivacyMask.encode(width.getProgress()+1,top.getProgress(),bottom.getProgress());
    }
    private boolean valid() {
        if (code()!=0 || off.isChecked()) return true;
        Toast.makeText(this,"Välj en yta eller godkänn uttryckligen hela sidan.",Toast.LENGTH_LONG).show();
        return false;
    }
    private void changed() {
        if (!ready || setting) return;
        codes[page]=-1;
        boolean enabled=!off.isChecked();
        width.setEnabled(enabled); top.setEnabled(enabled); bottom.setEnabled(enabled);
        description.setText(enabled?"Blå yta hoppas över. Håll på bilden för originalet.\nBredd "+(width.getProgress()+1)+
                " %   ·   Uppe "+top.getProgress()+" %   ·   Nere "+bottom.getProgress()+" %":
                "Hela sidan läses, även ritningshuvudet.");
        all.setEnabled(enabled && code()!=0);
        preview.invalidate();
    }

    private void finishWithMasks() {
        setResult(RESULT_OK,new Intent().putExtra("position",position).putExtra("masks",codes));
        finish();
    }
    private void load(int number) {
        ready=false;
        previous.setEnabled(false); next.setEnabled(false); save.setEnabled(false); all.setEnabled(false);
        preview.picture=null; preview.original=false; preview.invalidate();
        title.setText("Läser sida…");
        worker.execute(()->{
            try {
                Bitmap b;
                int count;
                Uri uri=Uri.parse(source.uri);
                if (source.isPdf()) {
                    try (ParcelFileDescriptor fd=getContentResolver().openFileDescriptor(uri,"r");
                         PdfRenderer pdf=new PdfRenderer(fd);
                         PdfRenderer.Page p=pdf.openPage(number)) {
                        count=pdf.getPageCount();
                        float scale=2000f/Math.max(p.getWidth(),p.getHeight());
                        b=Bitmap.createBitmap(Math.max(1,Math.round(p.getWidth()*scale)),
                            Math.max(1,Math.round(p.getHeight()*scale)),Bitmap.Config.ARGB_8888);
                        b.eraseColor(Color.WHITE);
                        p.render(b,null,null,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY);
                    }
                } else {
                    count=1;
                    BitmapFactory.Options opts=new BitmapFactory.Options();
                    opts.inJustDecodeBounds=true;
                    try(InputStream in=getContentResolver().openInputStream(uri)){BitmapFactory.decodeStream(in,null,opts);}
                    opts.inSampleSize=1;
                    while (Math.max(opts.outWidth,opts.outHeight)/opts.inSampleSize>2200) opts.inSampleSize*=2;
                    opts.inJustDecodeBounds=false;
                    try(InputStream in=getContentResolver().openInputStream(uri)){b=BitmapFactory.decodeStream(in,null,opts);}
                    if(b==null) throw new IOException();
                }
                if(count>20000) throw new IOException();
                runOnUiThread(()->showPage(number,b,count));
            } catch(Exception | OutOfMemoryError error) {
                runOnUiThread(()->{
                    if(isDestroyed() || isFinishing()) return;
                    Toast.makeText(this,"Förhandsvisningen misslyckades. Avläsningen stoppades.",Toast.LENGTH_LONG).show();
                    finish();
                });
            }
        });
    }

    private void showPage(int n,Bitmap b,int count) {
        if(isDestroyed() || isFinishing()) return;
        if(codes==null || codes.length!=count) {codes=new int[count];Arrays.fill(codes,-1);}
        page=n;
        int saved=codes[n];
        PrivacyMask m=new PrivacyMask(saved<=0?PrivacyMask.DEFAULT:saved);
        setting=true;
        width.setProgress(m.width-1); top.setProgress(m.top); bottom.setProgress(m.bottom);
        off.setChecked(saved==0);
        setting=false;
        preview.picture=b; ready=true;
        changed();
        codes[n]=saved;
        title.setText("Ritning "+(position+1)+"  ·  "+(n+1)+" / "+count);
        previous.setEnabled(n>0); next.setEnabled(n+1<count);
        save.setEnabled(true);
        save.setText(count==1?"Godkänn avläsningsyta":"Godkänn sida och fortsätt");
        all.setVisibility(count>1?View.VISIBLE:View.GONE);
    }

    @Override protected void onDestroy() {worker.shutdownNow();super.onDestroy();}

    private final class PageView extends View {
        Bitmap picture;
        boolean original;
        PageView(){super(PrivacyActivity.this);setBackgroundColor(Color.rgb(28,48,62));}
        @Override public boolean onTouchEvent(MotionEvent event) {
            original=event.getActionMasked()==MotionEvent.ACTION_DOWN || event.getActionMasked()==MotionEvent.ACTION_MOVE;
            invalidate(); return true;
        }
        @Override protected void onDraw(Canvas c) {
            if(picture==null) return;
            int w=picture.getWidth(),h=picture.getHeight();
            float s=Math.min(getWidth()/(float)w,getHeight()/(float)h);
            c.save();
            c.translate((getWidth()-w*s)/2,(getHeight()-h*s)/2);
            c.scale(s,s);
            c.drawBitmap(picture,null,new Rect(0,0,w,h),new Paint(Paint.FILTER_BITMAP_FLAG));
            if(!original) {
                Paint p=new Paint();
                p.setColor(Color.rgb(0,104,145));
                PrivacyPaint.draw(c,p,new PrivacyMask(code()),w,h,0,0,0);
            }
            c.restore();
        }
    }
}
