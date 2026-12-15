package fi.nyja.ventapp;

import android.app.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import fi.nyja.ventapp.engine.*;
import fi.nyja.ventapp.engine.ProtocolXlsx.DrawingSheet;
import java.util.*;

public final class RowReviewActivity extends Activity {
    private ExtractionService.State state;
    private final List<DrawingSheet> drafts = new ArrayList<>();
    private final Set<Integer> edited = new HashSet<>();
    private final List<Integer> indices = new ArrayList<>();
    private Spinner sheet;
    private CheckBox uncertain, remember;
    private ListView list;
    private Button save;
    private boolean busy;

    private Button action(String title, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(title);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        return b;
    }

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        state = ExtractionService.state();
        if (state.sheets == null || state.sheets.isEmpty()) { finish(); return; }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setId(View.generateViewId());
        setContentView(root);
        SystemBarInsets.apply(this,root.getId());
        List<String> names = new ArrayList<>();
        for (DrawingSheet s : state.sheets) {
            drafts.add(new DrawingSheet(s.sheetName,new ArrayList<>(s.rows)));
            names.add(s.sheetName);
        }
        sheet = new Spinner(this);
        sheet.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
        root.addView(sheet);
        uncertain = new CheckBox(this);
        uncertain.setText("Visa bara osäkra eller ofullständiga rader");
        uncertain.setOnClickListener(v -> refresh());
        root.addView(uncertain);
        list = new ListView(this);
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        list.setOnItemClickListener((p,v,i,id) -> edit(indices.get(i)));
        root.addView(action("+ Lägg till saknat don",v -> edit(-1)));
        remember = new CheckBox(this);
        remember.setText("Kom ihåg lokalt för samma fil och avläsning");
        remember.setChecked(true);
        root.addView(remember);
        save = action("Spara och uppdatera Excel",v -> save());
        root.addView(save);
        sheet.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> v,View row,int pos,long id) { refresh(); }
            public void onNothingSelected(AdapterView<?> v) {}
        });
        refresh();
    }

    private List<ProtocolRow> rows() { return drafts.get(sheet.getSelectedItemPosition()).rows; }
    private static String value(Object o) { return o == null ? "" : o.toString(); }
    private String side(String label,String name,String size,Double flow) {
        return name.isEmpty() ? "" : "\n" + label+"   "+name+"   "+value(size)+"   "+(flow==null?"?":flow)+" l/s";
    }

    private void refresh() {
        int position = list.getFirstVisiblePosition();
        indices.clear();
        List<String> labels = new ArrayList<>();
        String room = "";
        for (int i=0;i<rows().size();i++) {
            ProtocolRow r = rows().get(i);
            if (!r.room.isEmpty()) room=r.room;
            boolean flag = r.unsure || room.isEmpty() || (r.exhaustName.isEmpty() && r.supplyName.isEmpty())
                    || (!r.exhaustName.isEmpty() && (r.exhaustBehov==null || value(r.exhaustSize).isEmpty()))
                    || (!r.supplyName.isEmpty() && (r.supplyBehov==null || value(r.supplySize).isEmpty()));
            if (uncertain.isChecked() && !flag) continue;
            indices.add(i);
            labels.add((i+1)+"   "+room+(flag?"   • Kontrollera":"")
                    +side("Från",r.exhaustName,r.exhaustSize,r.exhaustBehov)
                    +side("Till",r.supplyName,r.supplySize,r.supplyBehov));
        }
        list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,labels));
        list.setSelection(Math.min(position,Math.max(0,labels.size()-1)));
    }

    private Double flow(String s) {
        if (s.isEmpty()) return null;
        if (!s.matches("[0-9]{1,5}([.,][0-9]+)?")) throw new NumberFormatException();
        return Double.valueOf(s.replace(',','.'));
    }

    private void edit(int index) {
        if (busy) return;
        List<ProtocolRow> data = rows();
        ProtocolRow r = index<0 ? new ProtocolRow("","",null,null,"",null,null,false,"",1) : data.get(index);
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = new LinearLayout(this);
        body.setPadding(32,8,32,8);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        String[] title={"Rum (tomt fortsätter föregående rum)","Frånluft • don","Storlek","Frånluft l/s per don",
                "Tilluft • don","Storlek","Tilluft l/s per don"};
        String[] fields={r.room,r.exhaustName,value(r.exhaustSize),value(r.exhaustBehov),
                r.supplyName,value(r.supplySize),value(r.supplyBehov)};
        EditText[] input=new EditText[7];
        for (int i=0;i<7;i++) {
            TextView label=new TextView(this);
            label.setText(title[i]);
            body.addView(label);
            input[i]=new EditText(this);
            input[i].setSingleLine();
            input[i].setText(fields[i]);
            body.addView(input[i]);
        }
        AlertDialog.Builder builder=new AlertDialog.Builder(this).setTitle(index<0?"Nytt don":"Rätta rad "+(index+1))
                .setView(scroll).setNegativeButton("Avbryt",null).setPositiveButton("Klar",null);
        if (index>=0) builder.setNeutralButton("Ta bort rad",(d,w)->{
            data.remove(index);
            if (!r.room.isEmpty() && index<data.size() && data.get(index).room.isEmpty()) {
                ProtocolRow n=data.get(index);
                data.set(index,new ProtocolRow(r.room,n.exhaustName,n.exhaustSize,n.exhaustBehov,
                        n.supplyName,n.supplySize,n.supplyBehov,n.unsure,n.unsureReason,n.confidence,n.raw));
            }
            edited.add(sheet.getSelectedItemPosition());
            refresh();
        });
        AlertDialog dialog=builder.show();
        dialog.getButton(-1).setOnClickListener(v -> {
            for(int i=0;i<7;i++) fields[i]=input[i].getText().toString().trim();
            for(int k:new int[]{1,4}) if (fields[k].isEmpty() && (!fields[k+1].isEmpty() || !fields[k+2].isEmpty())) {
                input[k].setError("Ange donnamn"); return;
            }
            if (fields[1].isEmpty() && fields[4].isEmpty() && fields[0].isEmpty()) {
                input[0].setError("Ange rum eller don"); return;
            }
            try {
                ProtocolRow changed=new ProtocolRow(fields[0],fields[1],fields[2].isEmpty()?null:fields[2],flow(fields[3]),
                        fields[4],fields[5].isEmpty()?null:fields[5],flow(fields[6]),false,"",1,r.raw);
                if(index<0) data.add(changed); else data.set(index,changed);
                edited.add(sheet.getSelectedItemPosition());
                dialog.dismiss();
                refresh();
            } catch(NumberFormatException e) { message("Ange positivt flöde utan enhet, till exempel 12,5"); }
        });
    }

    private void message(String s) { Toast.makeText(this,s,Toast.LENGTH_LONG).show(); }
    private void save() {
        if (busy) return;
        busy=true;
        save.setEnabled(false);
        boolean persist=remember.isChecked();
        new Thread(()->{
            try {
                byte[] bytes=ProtocolXlsx.build(state.template,drafts,state.fromTemplate);
                android.content.SharedPreferences.Editor prefs=getSharedPreferences("row_edits",0).edit();
                boolean complete=true;
                for(int i:edited) {
                    DrawingSheet original=state.sheets.get(i);
                    String key=original.correctionKey;
                    if (key==null) { complete=false; continue; }
                    if (persist) prefs.putString(key,DrawingMemory.encode(drafts.get(i).rows));
                    else prefs.remove(key);
                }
                boolean stored=prefs.commit() && complete;
                runOnUiThread(()->{
                    for(int i:edited) {
                        List<ProtocolRow> target=state.sheets.get(i).rows;
                        target.clear();
                        target.addAll(drafts.get(i).rows);
                    }
                    state.xlsx=bytes;
                    message(stored?"Excel uppdaterad":"Excel uppdaterad. Alla rättelser kunde inte sparas lokalt.");
                    setResult(RESULT_OK);
                    finish();
                });
            } catch(Exception e) {
                runOnUiThread(()->{ busy=false; save.setEnabled(true); message("Kunde inte uppdatera Excel. Försök igen."); });
            }
        }).start();
    }

    public void onBackPressed() {
        if (busy) return;
        if (edited.isEmpty()) { finish(); return; }
        new AlertDialog.Builder(this).setMessage("Lämna utan att spara rättelserna?")
                .setNegativeButton("Fortsätt rätta",null).setPositiveButton("Lämna",(d,w)->finish()).show();
    }
}
