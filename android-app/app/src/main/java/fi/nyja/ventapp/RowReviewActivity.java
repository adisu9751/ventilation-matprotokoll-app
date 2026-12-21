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
    private final Set<ProtocolRow> touched=Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<String> known=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
    private final Map<String,Boolean> updates=new HashMap<>();
    private VentCatalog catalog;
    private final Set<String> history=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);

    private Button action(String title, View.OnClickListener click) {
        Button b = new Button(this);
        b.setText(title);
        b.setAllCaps(false);
        b.setOnClickListener(click);
        return b;
    }

    protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        catalog=VentNameStore.load(this);
        history.addAll(getSharedPreferences("room_history",0).getStringSet("names",Collections.emptySet()));
        for(String label:history) known.add(ApprovedRows.name(label));
        state = ExtractionService.state();
        if (state.sheets == null || state.sheets.isEmpty()) { finish(); return; }
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setId(View.generateViewId());
        setContentView(root);
        SystemBarInsets.apply(this,root.getId());
        List<String> names = new ArrayList<>();
        for (DrawingSheet s : state.sheets) {
            drafts.add(new DrawingSheet(s.sheetName,ReviewItems.split(s.reviewRows == null ? s.rows : s.reviewRows)));
            names.add(s.sheetName);
        }
        sheet = new Spinner(this);
        sheet.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));
        root.addView(sheet);
        if (names.size()==1) sheet.setVisibility(View.GONE);
        filter = new Spinner(this);
        filter.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,
                new String[]{"Alla rader","Granska · med dina beslut","Osäkra","Godkända","Rättade och tillagda","Borttagna","Klara att godkänna","Endast ej granskade"}));
        filter.setSelection(1);
        root.addView(filter);
        root.addView(action("Rumslista",v->roomList(null)));
        summary = new TextView(this);
        summary.setPadding(24,12,24,12);
        summary.setTextSize(15);
        root.addView(summary);
        list = new ListView(this);
        root.addView(list,new LinearLayout.LayoutParams(-1,0,1));
        list.setOnItemClickListener((p,v,i,id) -> choose(indices.get(i)));
        root.addView(action("+ Lägg till saknat don",v -> new AlertDialog.Builder(this).setTitle("Nytt don").setItems(
                new String[]{"Frånluft","Tilluft"}, (d,i)->edit(-1,i==1)).show()));
        remember = new CheckBox(this);
        remember.setText("Spara beslut, rum och don på enheten");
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
        RoomScan.sort(rows());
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
            if (mode==5 && !r.deleted()) continue;
            if (mode==1 && !r.decision.isEmpty() && !touched.contains(r)) continue;
            if (mode==6 && !QuickReview.ready(r,known,catalog)) continue;
            if (mode==7 && !r.decision.isEmpty()) continue;
            if (mode==3 && !r.decision.equals("ok") && !r.decision.equals("auto")) continue;
            if (mode==4 && !r.decision.equals("edit")) continue;
            boolean flag = r.unsure || room.isEmpty() || (r.exhaustName.isEmpty() && r.supplyName.isEmpty())
                    || (!r.exhaustName.isEmpty() && (r.exhaustBehov==null || value(r.exhaustSize).isEmpty()))
                    || (!r.supplyName.isEmpty() && (r.supplyBehov==null || value(r.supplySize).isEmpty()));
            if (mode==2 && (!flag || !r.decision.isEmpty())) continue;
            indices.add(i);
            String status=r.deleted()?"Borttagen":r.decision.equals("ok")?"Godkänd":
                    r.decision.equals("auto")?"Tidigare godkänd kombination":r.decision.equals("edit")?"Rättad":flag?"Kontrollera":"Ej granskad";
            labels.add((r.page>0?"Sida "+r.page+"  ·  ":"")+(room.isEmpty()?"Rum saknas":room)+"  ·  "+status
                    +side("Från",r.exhaustName,r.exhaustSize,r.exhaustBehov)
                    +side("Till",r.supplyName,r.supplySize,r.supplyBehov)
                    +(r.decision.isEmpty() && !r.unsureReason.isEmpty()?"\n"+r.unsureReason:""));
        }
        summary.setText((labels.isEmpty()?"Inga träffar":labels.size()+" visas")+"   ·   "+left+" kvar   ·   "+deleted+" borttagna");
        list.setAdapter(new ArrayAdapter<String>(this,android.R.layout.simple_list_item_1,labels){
            @Override public View getView(int at,View recycled,ViewGroup parent) {
                int index=indices.get(at);
                ProtocolRow item=rows().get(index);
                boolean done=!item.decision.isEmpty();
                boolean ready=QuickReview.ready(item,known,catalog);
                LinearLayout card=new LinearLayout(getContext());
                card.setGravity(Gravity.CENTER_VERTICAL);
                card.setBackgroundColor(item.deleted()?0xffffdddd:done?0xffd5f5df:ready?0xffedf5ff:0xfffff3d9);
                TextView text=new TextView(getContext());
                text.setTextColor(item.deleted()?0xff841b25:done?0xff09532b:0xff15283b);
                text.setTextSize(15);
                text.setPadding(24,28,12,28);
                text.setText(getItem(at));
                card.addView(text,new LinearLayout.LayoutParams(0,-2,1));
                card.setOnClickListener(v->choose(index));
                if(ready || item.deleted()) {
                    Button quick=action(ready?"Godkänn":"Återställ",v->{
                        if(busy || index>=rows().size() || rows().get(index)!=item) return;
                        replace(index,item.review(item.room,ready?"ok":item.decision.substring(1),item.page));
                    });
                    quick.setContentDescription(quick.getText()+" "+item.room+" "+item.exhaustName+item.supplyName);
                    quick.setTextColor(0xffffffff);
                    quick.setBackgroundColor(ready?0xff14683c:0xff902536);
                    card.addView(quick);
                }
                return card;
            }
        });
        list.setSelection(Math.min(position,Math.max(0,labels.size()-1)));
    }

    private void choose(int index) {
        if (busy) return;
        ProtocolRow row=rows().get(index);
        if (!row.deleted()) { edit(index,!row.supplyName.isEmpty()); return; }
        new AlertDialog.Builder(this).setTitle(row.room).setMessage("Återställ donet?")
                .setPositiveButton("Återställ",(d,w)->replace(index,row.review(row.room,row.decision.substring(1),row.page)))
                .setNegativeButton("Avbryt",null).show();
    }

    private void replace(int index,ProtocolRow item) {
        if(index>=0) {
            String old=ApprovedRows.key(rows().get(index));
            if(old!=null) updates.put(old,false);
        }
        String key=ApprovedRows.key(item);
        if(key!=null && !item.deleted() && !item.decision.isEmpty()) updates.put(key,true);
        touched.add(item);
        if(!item.deleted() && !item.decision.isEmpty()) known.add(ApprovedRows.name(item.room));
        if (index<0) rows().add(item); else rows().set(index,item);
        edited.add(sheet.getSelectedItemPosition());
        refresh();
    }

    private Double flow(String s) {
        if (s.isEmpty()) return null;
        if (!s.matches("[0-9]{1,5}([.,][0-9]+)?")) throw new NumberFormatException();
        return Double.valueOf(s.replace(',','.'));
    }

    private AutoCompleteTextView field(LinearLayout body,String title,String initial, Collection<String> options) {
        TextView label=new TextView(this);
        label.setText(title);
        body.addView(label);
        AutoCompleteTextView input=new AutoCompleteTextView(this);
        input.setSingleLine();
        input.setText(initial,false);
        if (options!=null) {
            input.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_dropdown_item_1line,new ArrayList<>(options)));
            input.setThreshold(1);
        }
        body.addView(input);
        return input;
    }

    private void roomList(AutoCompleteTextView field) {
        Set<String> names=LatinScript.roomNames();
        for(String saved:history) names.add(ApprovedRows.name(saved));
        for(DrawingSheet draft:drafts) for(ProtocolRow item:draft.rows)
            if(!item.deleted() && ("edit".equals(item.decision) || "ok".equals(item.decision)))
                names.add(ApprovedRows.name(item.room));
        names.remove("");
        LinearLayout box=new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        EditText search=new EditText(this);
        search.setHint("Sök namn eller förkortning");
        search.setSingleLine();
        box.addView(search);
        ListView results=new ListView(this);
        ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,new ArrayList<>(names));
        results.setAdapter(adapter);
        box.addView(results,new LinearLayout.LayoutParams(-1,0,1));
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(android.text.Editable s){}
            public void onTextChanged(CharSequence s,int a,int b,int c){adapter.getFilter().filter(s);}
        });
        AlertDialog picker=new AlertDialog.Builder(this).setTitle("Rumslista · "+names.size())
                .setView(box).setNegativeButton("Stäng",null).create();
        picker.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        picker.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if(field!=null) results.setOnItemClickListener((parent,v,i,id)->{
            String code=ApprovedRows.number(field.getText().toString());
            field.setText((code.isEmpty()?"":code+" ")+adapter.getItem(i),false);
            picker.dismiss();
        });
        picker.show();
        picker.getWindow().setLayout(-1,(int)(getResources().getDisplayMetrics().heightPixels*.75));
    }

    private void edit(int index,boolean supply) {
        if (busy) return;
        List<ProtocolRow> data=rows();
        ProtocolRow r=index<0?new ProtocolRow("","",null,null,"",null,null,false,"",1):data.get(index);
        ScrollView scroll=new ScrollView(this);
        LinearLayout body=new LinearLayout(this);
        int gap=(int)(20*getResources().getDisplayMetrics().density);
        body.setPadding(gap,gap/2,gap,0);
        body.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(body);
        LinearLayout panel=new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        Set<String> names=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (VentCatalog.Row n:supply?catalog.tilluftRows():catalog.franluftRows()) {
            if (n.enabled) names.add(n.key);
        }
        Set<String> rooms=new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        rooms.addAll(history);
        rooms.addAll(LatinScript.roomNames());
        if(index>=0) {
            int source=state.sheets.get(sheet.getSelectedItemPosition()).sourceIndex;
            if(r.mark()!=null && state.sources!=null && source>=0 && source<state.sources.size()) {
                DrawingDetail detail=new DrawingDetail(this,state.sources.get(source),r);
                panel.addView(detail.body,new LinearLayout.LayoutParams(-1,0,46));
            } else {
                TextView missing=new TextView(this);
                missing.setText("Ingen säker position för raden. "+r.raw);
                body.addView(missing);
            }
        }
        for (ProtocolRow item:data) {
            if (!item.deleted() && !item.room.isEmpty() && !"okänt utrymme".equals(item.room)) rooms.add(item.room);
            if (!item.deleted() && item.decision.equals("edit")) names.add(supply?item.supplyName:item.exhaustName);
        }
        names.remove("");
        AutoCompleteTextView room=field(body,"Rum",r.room,rooms);
        body.addView(action("Välj från rumslista",v->roomList(room)));
        String original=supply?r.supplyName:r.exhaustName;
        AutoCompleteTextView name=field(body,"Don",original,names);
        name.setOnClickListener(v->name.showDropDown());
        TextView label=new TextView(this);
        label.setText("Storlek (mm)");
        body.addView(label);
        List<String> options=new ArrayList<>(ReviewItems.SIZES);
        options.add(0,"Välj storlek");
        Spinner size=new Spinner(this);
        size.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,options));
        size.setSelection(Math.max(0,options.indexOf(supply?r.supplySize:r.exhaustSize)));
        body.addView(size);
        Double previous=supply?r.supplyBehov:r.exhaustBehov;
        AutoCompleteTextView need=field(body,"Behov (l/s)",value(previous),null);
        need.setInputType(android.text.InputType.TYPE_CLASS_NUMBER | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
        Dialog dialog=new Dialog(this,android.R.style.Theme_Material_Light_NoActionBar);
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                |WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        TextView heading=new TextView(this);
        heading.setText((supply?"Tilluft":"Frånluft")+(r.page>0?" · Sida "+r.page:"")+"   "+r.room);
        heading.setSingleLine();
        heading.setPadding(gap,8,gap,8);
        panel.addView(heading,0);
        panel.addView(scroll,new LinearLayout.LayoutParams(-1,0,54));
        LinearLayout actions=new LinearLayout(this);
        panel.addView(actions);
        actions.addView(action("Avbryt",v->dialog.dismiss()),new LinearLayout.LayoutParams(0,-2,1));
        if(index>=0) {
            body.addView(action("Markera som ej granskad",v->{
                replace(index,r.review(r.room,"",r.page)); dialog.dismiss();
            }));
            Button remove=action("Ta bort",v->{
                replace(index,r.review(r.room,"-"+r.decision,r.page)); dialog.dismiss();
            });
            remove.setBackgroundColor(0xff982839);
            remove.setTextColor(0xffffffff);
            actions.addView(remove,new LinearLayout.LayoutParams(0,-2,1));
        }
        Button approve=action(index<0?"Lägg till":"Godkänn",null);
        approve.setBackgroundColor(0xff14683c);
        approve.setTextColor(0xffffffff);
        actions.addView(approve,new LinearLayout.LayoutParams(0,-2,1.2f));
        panel.setId(View.generateViewId());
        dialog.setContentView(panel);
        panel.setFitsSystemWindows(true);
        dialog.show();
        dialog.getWindow().setLayout(-1,-1);
        approve.setOnClickListener(v->{
            String place=room.getText().toString().trim();
            String key=VentCatalog.normalizeKey(name.getText().toString());
            if (place.isEmpty()) { room.setError("Ange rum"); return; }
            if (!key.matches("[A-Z0-9][A-Z0-9-]{1,15}") || !key.matches(".*[A-Z].*")) {
                name.setError("Ange donnamn med 2–16 tecken, t.ex. KSO"); return;
            }
            String diameter=size.getSelectedItemPosition()==0?null:(String)size.getSelectedItem();
            Double amount;
            try { amount=flow(need.getText().toString().trim()); }
            catch(NumberFormatException e) { need.setError("Ange exempelvis 12,5"); return; }
            if(diameter==null) { message("Välj storlek"); return; }
            if(amount==null || !(amount>0)) { need.setError("Ange behov över 0 l/s"); return; }
            if(place.equalsIgnoreCase("okänt utrymme")) { room.setError("Ange rum"); return; }
            boolean changed=index<0 || !place.equals(r.room) || !key.equalsIgnoreCase(original)
                    || !Objects.equals(diameter,supply?r.supplySize:r.exhaustSize) || !Objects.equals(amount,previous);
            String status=changed || "edit".equals(r.decision)?"edit":"ok";
            int page=index<0 && !data.isEmpty()?Collections.max(data,(a,b)->Integer.compare(a.page,b.page)).page:r.page;
            String saved=key.equalsIgnoreCase(original)?original:key;
            replace(index,new ProtocolRow(place,supply?"":saved,supply?null:diameter,supply?null:amount,
                    supply?saved:"",supply?diameter:null,supply?amount:null,false,"",1,r.raw).review(place,status,page).marks(r.exhaustMark,r.supplyMark));
            dialog.dismiss();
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
                    output.add(new DrawingSheet(draft.sheetName,ReviewItems.excel(draft.rows)));
                }
                byte[] bytes=ProtocolXlsx.build(state.template,output,state.fromTemplate);
                android.content.SharedPreferences.Editor prefs=getSharedPreferences("row_edits",0).edit();
                if(persist) {
                    Set<String> approved=DrawingMemory.approved(this);
                    for(Map.Entry<String,Boolean> update:updates.entrySet()) {
                        if(update.getValue()) approved.add(update.getKey());
                        else approved.remove(update.getKey());
                    }
                    prefs.putStringSet("approved_v1",approved);
                }
                boolean complete=true;
                for(int i:edited) {
                    DrawingSheet original=state.sheets.get(i);
                    String key=original.correctionKey;
                    if (key==null) { complete=false; continue; }
                    if (persist) prefs.putString(key,DrawingMemory.encode(drafts.get(i).rows));

                }
                VentCatalog updated=catalog;
                Set<String> savedRooms=new HashSet<>(history);
                for (int i:edited) for (ProtocolRow item:drafts.get(i).rows) {
                    if (item.deleted() || item.decision.isEmpty()) continue;
                    if (!item.room.isEmpty() && !"okänt utrymme".equalsIgnoreCase(item.room)) savedRooms.add(item.room);
                    boolean supply=!item.supplyName.isEmpty();
                    updated=updated.remember(supply?item.supplyName:item.exhaustName,supply);
                }
                if (persist) VentNameStore.save(this,updated);
                boolean roomsStored=!persist || getSharedPreferences("room_history",0).edit().putStringSet("names",savedRooms).commit();
                boolean stored=prefs.commit() && complete && roomsStored;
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
