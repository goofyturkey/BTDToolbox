package org.btdtoolbox.editor;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.PopupMenu;
import android.widget.TextView;

import org.btdtoolbox.editor.core.Game;
import org.btdtoolbox.editor.core.JsonTools;
import org.btdtoolbox.editor.core.NKHookMod;
import org.btdtoolbox.editor.core.Project;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Touch equivalent of JetViewer. Paths use '/' and folders always have a trailing slash. */
public final class JetActivity extends ToolboxActivity {
    private static final int EDIT = 1;
    private static final int ADD = 2;
    private static final int EXPORT = 3;
    private static final int MOD_IMPORT = 4;
    private static final int MOD_EXPORT = 5;
    private UUID id;
    private Project project;
    private String folder = "";
    private EditText search;
    private CheckBox changed;
    private ListView list;
    private int searchId;
    private final Entries entries = new Entries();
    private final Runnable filter = () -> refresh(false);

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_jet);
        id = UUID.fromString(getIntent().getStringExtra(PROJECT_ID));
        if (state != null) folder = state.getString("folder", "");
        search = findViewById(R.id.search);
        changed = findViewById(R.id.changed);
        list = findViewById(R.id.entries);
        list.setEmptyView(findViewById(R.id.empty));
        list.setAdapter(entries);
        watch(search, () -> {
            search.removeCallbacks(filter);
            search.postDelayed(filter, 180);
        });
        search.setOnEditorActionListener((v, action, event) -> {
            hideKeyboard();
            return true;
        });
        changed.setOnCheckedChangeListener((v, selected) -> refresh(false));
        findViewById(R.id.location).setOnClickListener(v -> back());
        findViewById(R.id.back).setOnClickListener(v -> back());
        findViewById(R.id.actions).setOnClickListener(this::projectMenu);
        findViewById(R.id.export).setOnClickListener(v -> exportDialog());
        load();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("folder", folder);
        super.onSaveInstanceState(state);
    }

    private void load() {
        task(R.string.loading, () -> store.open(id), this::show, e ->
                new AlertDialog.Builder(this).setMessage(message(e)).setPositiveButton(android.R.string.ok, null)
                        .setOnDismissListener(dialog -> finish()).show());
    }

    private void show(Project snapshot) {
        project = snapshot;
        Project.Info info = project.info;
        ((TextView) findViewById(R.id.project_name)).setText(info.name);
        ((TextView) findViewById(R.id.summary)).setText(getString(R.string.profile_summary, info.game, info.fileCount));
        changed.setText(getString(R.string.changed, info.changedCount()));
        refresh(true);
    }

    private void refresh(boolean keepPosition) {
        if (project == null) return;
        search.removeCallbacks(filter);
        String query = search.getText().toString().trim();
        Project snapshot = project;
        boolean changesOnly = changed.isChecked();
        String prefix = folder;
        int request = ++searchId;
        WORKER.execute(() -> {
            List<String> matches = snapshot.browse(prefix, query, changesOnly);
            runOnUiThread(() -> {
                if (!isFinishing() && !isDestroyed() && request == searchId) {
                    showMatches(matches, query, changesOnly, keepPosition);
                }
            });
        });
    }

    private void showMatches(List<String> matches, String query, boolean changesOnly, boolean keepPosition) {
        boolean results = changesOnly || !query.isEmpty();
        entries.items = matches;
        entries.results = results;
        entries.notifyDataSetChanged();
        if (!keepPosition) list.setSelection(0);
        boolean canGoUp = !folder.isEmpty() || results;
        findViewById(R.id.up).setVisibility(canGoUp ? View.VISIBLE : View.GONE);
        findViewById(R.id.location).setEnabled(canGoUp);
        TextView location = findViewById(R.id.path);
        location.setText(results ? getString(R.string.matches, entries.getCount())
                : folder.isEmpty() ? getString(R.string.files) : folder);
        ((TextView) findViewById(R.id.empty)).setText(!query.isEmpty() ? R.string.no_matches
                : changed.isChecked() ? R.string.no_changes : R.string.empty_folder);
    }

    private void openEntry(String path, View anchor) {
        if (path.endsWith("/")) {
            folder = path;
            refresh(false);
        } else if (project.status(path) == Project.Status.DELETED) {
            fileMenu(anchor, path);
        } else {
            edit(path, false);
        }
    }

    private void hideKeyboard() {
        search.clearFocus();
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(search.getWindowToken(), 0);
    }

    @Override void back() {
        hideKeyboard();
        if (search.length() > 0) {
            search.setText("");
        } else if (changed.isChecked()) {
            changed.setChecked(false); // Listener triggers refresh.
            return;
        } else if (!folder.isEmpty()) {
            folder = folder.substring(0, folder.lastIndexOf('/', folder.length() - 2) + 1);
        } else {
            finish();
            return;
        }
        refresh(false);
    }

    private void edit(String path, boolean original) {
        hideKeyboard();
        Intent intent = new Intent(this, EditorActivity.class)
                .putExtra(PROJECT_ID, id.toString()).putExtra(EditorActivity.PATH, path)
                .putExtra(EditorActivity.ORIGINAL, original);
        startActivityForResult(intent, EDIT);
    }

    private void option(PopupMenu menu, int title, Runnable run) {
        menu.getMenu().add(title).setOnMenuItemClickListener(item -> {
            run.run();
            return true;
        });
    }

    private void projectMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        option(menu, R.string.new_json, () -> prompt(R.string.new_json, folder + "new.json", path -> {
            String file = JsonTools.isJson(path) ? path : path + ".json";
            task(R.string.saving, () -> project.add(file, new ByteArrayInputStream("{}".getBytes(UTF_8))), p -> {
                show(p);
                edit(file.replace('\\', '/'), false);
            });
        }));
        option(menu, R.string.add_file, () -> pickDocument(ADD));
        if (project.info.game == Game.BTD5) {
            option(menu, R.string.import_nkh, () -> pickDocument(MOD_IMPORT));
            option(menu, R.string.export_nkh, this::modExportDialog);
        }
        option(menu, R.string.validate_all, () -> task(R.string.validating, project::validateAll, this::report));
        option(menu, R.string.rename_project, () -> prompt(R.string.rename_project, project.info.name,
                name -> task(R.string.saving, () -> project.rename(name), this::show)));
        option(menu, R.string.delete_project, () -> confirm(R.string.delete_project,
                getString(R.string.delete_project_message, project.info.name), () -> task(R.string.saving, () -> {
                    store.delete(id);
                    return null;
                }, ignored -> finish())));
        menu.show();
    }

    private void fileMenu(View anchor, String path) {
        PopupMenu menu = new PopupMenu(this, anchor);
        Project.Status status = project.status(path);
        if (status != Project.Status.DELETED) {
            int dot = path.lastIndexOf('.');
            int at = dot > path.lastIndexOf('/') ? dot : path.length();
            String copy = path.substring(0, at) + "_copy" + path.substring(at);
            option(menu, R.string.duplicate, () -> prompt(R.string.duplicate, copy,
                    name -> task(R.string.saving, () -> project.copy(path, name, false), this::show)));
            option(menu, R.string.rename, () -> prompt(R.string.rename, path,
                    name -> task(R.string.saving, () -> project.copy(path, name, true), this::show)));
            option(menu, R.string.delete, () -> confirm(R.string.delete, getString(R.string.delete_file_message, path),
                    () -> task(R.string.saving, () -> project.delete(path), this::show)));
        }
        if (status == Project.Status.EDITED || status == Project.Status.DELETED) {
            option(menu, R.string.view_original, () -> edit(path, true));
            option(menu, R.string.restore, () -> confirm(R.string.restore, getString(R.string.restore_message, path),
                    () -> task(R.string.saving, () -> project.restore(path), this::show)));
        }
        menu.show();
    }

    private void prompt(int action, String value, Consumer<String> apply) {
        View form = getLayoutInflater().inflate(R.layout.dialog_input, null);
        EditText input = form.findViewById(R.id.name);
        input.setHint(action == R.string.rename_project ? R.string.project_name : R.string.file_path);
        input.setText(value);
        input.setSelection(value.lastIndexOf('/') + 1, value.length());
        new AlertDialog.Builder(this).setTitle(action).setView(form)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> apply.accept(input.getText().toString().trim()))
                .show();
    }

    private void report(Map<String, String> errors) {
        if (errors.isEmpty()) {
            toast(R.string.valid_project);
            return;
        }
        String[] paths = errors.keySet().toArray(new String[0]);
        String[] descriptions = new String[paths.length];
        for (int i = 0; i < paths.length; i++) descriptions[i] = paths[i] + "\n" + errors.get(paths[i]);
        new AlertDialog.Builder(this).setTitle(getString(R.string.invalid_files, paths.length))
                .setItems(descriptions, (dialog, index) -> edit(paths[index], false))
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void exportDialog() {
        View form = getLayoutInflater().inflate(R.layout.dialog_export, null);
        ((TextView) form.findViewById(R.id.export_message)).setText(getString(R.string.export_message, project.info.game.jetName));
        CheckBox encrypt = form.findViewById(R.id.encrypt);
        EditText password = form.findViewById(R.id.password);
        TextView help = form.findViewById(R.id.password_help);
        help.setText(project.info.customPassword || project.info.game == Game.BTDB
                ? R.string.custom_password : R.string.default_password);
        encrypt.setChecked(project.info.encrypted);
        Runnable update = () -> {
            int visibility = encrypt.isChecked() ? View.VISIBLE : View.GONE;
            help.setVisibility(visibility);
            password.setVisibility(visibility);
        };
        update.run();
        encrypt.setOnCheckedChangeListener((v, checked) -> update.run());
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.export_jet).setView(form)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.export_jet, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            boolean usePassword = encrypt.isChecked();
            String key = password.getText().toString();
            password.setText("");
            // Finish compiling before asking for a destination. No password or
            // potentially large document has to survive in the activity bundle.
            task(R.string.exporting, () -> {
                File staged = exportFile();
                try (OutputStream out = new FileOutputStream(staged)) {
                    project.export(out, usePassword, key);
                } catch (IOException e) {
                    staged.delete();
                    throw e;
                }
                return staged;
            }, staged -> {
                dialog.dismiss();
                Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream")
                        .putExtra(Intent.EXTRA_TITLE, project.info.game.jetName);
                if (!pick(EXPORT, picker)) staged.delete();
            });
        });
    }

    private void modExportDialog() {
        View form = getLayoutInflater().inflate(R.layout.dialog_nkh, null);
        EditText name = form.findViewById(R.id.mod_name);
        EditText version = form.findViewById(R.id.mod_version);
        EditText author = form.findViewById(R.id.mod_author);
        EditText description = form.findViewById(R.id.mod_description);
        name.setText(project.info.name);
        version.setText("1.0.0");
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.export_nkh).setView(form)
                .setNegativeButton(android.R.string.cancel, null).setPositiveButton(R.string.export_nkh, null).show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String modName = name.getText().toString();
            String modVersion = version.getText().toString();
            String modAuthor = author.getText().toString();
            String modDescription = description.getText().toString();
            task(R.string.nkh_exporting, () -> {
                File staged = modFile();
                try (OutputStream out = new FileOutputStream(staged)) {
                    NKHookMod.write(project, out, modName, modVersion, modAuthor, modDescription);
                } catch (IOException e) {
                    staged.delete();
                    throw e;
                }
                return staged;
            }, staged -> {
                dialog.dismiss();
                Intent picker = new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/octet-stream")
                        .putExtra(Intent.EXTRA_TITLE, project.info.name + ".nkh");
                if (!pick(MOD_EXPORT, picker)) staged.delete();
            });
        });
    }

    private File exportFile() {
        return new File(getCacheDir(), id + ".jet");
    }

    private File modFile() {
        return new File(getCacheDir(), id + ".nkh");
    }

    private void deliver(Uri uri) {
        task(R.string.saving, () -> {
            File staged = exportFile();
            try (InputStream in = new FileInputStream(staged);
                 OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IOException(getString(R.string.document_error));
                byte[] buffer = new byte[32768];
                for (int n; (n = in.read(buffer)) != -1; ) out.write(buffer, 0, n);
            } finally {
                staged.delete();
            }
            return null;
        }, ignored -> toast(R.string.exported));
    }

    private void deliverMod(Uri uri) {
        task(R.string.saving, () -> {
            File staged = modFile();
            try (InputStream in = new FileInputStream(staged);
                 OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IOException(getString(R.string.document_error));
                JetArchiveCopy(in, out);
            } finally {
                staged.delete();
            }
            return null;
        }, ignored -> toast(R.string.nkh_exported));
    }

    private static void JetArchiveCopy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[32768];
        for (int n; (n = in.read(buffer)) != -1; ) out.write(buffer, 0, n);
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == EDIT) {
            if (result == RESULT_OK) load();
            return;
        }
        Uri uri = selectedDocument(result, data);
        if (request == EXPORT) {
            if (uri == null) exportFile().delete();
            else deliver(uri);
        } else if (request == MOD_EXPORT) {
            if (uri == null) modFile().delete();
            else deliverMod(uri);
        } else if (request == MOD_IMPORT && uri != null) {
            task(R.string.loading, () -> {
                try (InputStream in = input(uri)) {
                    return NKHookMod.read(in, getCacheDir());
                }
            }, plan -> {
                int replacements = 0;
                for (String path : plan.files.keySet()) if (project.contains(path)) replacements++;
                String message = getString(R.string.import_nkh_message, plan.files.size(), replacements);
                new AlertDialog.Builder(this).setTitle(R.string.import_nkh).setMessage(message)
                        .setNegativeButton(android.R.string.cancel, (dialog, which) -> WORKER.execute(plan::close))
                        .setPositiveButton(R.string.import_action, (dialog, which) -> task(R.string.importing, () -> {
                            try {
                                return project.importModFiles(plan.files);
                            } finally {
                                plan.close();
                            }
                        }, imported -> {
                            show(imported);
                            toast(R.string.nkh_imported);
                        }))
                        .setOnCancelListener(dialog -> WORKER.execute(plan::close)).show();
            });
        }
        if (request == ADD && uri != null) {
            task(R.string.loading, () -> displayName(uri, "file.json"), name ->
                    prompt(R.string.add_file, folder + name, path -> task(R.string.saving, () -> {
                        try (InputStream in = input(uri)) {
                            return project.add(path, in);
                        }
                    }, this::show)));
        }
    }

    private final class Entries extends BaseAdapter {
        List<String> items = Collections.emptyList();
        boolean results;

        @Override public int getCount() { return items.size(); }
        @Override public String getItem(int i) { return items.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override public View getView(int position, View view, ViewGroup parent) {
            if (view == null) view = getLayoutInflater().inflate(R.layout.file_row, parent, false);
            String path = getItem(position);
            boolean directory = path.endsWith("/");
            String name = path.substring(path.lastIndexOf('/', path.length() - 2) + 1,
                    path.length() - (directory ? 1 : 0));
            ((ImageView) view.findViewById(R.id.icon)).setImageResource(directory ? R.drawable.ic_folder
                    : JsonTools.isJson(path) ? R.drawable.ic_code : R.drawable.ic_document);
            TextView filename = view.findViewById(R.id.name);
            filename.setText(name);
            // Handle the filename directly as a touch target. Depending on the
            // Android version and row children, ListView item clicks may not be
            // delivered when the text itself receives the tap.
            filename.setOnClickListener(v -> openEntry(path, v));
            TextView detail = view.findViewById(R.id.path);
            detail.setVisibility(results && path.contains("/") ? View.VISIBLE : View.GONE);
            detail.setText(path.substring(0, path.lastIndexOf('/') + 1));
            Project.Status state = project.status(path);
            TextView label = view.findViewById(R.id.status);
            label.setVisibility(state == Project.Status.ORIGINAL ? View.GONE : View.VISIBLE);
            label.setText(state == Project.Status.ADDED ? R.string.added
                    : state == Project.Status.EDITED ? R.string.edited : R.string.deleted);
            label.setTextColor(getColor(state == Project.Status.DELETED ? R.color.warn : R.color.mint));
            ImageButton menu = view.findViewById(R.id.actions);
            menu.setVisibility(directory ? View.GONE : View.VISIBLE);
            menu.setContentDescription(getString(R.string.file_options, name));
            menu.setOnClickListener(anchor -> fileMenu(anchor, path));
            return view;
        }
    }
}
