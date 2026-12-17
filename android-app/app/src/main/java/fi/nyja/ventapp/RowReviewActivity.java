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
    private Spinner filter;
    private TextView summary;
    private CheckBox remember;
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
            drafts.add(new DrawingSheet(s.sheetName,new ArrayList<>(s.reviewRows == null ? s.rows : s.reviewRows)));
            names.add(s.sheetName);
        }
        sheet = new Spinner(this);
        sheet.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
        root.addView(sheet);
        if (names.size()==1) sheet.setVisibility(View.GONE);
        filter = new Spinner(this);
        filter.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Alla aktiva rader","Ej granskade","Osäkra","Godkända","Rättade och tillagda","Borttagna"}));
        root.addView(filter);
        summary = new TextView(this);
        summary.setPadding(24,12,24,12);
        summary.setTextSize(15);
        root.addView(summary);
        list = new ListView(this);
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        list.setOnItemClickListener((p,v,i,id) -> choose(indices.get(i)));
        root.addView(action("+ Lägg till saknat don",v -> edit(-1)));
        remember = new CheckBox(this);
        remember.setText("Minns beslut för samma fil och avläsning");
        remember.setChecked(true);
        root.addView(remember);
        save = action("Spara och uppdatera Excel",v -> save());
        root.addView(save);
        AdapterView.OnItemSelectedListener selection = new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> v,View row,int pos,long id) { refresh(); list.setSelection(0); }
            public void onNothingSelected(AdapterView<?> v) {}
        };
        sheet.setOnItemSelectedListener(selection);
        filter.setOnItemSelectedListener(selection);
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
        int page=-1, left=0, deleted=0;
        int mode=filter.getSelectedItemPosition();
        for (int i=0;i<rows().size();i++) {
            ProtocolRow r = rows().get(i);
            if (r.page!=page || !r.room.isEmpty()) room=r.room;
            page=r.page;
            if (r.deleted()) deleted++;
            if (r.decision.isEmpty()) left++;
            if (r.deleted() != (mode==5)) continue;
            if (mode==1 && !r.decision.isEmpty()) continue;
            if (mode==3 && !r.decision.equals("ok")) continue;
            if (mode==4 && !r.decision.equals("edit")) continue;
            boolean flag = r.unsure || room.isEmpty() || (r.exhaustName.isEmpty() && r.supplyName.isEmpty())
                    || (!r.exhaustName.isEmpty() && (r.exhaustBehov==null || value(r.exhaustSize).isEmpty()))
                    || (!r.supplyName.isEmpty() && (r.supplyBehov==null || value(r.supplySize).isEmpty()));
            if (mode==2 && (!flag || !r.decision.isEmpty())) continue;
            indices.add(i);
            String status=r.deleted()?"Borttagen":r.decision.equals("ok")?"Godkänd":
                    r.decision.equals("edit")?"Rättad":flag?"Kontrollera":"Ej granskad";
            labels.add((r.page>0?"Sida "+r.page+"  ·  ":"")+(room.isEmpty()?"Rum saknas":room)+"  ·  "+status
                    +side("Från",r.exhaustName,r.exhaustSize,r.exhaustBehov)
                    +side("Till",r.supplyName,r.supplySize,r.supplyBehov)
                    +(r.decision.isEmpty() && !r.unsureReason.isEmpty()?"\n"+r.unsureReason:""));
        }
        summary.setText((labels.isEmpty()?"Inga träffar":labels.size()+" visas")+"   ·   "+left+" kvar   ·   "+deleted+" borttagna");
        list.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,labels));
        list.setSelection(Math.min(position,Math.max(0,labels.size()-1)));
    }

    private void choose(int index) {
        if (busy) return;
        ProtocolRow r=rows().get(index);
        String[] actions=r.deleted()?new String[]{"Återställ rad"}:
                new String[]{"Godkänn","Rätta","Ta bort från Excel","Markera som ej granskad"};
        AlertDialog.Builder b=new AlertDialog.Builder(this).setTitle("Rad "+(index+1))
                .setNegativeButton("Avbryt",null);
        if (!r.raw.isEmpty()) b.setTitle("Rad "+(index+1)+"  ·  "+r.raw);
        b.setItems(actions,(dialog,which)->{
            if (!r.deleted() && which==1) { edit(index); return; }
            String status=r.deleted()?r.decision.substring(1):which==0?"ok":which==2?"-"+r.decision:"";
            rows().set(index,r.review(r.room,status,r.page));
            edited.add(sheet.getSelectedItemPosition());
            refresh();
        }).show();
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
                        fields[4],fields[5].isEmpty()?null:fields[5],flow(fields[6]),false,"",1,r.raw).review(fields[0],"edit",
                                index<0 && !data.isEmpty()?data.get(data.size()-1).page:r.page);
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
                List<DrawingSheet> output=new ArrayList<>();
                for (DrawingSheet draft:drafts) {
                    output.add(new DrawingSheet(draft.sheetName,ProtocolRow.exported(draft.rows)));
                }
                byte[] bytes=ProtocolXlsx.build(state.template,output,state.fromTemplate);
                android.content.SharedPreferences.Editor prefs=getSharedPreferences("row_edits",0).edit();
                boolean complete=true;
                for(int i:edited) {
                    DrawingSheet original=state.sheets.get(i);
                    String key=original.correctionKey;
                    if (key==null) { complete=false; continue; }
                    if (persist) prefs.putString(key,DrawingMemory.encode(drafts.get(i).rows));

                }
                boolean stored=prefs.commit() && complete;
                runOnUiThread(()->{
                    for(int i:edited) {
                        List<ProtocolRow> target=state.sheets.get(i).rows;
                        target.clear();
                        target.addAll(output.get(i).rows);
                        state.sheets.get(i).reviewRows=new ArrayList<>(drafts.get(i).rows);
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
