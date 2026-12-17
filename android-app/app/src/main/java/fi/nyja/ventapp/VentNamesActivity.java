package fi.nyja.ventapp;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.Switch;
import android.widget.TextView;

import fi.nyja.ventapp.engine.VentCatalog;

/** Edit the vent names the next extraction will search for. */
public class VentNamesActivity extends Activity {
    private VentCatalog catalog;
    private LinearLayout supplyList;
    private LinearLayout exhaustList;
    private TextView countView;
    private TextView errorView;
    private EditText nameField;
    private RadioButton typeSupply;
    private boolean ignoreSwitch;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(AppLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        setContentView(R.layout.activity_vent_names);
        SystemBarInsets.apply(this, R.id.ventNamesRoot);
        catalog = VentNameStore.load(this);
        supplyList = findViewById(R.id.supplyList);
        exhaustList = findViewById(R.id.exhaustList);
        countView = findViewById(R.id.ventCount);
        errorView = findViewById(R.id.ventError);
        nameField = findViewById(R.id.newVentName);
        nameField.addTextChangedListener(new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            public void afterTextChanged(android.text.Editable s) {}
            public void onTextChanged(CharSequence s,int start,int before,int count) {
                errorView.setText("");
                render();
                findViewById(R.id.ventScroll).scrollTo(0,0);
            }
        });
        typeSupply = findViewById(R.id.typeSupply);
        findViewById(R.id.addVent).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                addName();
            }
        });
        findViewById(R.id.resetNames).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                catalog = VentCatalog.defaults();
                errorView.setText("");
                persist();
            }
        });
        render();
    }

    private void addName() {
        boolean tilluft = typeSupply.isChecked();
        String reason = catalog.rejection(nameField.getText().toString(), tilluft);
        if (reason != null) {
            errorView.setText(reason);
            return;
        }
        catalog = catalog.add(nameField.getText().toString(), tilluft);
        nameField.setText("");
        errorView.setText("");
        persist();
    }

    private void persist() {
        VentNameStore.save(this, catalog);
        render();
    }

    private void render() {
        countView.setText(getString(R.string.vent_count, catalog.activeCount()));
        fill(supplyList, catalog.tilluftRows());
        fill(exhaustList, catalog.franluftRows());
        findViewById(R.id.supplyHeading).setVisibility(supplyList.getChildCount()==0?View.GONE:View.VISIBLE);
        findViewById(R.id.exhaustHeading).setVisibility(exhaustList.getChildCount()==0?View.GONE:View.VISIBLE);
        if (supplyList.getChildCount()+exhaustList.getChildCount()==0)
            errorView.setText("Ingen träff. Välj riktning och lägg till namnet.");
    }

    private void fill(LinearLayout list, java.util.List<VentCatalog.Row> rows) {
        list.removeAllViews();
        String query=VentCatalog.normalizeKey(nameField.getText().toString());
        for (int i = 0; i < rows.size(); i++) {
            VentCatalog.Row item=rows.get(i);
            if (item.key.contains(query) || VentCatalog.normalizeKey(item.label).contains(query))
                list.addView(rowView(item));
        }
    }

    private View rowView(final VentCatalog.Row row) {
        View view = getLayoutInflater().inflate(R.layout.item_vent_name, null, false);
        TextView name = view.findViewById(R.id.ventName);
        TextView kind = view.findViewById(R.id.ventKind);
        Switch enabled = view.findViewById(R.id.ventEnabled);
        View delete = view.findViewById(R.id.ventDelete);
        name.setText(row.label);
        name.setTextColor(getResources().getColor(row.enabled ? R.color.text_primary : R.color.text_secondary));
        kind.setText(row.builtin ? R.string.builtin_name : R.string.custom_name);
        if (row.builtin) {
            enabled.setVisibility(View.VISIBLE);
            delete.setVisibility(View.GONE);
            ignoreSwitch = true;
            enabled.setChecked(row.enabled);
            ignoreSwitch = false;
            enabled.setContentDescription(row.label);
            enabled.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
                @Override
                public void onCheckedChanged(CompoundButton button, boolean checked) {
                    if (ignoreSwitch) {
                        return;
                    }
                    catalog = catalog.setEnabled(row.key, row.tilluft, checked);
                    persist();
                }
            });
        } else {
            enabled.setVisibility(View.GONE);
            delete.setVisibility(View.VISIBLE);
            delete.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    catalog = catalog.removeCustom(row.key, row.tilluft);
                    persist();
                }
            });
        }
        return view;
    }
}
