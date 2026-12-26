package org.reilennux.swipefotos;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

import android.annotation.TargetApi;
import android.app.Activity;
import android.content.ContentResolver;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.UriPermission;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class MainActivity extends Activity {

    private static final int REQ_PICK_FOLDER = 1001;
    private static final String PREFS = "swipe_fotos";
    private static final String KEY_TREE_URI = "tree_uri";

    private static final int BG = Color.rgb(11, 11, 12);
    private static final int TEXT = Color.WHITE;
    private static final int MUTED = Color.rgb(158, 158, 163);
    private static final int KEEP = Color.rgb(46, 158, 91);
    private static final int DARK_BUTTON = Color.rgb(38, 38, 42);
    private static final int WARN = Color.rgb(255, 183, 77);

    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private SharedPreferences prefs;
    private FrameLayout root;
    private LinearLayout header;
    private TextView counterView;
    private TextView folderView;
    private SwipeCardView card;
    private LinearLayout hintRow;
    private FrameLayout panel;

    private Uri treeUri;
    private List<PhotoStore.Photo> photos = new ArrayList<>();
    private int index;
    private int deleted;
    private int kept;
    private int failed;
    private int scanToken;
    private int loadToken;
    private boolean destroyed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);

        Window window = getWindow();
        if (Build.VERSION.SDK_INT < 35) {
            window.setStatusBarColor(BG);
            window.setNavigationBarColor(BG);
        }

        root = new FrameLayout(this);
        root.setBackgroundColor(BG);
        setContentView(root);

        buildViews();
        if (Build.VERSION.SDK_INT >= 35) {
            applyInsets35();
        }

        restoreOrSetup();
    }

    private void buildViews() {
        FrameLayout content = new FrameLayout(this);
        root.addView(content, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));

        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setGravity(Gravity.CENTER_HORIZONTAL);
        header.setPadding(dp(24), dp(14), dp(24), dp(4));

        counterView = new TextView(this);
        counterView.setTextColor(TEXT);
        counterView.setTextSize(17);
        counterView.setTypeface(Typeface.DEFAULT_BOLD);
        counterView.setGravity(Gravity.CENTER);
        header.addView(counterView);

        folderView = new TextView(this);
        folderView.setTextColor(MUTED);
        folderView.setTextSize(13);
        folderView.setGravity(Gravity.CENTER);
        folderView.setSingleLine(true);
        folderView.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        LinearLayout.LayoutParams folderParams = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        folderParams.topMargin = dp(2);
        header.addView(folderView, folderParams);

        content.addView(header, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP));

        card = new SwipeCardView(this);
        FrameLayout.LayoutParams cardParams = new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT);
        cardParams.setMargins(dp(16), dp(72), dp(16), dp(92));
        content.addView(card, cardParams);
        card.setSwipeListener(this::onCardSwiped);

        hintRow = new LinearLayout(this);
        hintRow.setOrientation(LinearLayout.HORIZONTAL);
        hintRow.setGravity(Gravity.CENTER);
        hintRow.setPadding(dp(8), 0, dp(8), 0);

        TextView deleteHint = new TextView(this);
        deleteHint.setText("←  Eliminar");
        deleteHint.setTextColor(Color.rgb(220, 58, 66));
        deleteHint.setTextSize(18);
        deleteHint.setTypeface(Typeface.DEFAULT_BOLD);
        deleteHint.setGravity(Gravity.CENTER);
        hintRow.addView(deleteHint, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        TextView keepHint = new TextView(this);
        keepHint.setText("Conservar  →");
        keepHint.setTextColor(KEEP);
        keepHint.setTextSize(18);
        keepHint.setTypeface(Typeface.DEFAULT_BOLD);
        keepHint.setGravity(Gravity.CENTER);
        hintRow.addView(keepHint, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f));

        FrameLayout.LayoutParams hintParams = new FrameLayout.LayoutParams(MATCH_PARENT, dp(76), Gravity.BOTTOM);
        hintParams.setMargins(dp(8), 0, dp(8), dp(8));
        content.addView(hintRow, hintParams);

        panel = new FrameLayout(this);
        content.addView(panel, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
    }

    @TargetApi(35)
    private void applyInsets35() {
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            Insets bars = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            return insets;
        });
        root.requestApplyInsets();
    }

    private void restoreOrSetup() {
        String saved = prefs.getString(KEY_TREE_URI, null);
        if (saved == null) {
            showSetup(null);
            return;
        }
        Uri uri;
        try {
            uri = Uri.parse(saved);
        } catch (Exception e) {
            uri = null;
        }
        if (uri == null || !hasPersistedAccess(uri, true)) {
            prefs.edit().remove(KEY_TREE_URI).apply();
            showSetup("Vuelve a elegir la carpeta para renovar el acceso.");
            return;
        }
        loadFolder(uri);
    }

    private void pickFolder() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        try {
            startActivityForResult(intent, REQ_PICK_FOLDER);
        } catch (Exception e) {
            Toast.makeText(this, "No hay un selector de carpetas disponible.", Toast.LENGTH_LONG).show();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != REQ_PICK_FOLDER || resultCode != RESULT_OK || data == null || data.getData() == null) {
            return;
        }
        Uri uri = data.getData();
        if (!persistAccess(uri)) {
            prefs.edit().remove(KEY_TREE_URI).apply();
            showSetup("Esa carpeta no permite eliminar archivos. Elige otra carpeta.");
            return;
        }
        prefs.edit().putString(KEY_TREE_URI, uri.toString()).apply();
        loadFolder(uri);
    }

    private boolean persistAccess(Uri uri) {
        ContentResolver resolver = getContentResolver();
        int both = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        try {
            resolver.takePersistableUriPermission(uri, both);
        } catch (SecurityException e) {
            try {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (SecurityException ignored) {
                return false;
            }
        }
        return hasPersistedAccess(uri, true);
    }

    private boolean hasPersistedAccess(Uri uri, boolean needWrite) {
        for (UriPermission permission : getContentResolver().getPersistedUriPermissions()) {
            if (permission.getUri().equals(uri) && permission.isReadPermission()
                    && (!needWrite || permission.isWritePermission())) {
                return true;
            }
        }
        return false;
    }

    private void loadFolder(Uri uri) {
        treeUri = uri;
        showLoadingFolder();
        final int token = ++scanToken;
        executor.execute(() -> {
            List<PhotoStore.Photo> found = PhotoStore.scan(getContentResolver(), uri);
            mainHandler.post(() -> {
                if (destroyed || token != scanToken) {
                    return;
                }
                photos = found;
                if (photos.isEmpty()) {
                    showEmpty();
                } else {
                    startSession();
                }
            });
        });
    }

    private void rescan() {
        if (treeUri == null) {
            showSetup(null);
            return;
        }
        if (!hasPersistedAccess(treeUri, true)) {
            prefs.edit().remove(KEY_TREE_URI).apply();
            showSetup("Vuelve a elegir la carpeta para renovar el acceso.");
            return;
        }
        loadFolder(treeUri);
    }

    private void startSession() {
        index = 0;
        deleted = 0;
        kept = 0;
        failed = 0;
        showSwiping();
        folderView.setText(PhotoStore.folderLabel(treeUri));
        loadCurrentPhoto();
    }

    private void loadCurrentPhoto() {
        if (index >= photos.size()) {
            showSummary();
            return;
        }
        PhotoStore.Photo photo = photos.get(index);
        counterView.setText("Foto " + (index + 1) + " de " + photos.size());
        card.showLoading();
        final int token = ++loadToken;
        final int maxWidth = getResources().getDisplayMetrics().widthPixels;
        final int maxHeight = getResources().getDisplayMetrics().heightPixels;
        executor.execute(() -> {
            Bitmap bitmap = decodeBitmap(photo.uri, maxWidth, maxHeight);
            mainHandler.post(() -> {
                if (destroyed || token != loadToken) {
                    return;
                }
                if (bitmap != null) {
                    card.showBitmap(bitmap);
                } else {
                    card.showError();
                }
            });
        });
    }

    private Bitmap decodeBitmap(Uri uri, int maxWidth, int maxHeight) {
        try {
            ImageDecoder.Source source = ImageDecoder.createSource(getContentResolver(), uri);
            return ImageDecoder.decodeBitmap(source, (decoder, info, src) -> {
                int width = info.getSize().getWidth();
                int height = info.getSize().getHeight();
                if (width > 0 && height > 0 && maxWidth > 0 && maxHeight > 0) {
                    float scale = Math.min(1f, Math.min((float) maxWidth / width, (float) maxHeight / height));
                    decoder.setTargetSize(Math.max(1, Math.round(width * scale)),
                            Math.max(1, Math.round(height * scale)));
                }
                decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                decoder.setMemorySizePolicy(ImageDecoder.MEMORY_POLICY_LOW_RAM);
            });
        } catch (Throwable t) {
            return null;
        }
    }

    private void onCardSwiped(int direction) {
        if (index >= photos.size()) {
            return;
        }
        PhotoStore.Photo photo = photos.get(index);
        if (direction == SwipeCardView.RIGHT) {
            kept++;
        } else if (PhotoStore.delete(getContentResolver(), photo.uri)) {
            deleted++;
        } else {
            failed++;
            Toast.makeText(this, "No se pudo eliminar: " + photo.name, Toast.LENGTH_SHORT).show();
        }
        index++;
        loadCurrentPhoto();
    }

    private void showSwiping() {
        panel.setVisibility(GONE);
        panel.removeAllViews();
        header.setVisibility(VISIBLE);
        card.setVisibility(VISIBLE);
        hintRow.setVisibility(VISIBLE);
    }

    private void showLoadingFolder() {
        loadToken++;
        hideSwipingUi();
        LinearLayout box = newPanelBox();
        ProgressBar progress = new ProgressBar(this);
        box.addView(progress, new LinearLayout.LayoutParams(dp(44), dp(44)));
        TextView label = centeredText("Buscando imágenes…", MUTED, 16, false);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.topMargin = dp(16);
        box.addView(label, params);
        setPanel(box);
    }

    private void showSetup(String message) {
        loadToken++;
        hideSwipingUi();
        LinearLayout box = newPanelBox();

        TextView title = centeredText("Swipe Fotos", TEXT, 34, true);
        box.addView(title, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        TextView body = centeredText(
                "Elige una carpeta de tu teléfono.\n\n← Desliza a la izquierda para eliminar.\nDesliza a la derecha para conservar →",
                Color.rgb(210, 210, 215), 17, false);
        body.setLineSpacing(dp(4), 1f);
        LinearLayout.LayoutParams bodyParams = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        bodyParams.topMargin = dp(20);
        box.addView(body, bodyParams);

        if (message != null) {
            TextView warning = centeredText(message, WARN, 15, false);
            LinearLayout.LayoutParams warningParams = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
            warningParams.topMargin = dp(16);
            box.addView(warning, warningParams);
        }

        addButton(box, "Elegir carpeta", KEEP, Color.WHITE, this::pickFolder);

        TextView note = centeredText("Las fotos eliminadas se borran directamente de la carpeta.", MUTED, 13, false);
        LinearLayout.LayoutParams noteParams = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        noteParams.topMargin = dp(18);
        box.addView(note, noteParams);

        setPanel(box);
    }

    private void showEmpty() {
        loadToken++;
        hideSwipingUi();
        LinearLayout box = newPanelBox();

        box.addView(centeredText("Sin imágenes", TEXT, 28, true),
                new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        TextView message = centeredText(
                "No se encontraron imágenes compatibles en " + folderLabel() + ".",
                MUTED, 16, false);
        LinearLayout.LayoutParams messageParams = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        messageParams.topMargin = dp(14);
        box.addView(message, messageParams);

        LinearLayout.LayoutParams spacer = new LinearLayout.LayoutParams(MATCH_PARENT, dp(10));
        box.addView(new View(this), spacer);

        addButton(box, "Elegir otra carpeta", KEEP, Color.WHITE, this::pickFolder);
        addButton(box, "Volver a revisar", DARK_BUTTON, Color.WHITE, this::rescan);

        setPanel(box);
    }

    private void showSummary() {
        loadToken++;
        hideSwipingUi();
        LinearLayout box = newPanelBox();

        box.addView(centeredText("Sesión terminada", TEXT, 28, true),
                new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));

        StringBuilder summary = new StringBuilder();
        summary.append("Eliminadas: ").append(deleted).append('\n');
        summary.append("Conservadas: ").append(kept);
        if (failed > 0) {
            summary.append("\nNo se pudieron eliminar: ").append(failed);
            summary.append("\n(siguen en la carpeta)");
        }
        TextView stats = centeredText(summary.toString(), Color.rgb(225, 225, 230), 19, false);
        stats.setLineSpacing(dp(6), 1f);
        LinearLayout.LayoutParams statsParams = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        statsParams.topMargin = dp(18);
        statsParams.bottomMargin = dp(8);
        box.addView(stats, statsParams);

        addButton(box, "Revisar de nuevo", KEEP, Color.WHITE, this::rescan);
        addButton(box, "Elegir otra carpeta", DARK_BUTTON, Color.WHITE, this::pickFolder);

        setPanel(box);
    }

    private void hideSwipingUi() {
        header.setVisibility(GONE);
        card.setVisibility(GONE);
        hintRow.setVisibility(GONE);
    }

    private void setPanel(View box) {
        panel.removeAllViews();
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(box, new FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        panel.addView(scroll, new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT));
        panel.setVisibility(VISIBLE);
    }

    private LinearLayout newPanelBox() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER);
        box.setPadding(dp(28), dp(28), dp(28), dp(28));
        return box;
    }

    private TextView centeredText(String value, int color, int sizeSp, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextColor(color);
        view.setTextSize(sizeSp);
        view.setGravity(Gravity.CENTER);
        if (bold) {
            view.setTypeface(Typeface.DEFAULT_BOLD);
        }
        return view;
    }

    private void addButton(LinearLayout box, String label, int backgroundColor, int textColor, Runnable action) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextColor(textColor);
        button.setTextSize(17);
        button.setTypeface(Typeface.DEFAULT_BOLD);
        button.setAllCaps(false);
        button.setStateListAnimator(null);
        button.setMinWidth(0);
        button.setMinimumWidth(0);
        button.setMinHeight(dp(56));
        button.setMinimumHeight(dp(56));
        button.setPadding(dp(24), dp(14), dp(24), dp(14));
        button.setGravity(Gravity.CENTER);
        button.setBackground(rounded(backgroundColor, dp(16)));
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        params.topMargin = dp(14);
        box.addView(button, params);
    }

    private GradientDrawable rounded(int color, int radiusPx) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radiusPx);
        return drawable;
    }

    private String folderLabel() {
        return treeUri == null ? "la carpeta" : PhotoStore.folderLabel(treeUri);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        loadToken++;
        scanToken++;
        executor.shutdownNow();
        super.onDestroy();
    }
}
