package org.btdtoolbox.editor;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.WindowInsets;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;

import org.btdtoolbox.editor.core.ProjectStore;

import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/** Shared system UI, document picker and serialized project I/O. */
abstract class ToolboxActivity extends Activity {
    static final String PROJECT_ID = "project_id";
    static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    ProjectStore store;
    private AlertDialog busy;
    private int pending;

    @SuppressWarnings("deprecation") // Explicit edge-to-edge opt-in on API 30–34.
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        store = new ProjectStore(getFilesDir());
        if (Build.VERSION.SDK_INT >= 33) {
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        }
        if (Build.VERSION.SDK_INT >= 30) {
            // Edge-to-edge is mandatory on newer Android versions. The editor also
            // needs to stay above the keyboard, including in landscape.
            getWindow().setDecorFitsSystemWindows(false);
            View content = findViewById(android.R.id.content);
            content.setOnApplyWindowInsetsListener((v, insets) -> {
                Insets safe = insets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
                return WindowInsets.CONSUMED;
            });
        }
    }

    @Override public void onBackPressed() {
        back();
    }

    void back() {
        finish();
    }

    @Override protected void onDestroy() {
        if (busy != null) busy.dismiss();
        super.onDestroy();
    }

    <T> void task(int label, Callable<T> work, Consumer<T> success) {
        task(label, work, success, this::error);
    }

    <T> void task(int label, Callable<T> work, Consumer<T> success, Consumer<Exception> failure) {
        if (pending++ == 0) {
            View body = getLayoutInflater().inflate(R.layout.busy, null);
            ((TextView) body.findViewById(R.id.message)).setText(label);
            busy = new AlertDialog.Builder(this).setView(body).setCancelable(false).show();
        }
        WORKER.execute(() -> {
            try {
                T result = work.call();
                runOnUiThread(() -> complete(() -> success.accept(result)));
            } catch (Exception e) {
                runOnUiThread(() -> complete(() -> failure.accept(e)));
            }
        });
    }

    private void complete(Runnable callback) {
        if (isFinishing() || isDestroyed()) return;
        if (--pending == 0) {
            busy.dismiss();
            busy = null;
        }
        callback.run();
    }

    static String message(Exception e) {
        String text = e.getMessage();
        if (text == null) return e.getClass().getSimpleName();
        // Gson appends a documentation URL; keep the useful line/column and JSON path.
        return text.split("\n", 2)[0].replace(
                "Use JsonReader.setStrictness(Strictness.LENIENT) to accept malformed JSON", "Invalid JSON");
    }

    void error(Exception e) {
        new AlertDialog.Builder(this).setTitle(R.string.error).setMessage(message(e))
                .setPositiveButton(android.R.string.ok, null).show();
    }

    void toast(int label) {
        Toast.makeText(this, label, Toast.LENGTH_SHORT).show();
    }

    void confirm(int action, String message, Runnable yes) {
        new AlertDialog.Builder(this).setTitle(action).setMessage(message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(action, (dialog, which) -> yes.run()).show();
    }

    static void watch(EditText field, Runnable changed) {
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { changed.run(); }
        });
    }

    void pickDocument(int request) {
        // .jet is not a registered MIME type on most providers.
        pick(request, new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"));
    }

    boolean pick(int request, Intent intent) {
        try {
            startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), request);
            return true;
        } catch (ActivityNotFoundException e) {
            toast(R.string.no_picker);
            return false;
        }
    }

    Uri selectedDocument(int result, Intent intent) {
        if (result != RESULT_OK) return null;
        Uri uri = intent == null ? null : intent.getData();
        if (uri != null && "content".equals(uri.getScheme())) return uri;
        toast(R.string.document_error);
        return null;
    }

    String displayName(Uri uri, String fallback) {
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                int index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (index >= 0 && !cursor.isNull(index)) return cursor.getString(index);
            }
        }
        return fallback;
    }

    InputStream input(Uri uri) throws IOException {
        InputStream stream = getContentResolver().openInputStream(uri);
        if (stream == null) throw new IOException(getString(R.string.document_error));
        return stream;
    }
}
