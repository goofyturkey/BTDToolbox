package org.btdtoolbox.editor;

import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.RadioGroup;
import android.widget.TextView;

import org.btdtoolbox.editor.core.Game;
import org.btdtoolbox.editor.core.Project;
import org.btdtoolbox.editor.core.Sample;

import java.io.InputStream;
import java.util.List;
import java.util.UUID;

public final class MainActivity extends ToolboxActivity {
    private static final int IMPORT = 1;
    private static final int PROJECT = 2;
    private ListView library;
    private View header;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_main);
        library = findViewById(R.id.projects);
        header = getLayoutInflater().inflate(R.layout.library_header, library, false);
        library.addHeaderView(header, null, false);
        header.findViewById(R.id.import_jet).setOnClickListener(v -> pickDocument(IMPORT));
        header.findViewById(R.id.try_sample).setOnClickListener(v -> sample());
        library.setOnItemClickListener((parent, v, position, row) -> {
            Project.Info item = (Project.Info) parent.getItemAtPosition(position);
            if (item != null) open(item.id);
        });
        refresh();
    }

    private void refresh() {
        task(R.string.loading, store::list, this::showLibrary);
    }

    private void showLibrary(List<Project.Info> items) {
        header.findViewById(R.id.welcome).setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
        library.setAdapter(new ArrayAdapter<Project.Info>(this, 0, items) {
            @Override public View getView(int position, View view, ViewGroup parent) {
                if (view == null) view = getLayoutInflater().inflate(R.layout.project_row, parent, false);
                Project.Info info = getItem(position);
                ((TextView) view.findViewById(R.id.profile)).setText(info.game.name());
                ((TextView) view.findViewById(R.id.project_name)).setText(info.name);
                ((TextView) view.findViewById(R.id.summary)).setText(
                        getString(R.string.summary, info.fileCount, info.changedCount()));
                return view;
            }
        });
    }

    private void open(UUID id) {
        startActivityForResult(new Intent(this, JetActivity.class).putExtra(PROJECT_ID, id.toString()), PROJECT);
    }

    private void sample() {
        task(R.string.importing, () -> store.importJet(Sample.archive(), getString(R.string.sample), Game.BTD5, ""), p -> {
            toast(R.string.sample_note);
            open(p.info.id);
        });
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request == PROJECT) {
            refresh();
        } else if (request == IMPORT) {
            Uri uri = selectedDocument(result, data);
            if (uri == null) return;
            task(R.string.loading, () -> displayName(uri, getString(R.string.new_project)), filename -> {
                int dot = filename.lastIndexOf('.');
                importDialog(uri, dot > 0 ? filename.substring(0, dot) : filename);
            });
        }
    }

    private void importDialog(Uri uri, String suggested) {
        View form = getLayoutInflater().inflate(R.layout.dialog_import, null);
        EditText name = form.findViewById(R.id.name);
        EditText password = form.findViewById(R.id.password);
        RadioGroup games = form.findViewById(R.id.games);
        TextView help = form.findViewById(R.id.password_help);
        name.setText(suggested);
        name.selectAll();
        games.setOnCheckedChangeListener((group, id) ->
                help.setText(id == R.id.btdb ? R.string.battles_password : R.string.default_password));
        games.check(suggested.equalsIgnoreCase("data") ? R.id.btdb : R.id.btd5);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(R.string.new_project).setView(form)
                .setPositiveButton(R.string.import_action, null)
                .setNegativeButton(android.R.string.cancel, null).show();
        // Keep the form on screen if the password or archive is rejected.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int id = games.getCheckedRadioButtonId();
            Game game = id == R.id.btdb ? Game.BTDB : id == R.id.bmc ? Game.BMC : Game.BTD5;
            String title = name.getText().toString();
            String key = password.getText().toString();
            password.setText("");
            task(R.string.importing, () -> {
                try (InputStream stream = input(uri)) {
                    return store.importJet(stream, title, game, key);
                }
            }, project -> {
                dialog.dismiss();
                open(project.info.id);
            });
        });
    }
}
