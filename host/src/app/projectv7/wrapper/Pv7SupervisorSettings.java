package app.projectv7.wrapper;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.InputType;
import android.util.Log;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Module-owned declarative controls. No module layout or code runs when reading the catalog. */
final class Pv7SupervisorSettings {
    static final String PROPERTY_PREFIX = "pv7.supervisor.settings.";
    static final String PREF_PREFIX = "module.";
    private final Map<String, Section> sections = new LinkedHashMap<>();

    private static final class Option {
        String key, kind, label, note, fallback;
        int min, max;
        final List<String> values = new ArrayList<>(), labels = new ArrayList<>();

        String validate(String value) {
            if ("choice".equals(kind)) return values.contains(value) ? value : null;
            if ("toggle".equals(kind)) return "true".equals(value) || "false".equals(value) ? value : null;
            try {
                int n = Integer.parseInt(value);
                return n >= min && n <= max ? Integer.toString(n) : null;
            } catch (NumberFormatException invalid) {
                return null;
            }
        }
    }

    private static final class Section {
        String title;
        final Map<String, Option> options = new LinkedHashMap<>();
    }

    private static boolean identifier(String text) {
        return text != null && text.matches("[a-zA-Z0-9][a-zA-Z0-9_.-]{0,63}");
    }

    synchronized void registerProperties(Properties properties) {
        List<String> keys = new ArrayList<>(properties.stringPropertyNames());
        java.util.Collections.sort(keys);
        for (String key : keys) {
            if (key.startsWith(PROPERTY_PREFIX)) {
                register(key.substring(PROPERTY_PREFIX.length()), properties.getProperty(key));
            }
        }
    }

    synchronized boolean register(String module, String schema) {
        if (!identifier(module) || schema == null || schema.length() > 8192
                || sections.containsKey(module) || sections.size() >= 24) return false;
        try {
            JSONObject root = new JSONObject(schema);
            if (root.getInt("version") != 1) return false;
            Section section = new Section();
            section.title = root.getString("title").trim();
            JSONArray options = root.getJSONArray("options");
            if (section.title.isEmpty() || section.title.length() > 100
                    || options.length() < 1 || options.length() > 16) return false;
            for (int i = 0; i < options.length(); i++) {
                JSONObject entry = options.getJSONObject(i);
                Option o = new Option();
                o.key = entry.getString("key");
                o.kind = entry.getString("type");
                o.label = entry.getString("label").trim();
                o.note = entry.optString("description", "");
                o.fallback = entry.getString("default");
                if (!identifier(o.key) || section.options.containsKey(o.key)
                        || o.label.isEmpty() || o.label.length() > 100 || o.note.length() > 240) return false;
                if ("choice".equals(o.kind)) {
                    JSONArray choices = entry.getJSONArray("choices");
                    if (choices.length() < 1 || choices.length() > 24) return false;
                    for (int j = 0; j < choices.length(); j++) {
                        JSONObject choice = choices.getJSONObject(j);
                        String value = choice.getString("value"), label = choice.getString("label").trim();
                        if (value.isEmpty() || value.length() > 64 || label.isEmpty()
                                || label.length() > 100 || o.values.contains(value)) return false;
                        o.values.add(value);
                        o.labels.add(label);
                    }
                } else if ("integer".equals(o.kind)) {
                    o.min = entry.getInt("min");
                    o.max = entry.getInt("max");
                    if (o.min < 0 || o.max < o.min) return false;
                } else if (!"toggle".equals(o.kind)) return false;
                String normalized = o.validate(o.fallback);
                if (normalized == null) return false;
                o.fallback = normalized;
                section.options.put(o.key, o);
            }
            sections.put(module, section);
            return true;
        } catch (JSONException invalid) {
            Log.w("PV7HOST", "Invalid supervisor settings schema for " + module, invalid);
            return false;
        }
    }

    private static String key(String module, String option) {
        // Slash separates the module from its option; identifiers cannot contain slashes.
        return PREF_PREFIX + module + "/" + option;
    }

    private static String saved(SharedPreferences prefs, String key, Option option) {
        String value = option.validate(prefs.getString(key, option.fallback));
        return value == null ? option.fallback : value;
    }

    synchronized String get(SharedPreferences prefs, String module, String name) {
        Section section = sections.get(module);
        Option option = section == null ? null : section.options.get(name);
        return option == null ? null : saved(prefs, key(module, name), option);
    }

    synchronized void reset(SharedPreferences.Editor editor) {
        sections.forEach((name, section) -> section.options.keySet().forEach(
                option -> editor.remove(key(name, option))));
    }

    private interface Binding { boolean save(SharedPreferences.Editor editor); }

    static final class Form {
        private final List<Binding> bindings = new ArrayList<>();
        boolean save(SharedPreferences.Editor editor) {
            for (Binding item : bindings) if (!item.save(editor)) return false;
            return true;
        }
    }

    synchronized Form addTo(LinearLayout parent, SharedPreferences prefs) {
        Context context = parent.getContext();
        Form result = new Form();
        sections.forEach((name, section) -> {
            TextView heading = new TextView(context);
            heading.setText(section.title);
            heading.setTextSize(18);
            int padding = Math.round(12 * context.getResources().getDisplayMetrics().density);
            heading.setPadding(0, padding, 0, 0);
            parent.addView(heading);
            section.options.values().forEach(o -> {
                String id = key(name, o.key);
                String value = saved(prefs, id, o);
                if ("toggle".equals(o.kind)) {
                    Switch control = new Switch(context);
                    control.setText(o.label);
                    control.setChecked("true".equals(value));
                    parent.addView(control);
                    result.bindings.add(editor -> {
                        editor.putString(id, Boolean.toString(control.isChecked()));
                        return true;
                    });
                } else {
                    TextView label = new TextView(context);
                    label.setText(o.label);
                    parent.addView(label);
                    if ("choice".equals(o.kind)) {
                        Spinner control = new Spinner(context);
                        ArrayAdapter<String> items = new ArrayAdapter<>(context,
                                android.R.layout.simple_spinner_item, o.labels);
                        items.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
                        control.setAdapter(items);
                        control.setSelection(o.values.indexOf(value));
                        parent.addView(control);
                        result.bindings.add(editor -> {
                            int index = control.getSelectedItemPosition();
                            editor.putString(id, index < 0 ? o.fallback : o.values.get(index));
                            return true;
                        });
                    } else {
                        EditText control = new EditText(context);
                        control.setSingleLine(true);
                        control.setInputType(InputType.TYPE_CLASS_NUMBER);
                        control.setContentDescription(o.label);
                        control.setText(value);
                        parent.addView(control);
                        result.bindings.add(editor -> {
                            String number = o.validate(control.getText().toString().trim());
                            if (number == null) {
                                control.setError("Enter a number from " + o.min + " to " + o.max);
                                return false;
                            }
                            editor.putString(id, number);
                            return true;
                        });
                    }
                }
                if (!o.note.isEmpty()) {
                    TextView help = new TextView(context);
                    help.setText(o.note);
                    parent.addView(help);
                }
            });
        });
        return result;
    }
}
