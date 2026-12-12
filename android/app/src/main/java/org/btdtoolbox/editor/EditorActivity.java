package org.btdtoolbox.editor;

import android.app.AlertDialog;
import android.os.Bundle;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.google.gson.stream.JsonToken;

import org.btdtoolbox.editor.core.JsonTools;
import org.btdtoolbox.editor.core.Project;
import org.btdtoolbox.editor.core.TextFormatter;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;

public final class EditorActivity extends ToolboxActivity {
    static final String PATH = "path";
    static final String ORIGINAL = "original";
    private static final Pattern LOCATION = Pattern.compile("line (\\d+) column (\\d+)");
    private final Runnable lint = this::validate;
    private EditText editor;
    private TextView validation;
    private TextView stateLabel;
    private String path;
    private boolean original;
    private boolean json;
    private Project project;
    private String saved;
    private String find = "";
    private int revision;
    private boolean loaded;
    private File draft;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_editor);
        UUID id = UUID.fromString(getIntent().getStringExtra(PROJECT_ID));
        path = getIntent().getStringExtra(PATH);
        original = getIntent().getBooleanExtra(ORIGINAL, false);
        json = JsonTools.isJson(path);
        int slash = path.lastIndexOf('/');
        ((TextView) findViewById(R.id.name)).setText(path.substring(slash + 1));
        ((TextView) findViewById(R.id.path)).setText(slash < 0 ? getString(R.string.files) : path.substring(0, slash));
        editor = findViewById(R.id.editor);
        validation = findViewById(R.id.validation);
        stateLabel = findViewById(R.id.state);
        editor.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Project.MAX_TEXT)});
        findViewById(R.id.back).setOnClickListener(v -> back());
        findViewById(R.id.save).setOnClickListener(v -> save(false));
        findViewById(R.id.find).setOnClickListener(v -> findDialog());
        findViewById(R.id.format).setOnClickListener(v -> format(Collections.emptyMap(), null));
        findViewById(R.id.quick).setOnClickListener(v -> {
            String text = editor.getText().toString();
            task(R.string.loading, () -> JsonTools.fields(text), this::quickEdit);
        });
        if (original) {
            editor.setKeyListener(null);
            editor.setTextIsSelectable(true);
            findViewById(R.id.save).setVisibility(View.GONE);
        }
        if (original) findViewById(R.id.format).setVisibility(View.GONE);
        if (original || !json) {
            findViewById(R.id.quick).setVisibility(View.GONE);
        } else {
            createKeys();
        }
        findViewById(R.id.editor_root).addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            float height = (b - t) / getResources().getDisplayMetrics().density;
            // Leave room to type with a landscape keyboard or in multi-window mode.
            findViewById(R.id.tools).setVisibility(height < 220 ? View.GONE : View.VISIBLE);
            findViewById(R.id.shortcuts).setVisibility(!original && json && height >= 300 ? View.VISIBLE : View.GONE);
        });

        String token = state == null ? "edit-" + UUID.randomUUID() : state.getString("draft");
        draft = new File(getCacheDir(), token);
        task(R.string.loading, () -> {
            project = store.open(id);
            saved = project.readText(path, original);
            return readDraft();
        }, text -> {
            editor.setText(text);
            loaded = true;
            if (state != null) editor.setSelection(Math.min(text.length(), state.getInt("cursor")));
            watch(editor, this::changed);
            changed();
        }, e -> new AlertDialog.Builder(this).setMessage(message(e)).setPositiveButton(android.R.string.ok, null)
                .setOnDismissListener(dialog -> finish()).show());
    }

    private void createKeys() {
        LinearLayout keys = findViewById(R.id.keys);
        for (String token : new String[]{"\"", ":", ",", "{", "}", "[", "]", "  "}) {
            Button key = new Button(this, null, 0, R.style.Action);
            key.setText(token.equals("  ") ? getString(R.string.indent) : token);
            key.setOnClickListener(v -> {
                editor.requestFocus();
                int start = editor.getSelectionStart();
                int end = editor.getSelectionEnd();
                if (start >= 0 && end >= 0) {
                    editor.getText().replace(Math.min(start, end), Math.max(start, end), token);
                }
            });
            keys.addView(key);
        }
    }

    private boolean dirty() {
        return loaded && !original && !TextUtils.equals(saved, editor.getText());
    }

    private void changed() {
        stateLabel.setText(original ? R.string.original : dirty() ? R.string.unsaved : R.string.unchanged);
        revision++;
        validation.setTextColor(getColor(R.color.muted));
        validation.setText(json ? R.string.checking : R.string.text_file);
        validation.setOnClickListener(null);
        if (json) {
            editor.removeCallbacks(lint);
            editor.postDelayed(lint, 300);
        }
    }

    private void validate() {
        int request = revision;
        String text = editor.getText().toString();
        WORKER.execute(() -> {
            try {
                JsonTools.validate(text);
                runOnUiThread(() -> displayResult(request, null));
            } catch (IOException e) {
                runOnUiThread(() -> displayResult(request, message(e)));
            }
        });
    }

    private void displayResult(int request, String error) {
        if (isFinishing() || isDestroyed() || request != revision) return;
        if (error == null) {
            validation.setTextColor(getColor(R.color.mint));
            validation.setText(R.string.valid_json);
        } else {
            validation.setTextColor(getColor(R.color.warn));
            validation.setText(error);
            validation.setOnClickListener(v -> jump(error));
        }
    }

    private void jump(String error) {
        Matcher location = LOCATION.matcher(error);
        if (!location.find()) return;
        String text = editor.getText().toString();
        int line = Integer.parseInt(location.group(1));
        int column = Integer.parseInt(location.group(2));
        int start = 0;
        for (int i = 1; i < line; i++) {
            start = text.indexOf('\n', start) + 1;
            if (start == 0) return;
        }
        editor.requestFocus();
        editor.setSelection(Math.min(text.length(), start + Math.max(0, column - 1)));
    }

    private void save(boolean leave) {
        if (!dirty()) {
            if (leave) finish();
            return;
        }
        String text = editor.getText().toString();
        task(R.string.saving, () -> project.saveText(path, text), updated -> {
            project = updated;
            saved = text;
            setResult(RESULT_OK);
            stateLabel.setText(R.string.unchanged);
            WORKER.execute(() -> draft.delete());
            toast(R.string.saved);
            if (leave) finish();
        });
    }

    @Override void back() {
        if (!dirty()) {
            finish();
            return;
        }
        new AlertDialog.Builder(this).setTitle(R.string.unsaved_title)
                .setMessage(getString(R.string.unsaved_message, path.substring(path.lastIndexOf('/') + 1)))
                .setNegativeButton(R.string.discard, (dialog, which) -> finish())
                .setNeutralButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save, (dialog, which) -> save(true)).show();
    }

    private void findDialog() {
        View form = getLayoutInflater().inflate(R.layout.dialog_input, null);
        EditText query = form.findViewById(R.id.name);
        EditText replacement = form.findViewById(R.id.replacement);
        query.setHint(R.string.find);
        query.setText(find);
        query.selectAll();
        AlertDialog.Builder dialog = new AlertDialog.Builder(this).setTitle(R.string.find).setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.next, (d, w) -> {
                    find = query.getText().toString();
                    if (find.isEmpty()) return;
                    String text = editor.getText().toString();
                    int pos = text.indexOf(find, editor.getSelectionEnd());
                    if (pos < 0) pos = text.indexOf(find);
                    if (pos < 0) toast(R.string.not_found);
                    else {
                        editor.requestFocus();
                        editor.setSelection(pos, pos + find.length());
                    }
                });
        if (!original) {
            replacement.setVisibility(View.VISIBLE);
            dialog.setNeutralButton(R.string.replace_all, (d, w) -> {
                find = query.getText().toString();
                if (!find.isEmpty()) replaceAll(replacement.getText().toString());
            });
        }
        dialog.show();
    }

    private void replaceAll(String value) {
        String text = editor.getText().toString();
        int pos = text.indexOf(find);
        if (pos < 0) {
            toast(R.string.not_found);
            return;
        }
        long length = text.length();
        for (; pos >= 0; pos = text.indexOf(find, pos + find.length())) {
            length += value.length() - find.length();
            if (length > Project.MAX_TEXT) {
                toast(R.string.too_long);
                return;
            }
        }
        editor.getText().replace(0, text.length(), text.replace(find, value));
    }

    private void format(Map<Integer, String> changes, AlertDialog dialog) {
        String text = editor.getText().toString();
        task(R.string.loading, () -> json ? JsonTools.format(text, changes) : TextFormatter.format(path, text), result -> {
            if (dialog != null) dialog.dismiss();
            if (!text.equals(result)) editor.getText().replace(0, text.length(), result);
        });
    }

    private void quickEdit(List<JsonTools.Field> fields) {
        if (fields.isEmpty()) {
            new AlertDialog.Builder(this).setMessage(R.string.no_ez_fields)
                    .setPositiveButton(android.R.string.ok, null).show();
            return;
        }
        View form = getLayoutInflater().inflate(R.layout.dialog_fields, null);
        LinearLayout body = form.findViewById(R.id.fields);
        Map<JsonTools.Field, TextView> controls = new HashMap<>();
        for (JsonTools.Field field : fields) {
            if (field.type == JsonToken.BOOLEAN) {
                CheckBox toggle = new CheckBox(this);
                toggle.setText(field.name);
                toggle.setChecked(Boolean.parseBoolean(field.value));
                body.addView(toggle);
                controls.put(field, toggle);
            } else {
                TextView label = new TextView(this);
                label.setText(field.name);
                label.setTextColor(getColor(R.color.muted));
                EditText value = new EditText(this);
                value.setId(View.generateViewId());
                label.setLabelFor(value.getId());
                value.setText(field.value);
                if (field.type == JsonToken.NUMBER) {
                    value.setRawInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                            | InputType.TYPE_NUMBER_FLAG_DECIMAL);
                }
                body.addView(label);
                body.addView(value);
                controls.put(field, value);
            }
        }
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.ez_edit).setView(form)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.apply, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Map<Integer, String> changes = new HashMap<>();
            for (JsonTools.Field field : fields) {
                TextView control = controls.get(field);
                String value = control instanceof CheckBox ? Boolean.toString(((CheckBox) control).isChecked())
                        : control.getText().toString();
                if (!field.value.equals(value)) changes.put(field.index, value);
            }
            if (changes.isEmpty()) dialog.dismiss();
            else format(changes, dialog);
        });
    }

    // A large EditText must not be marshalled into Binder's saved-state transaction.
    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("draft", draft.getName());
        if (!loaded || original) return;
        state.putInt("cursor", Math.max(0, editor.getSelectionEnd()));
        String text = dirty() ? editor.getText().toString() : null;
        WORKER.execute(() -> {
            if (text == null) {
                draft.delete();
                return;
            }
            try (DataOutputStream out = new DataOutputStream(new FileOutputStream(draft))) {
                byte[] data = text.getBytes(UTF_8);
                out.writeInt(data.length);
                out.write(data);
            } catch (IOException ignored) {
                draft.delete(); // Cache is best effort; never touch the saved project.
            }
        });
    }

    private String readDraft() {
        if (!original && draft.exists()) {
            try (DataInputStream in = new DataInputStream(new FileInputStream(draft))) {
                int size = in.readInt();
                if (size >= 0 && size <= Project.MAX_TEXT * 4) {
                    byte[] data = new byte[size];
                    in.readFully(data);
                    return new String(data, UTF_8);
                }
            } catch (IOException ignored) {
                // Fall back to the saved revision if Android has reclaimed the cache.
            }
        }
        return saved;
    }

    @Override protected void onDestroy() {
        editor.removeCallbacks(lint);
        if (isFinishing()) WORKER.execute(() -> draft.delete());
        super.onDestroy();
    }
}
