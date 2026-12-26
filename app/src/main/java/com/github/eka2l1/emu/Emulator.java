/*
 * Copyright (c) 2020 EKA2L1 Team
 * Copyright (c) 2012- PPSSPP Project
 * Adapted as a lean headless JNI bridge for KafeME (no standalone device browser UI).
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package com.github.eka2l1.emu;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.res.AssetManager;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.ParcelFileDescriptor;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.provider.DocumentsContract;
import android.util.Log;
import android.view.Surface;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;

public class Emulator {
    private static final String TAG = "KafeME-EKA2L1";
    private static final String ASSETS_VERSION = "kafeme-eka2l1-v1";

    public static final int INSTALL_DEVICE_ERROR_NONE = 0;
    public static final int INSTALL_DEVICE_ERROR_NOT_EXIST = 1;
    public static final int INSTALL_DEVICE_ERROR_INSUFFICENT = 2;
    public static final int INSTALL_DEVICE_ERROR_RPKG_CORRUPT = 3;
    public static final int INSTALL_DEVICE_ERROR_DETERMINE_PRODUCT_FAIL = 4;
    public static final int INSTALL_DEVICE_ERROR_ALREADY_EXIST = 5;
    public static final int INSTALL_DEVICE_ERROR_GENERAL_FAILURE = 6;
    public static final int INSTALL_DEVICE_ERROR_ROM_FAIL_TO_COPY = 7;
    public static final int INSTALL_DEVICE_ERROR_VPL_FILE_INVALID = 8;
    public static final int INSTALL_DEVICE_ERROR_ROFS_CORRUPTED = 9;
    public static final int INSTALL_DEVICE_ERROR_ROM_CORRUPTED = 10;
    public static final int INSTALL_DEVICE_ERROR_FPSX_CORRUPTED = 11;

    private static final int STORAGE_ERROR_SUCCESS = 0;
    private static final int STORAGE_ERROR_UNKNOWN = -1;

    public static final int INSTALL_NG_GAME_ERROR_NONE = 0;
    public static final int INSTALL_NG_GAME_ERROR_NO_GAME_DATA_FOLDER = 1;
    public static final int INSTALL_NG_GAME_ERROR_MORE_THAN_ONE_DATA_FOLDER = 2;
    public static final int INSTALL_NG_GAME_ERROR_NO_GAME_REGISTERATION_INFO = 3;
    public static final int INSTALL_NG_GAME_ERROR_REGISTERATION_CORRUPTED = 4;
    public static final int INSTALL_NG_GAME_ERROR_GENERAL = 5;

    public static final int STATE_OK = 0;
    public static final int STATE_ERROR_EMPTY = 3;
    public static final int STATE_ERROR_OBJECTS_CHANGED = 4;
    public static final int STATE_ERROR_UNSUPPORTED = 5;

    private static final String[] COLUMNS = new String[] {
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_FLAGS,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED
    };

    public interface ExitListener {
        void onExitRequested();
    }

    @SuppressLint("StaticFieldLeak")
    private static volatile Context context;
    private static volatile WeakReference<Activity> hostActivityRef = new WeakReference<>(null);
    private static volatile ExitListener exitListener;
    private static volatile boolean vibrationEnabled = true;
    private static Vibrator vibrator;
    private static WifiManager.MulticastLock multicastLock;
    private static AlertDialog inputDialog;
    private static AlertDialog questionDialog;
    private static long questionDialogId;

    private static String emulatorDir;
    private static String compatDir;
    private static String configsDir;
    private static String profilesDir;
    private static String scriptsDir;
    private static String screenshotDir;
    private static volatile boolean initialized;
    private static volatile boolean nativeStarted;
    private static volatile boolean attemptedLoad;
    private static volatile boolean nativeLibLoaded;

    private static synchronized void ensureNativeLibraryLoaded() {
        if (!nativeLibLoaded) {
            System.loadLibrary("native-lib");
            nativeLibLoaded = true;
        }
    }

    private static void prepareEnvironment(Context ctx) {
        context = ctx.getApplicationContext();
        File root = new File(context.getFilesDir(), "eka2l1");
        emulatorDir = ensureTrailingSeparator(root.getAbsolutePath());
        compatDir = emulatorDir + "compat/";
        configsDir = emulatorDir + "android/configs/";
        profilesDir = emulatorDir + "android/profiles/";
        scriptsDir = emulatorDir + "scripts/";
        screenshotDir = emulatorDir + "screenshots/";

        ensureDir(emulatorDir);
        ensureDir(configsDir);
        ensureDir(profilesDir);
        ensureDir(scriptsDir);
        ensureDir(screenshotDir);

        File nomedia = new File(emulatorDir, ".nomedia");
        if (!nomedia.exists()) {
            try {
                //noinspection ResultOfMethodCallIgnored
                nomedia.createNewFile();
            } catch (IOException ignored) {}
        }

        boolean shouldUpdate = needsAssetsUpdate(emulatorDir);
        copyAssetFolderIfNeeded("resources", shouldUpdate);
        copyAssetFolderIfNeeded("patch", shouldUpdate);
        copyAssetFolderIfNeeded("compat", shouldUpdate);
        copyAssetFolderIfNeeded("scripts", shouldUpdate);
        if (shouldUpdate) {
            writeAssetsVersion(emulatorDir);
        }

        ensureNativeLibraryLoaded();
        setDirectory(emulatorDir);
    }

    /**
     * Initializes the EKA2L1 native runtime so device installation (`installDevice`) can run
     * even when no Symbian device is installed yet.
     *
     * Upstream `startNative(0)` returns `stage_two()`, which is `false` when zero devices are
     * installed — even though `stage_one()` succeeded and `state->launcher` is ready to install
     * ROM/RPKG packages. It must only be called once per process because calling it again would
     * reassign a joinable `std::thread` (`gr_thread_obj`) and abort via `std::terminate()`.
     *
     * @return true if a Symbian device was found and stage_two/os_thread started; false if no
     *         device is installed yet (safe for `installDevice()`).
     */
    public static synchronized boolean initializeForDeviceInstall(Context ctx) {
        if (!nativeStarted) {
            prepareEnvironment(ctx);
            boolean ready = startNative(0);
            nativeStarted = true;
            attemptedLoad = true;
            initialized = ready;
            Log.i(TAG, "EKA2L1 startNative(0) completed: stageTwoReady=" + ready + " dir=" + emulatorDir);
        }
        return initialized;
    }

    /**
     * Initializes the EKA2L1 native runtime and requires an installed Symbian device so
     * `stage_two()` and the OS thread are live for app installation or launch.
     */
    public static synchronized void initializeHeadless(Context ctx) {
        boolean ready = initializeForDeviceInstall(ctx);
        if (!ready) {
            throw new IllegalStateException(
                "EKA2L1 could not boot an installed Symbian device (Nokia N95 ROM missing or incomplete)."
            );
        }
    }

    public static boolean isInitialized() {
        return initialized;
    }

    public static boolean isNativeStarted() {
        return nativeStarted;
    }

    public static boolean hasAttemptedLoad() {
        return attemptedLoad;
    }

    public static String getEmulatorDir() {
        return emulatorDir;
    }

    public static void setContext(Context ctx) {
        context = ctx != null ? ctx.getApplicationContext() : context;
    }

    public static void setHostActivity(Activity activity) {
        hostActivityRef = new WeakReference<>(activity);
    }

    public static void setExitListener(ExitListener listener) {
        exitListener = listener;
    }

    public static void setVibration(boolean enabled) {
        vibrationEnabled = enabled;
    }

    private static Activity getActiveActivity() {
        Activity a = hostActivityRef.get();
        if (a != null && !a.isFinishing() && !a.isDestroyed()) {
            return a;
        }
        return null;
    }

    private static String ensureTrailingSeparator(String path) {
        return path.endsWith(File.separator) ? path : path + File.separator;
    }

    private static void ensureDir(String path) {
        File f = new File(path);
        if (!f.exists()) {
            //noinspection ResultOfMethodCallIgnored
            f.mkdirs();
        }
    }

    private static boolean needsAssetsUpdate(String rootDir) {
        File versionFile = new File(rootDir, "version");
        String existing = "";
        if (versionFile.exists()) {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(new FileInputStream(versionFile), StandardCharsets.UTF_8))) {
                existing = br.readLine();
                if (existing == null) existing = "";
            } catch (IOException ignored) {}
        }
        return !ASSETS_VERSION.equals(existing.trim());
    }

    private static void writeAssetsVersion(String rootDir) {
        File versionFile = new File(rootDir, "version");
        try (FileOutputStream fos = new FileOutputStream(versionFile)) {
            fos.write(ASSETS_VERSION.getBytes(StandardCharsets.UTF_8));
        } catch (IOException ignored) {}
    }

    private static void copyAssetFolderIfNeeded(String assetFolder, boolean forceOverwrite) {
        File dest = new File(emulatorDir, assetFolder);
        if (dest.exists() && !forceOverwrite) {
            return;
        }
        try {
            copyAssetDir(context.getAssets(), assetFolder, dest.getAbsolutePath());
        } catch (IOException e) {
            Log.w(TAG, "Asset copy warning for " + assetFolder + ": " + e.getMessage());
        }
    }

    private static void copyAssetDir(AssetManager am, String assetPath, String destPath) throws IOException {
        String[] entries = am.list(assetPath);
        if (entries == null || entries.length == 0) {
            File outFile = new File(destPath);
            File parent = outFile.getParentFile();
            if (parent != null && !parent.exists()) {
                //noinspection ResultOfMethodCallIgnored
                parent.mkdirs();
            }
            try (InputStream in = am.open(assetPath); OutputStream out = new FileOutputStream(outFile)) {
                byte[] buf = new byte[16 * 1024];
                int read;
                while ((read = in.read(buf)) != -1) {
                    out.write(buf, 0, read);
                }
            }
            return;
        }
        File dir = new File(destPath);
        if (!dir.exists()) {
            //noinspection ResultOfMethodCallIgnored
            dir.mkdirs();
        }
        for (String name : entries) {
            copyAssetDir(am, assetPath + "/" + name, destPath + "/" + name);
        }
    }

    public static String[] getAppsSafe() {
        String[] raw = getApps();
        return raw != null ? raw : new String[0];
    }

    // ------------------------------------------------------------------
    // Reverse JNI callbacks invoked by libnative-lib.so
    // ------------------------------------------------------------------

    @SuppressLint("unused")
    public static boolean vibrate(int duration) {
        if (!vibrationEnabled || context == null) return false;
        try {
            if (vibrator == null) {
                vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
            }
            if (vibrator == null || !vibrator.hasVibrator()) return false;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(Math.max(10, duration), VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(duration);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    @SuppressLint("unused")
    public static void stopVibrate() {
        if (vibrator != null) {
            try { vibrator.cancel(); } catch (Throwable ignored) {}
        }
    }

    @SuppressLint("unused")
    public static synchronized void setMulticastLock(boolean held) {
        try {
            if (multicastLock == null && context != null) {
                WifiManager wm = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
                if (wm != null) {
                    multicastLock = wm.createMulticastLock("KafeME EKA2L1");
                    multicastLock.setReferenceCounted(false);
                }
            }
            if (multicastLock != null) {
                if (held) multicastLock.acquire();
                else if (multicastLock.isHeld()) multicastLock.release();
            }
        } catch (Throwable ignored) {}
    }

    @SuppressLint("unused")
    public static ClassLoader getAppClassLoader() {
        return context != null ? context.getClassLoader() : Emulator.class.getClassLoader();
    }

    @SuppressLint("unused")
    public static boolean isDebugControlEnabled() {
        return false;
    }

    @SuppressLint("unused")
    public static void debugLaunchApp(long uid) {}

    @SuppressLint("unused")
    public static void debugCloseApp() {
        exitInstance();
    }

    @SuppressLint("unused")
    public static void debugContentChanged() {}

    @SuppressLint("unused")
    public static int openContentUri(String uriString, String mode) {
        if (context == null) return -1;
        try {
            ParcelFileDescriptor pfd = context.getContentResolver().openFileDescriptor(Uri.parse(uriString), mode);
            return pfd != null ? pfd.detachFd() : -1;
        } catch (Exception e) {
            return -1;
        }
    }

    @SuppressLint("unused")
    public static int contentUriCreateDirectory(String rootTreeUri, String dirName) {
        return STORAGE_ERROR_UNKNOWN;
    }

    @SuppressLint("unused")
    public static int contentUriCreateFile(String rootTreeUri, String fileName) {
        return STORAGE_ERROR_UNKNOWN;
    }

    @SuppressLint("unused")
    public static int contentUriMoveFile(String srcFileUri, String srcParentDirUri, String dstParentDirUri) {
        return STORAGE_ERROR_UNKNOWN;
    }

    @SuppressLint("unused")
    public static int contentUriCopyFile(String srcFileUri, String dstParentDirUri) {
        return STORAGE_ERROR_UNKNOWN;
    }

    @SuppressLint("unused")
    public static int contentUriRemoveFile(String fileName) {
        if (context == null) return STORAGE_ERROR_UNKNOWN;
        try {
            return DocumentsContract.deleteDocument(context.getContentResolver(), Uri.parse(fileName))
                ? STORAGE_ERROR_SUCCESS : STORAGE_ERROR_UNKNOWN;
        } catch (Exception e) {
            return STORAGE_ERROR_UNKNOWN;
        }
    }

    @SuppressLint("unused")
    public static int contentUriRenameFileTo(String fileUri, String newName) {
        if (context == null) return STORAGE_ERROR_UNKNOWN;
        try {
            DocumentsContract.renameDocument(context.getContentResolver(), Uri.parse(fileUri), newName);
            return STORAGE_ERROR_SUCCESS;
        } catch (Exception e) {
            return STORAGE_ERROR_UNKNOWN;
        }
    }

    @SuppressLint("unused")
    public static String contentUriGetFileInfo(String fileName) {
        if (context == null) return null;
        try (Cursor c = context.getContentResolver().query(Uri.parse(fileName), COLUMNS, null, null, null)) {
            if (c != null && c.moveToNext()) {
                String mime = c.getString(3);
                String prefix = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime) ? "D|" : "F|";
                return prefix + c.getLong(1) + "|" + c.getString(0) + "|" + c.getLong(4);
            }
        } catch (Exception ignored) {}
        return null;
    }

    @SuppressLint("unused")
    public static boolean contentUriFileExists(String fileUri) {
        if (context == null) return false;
        try (Cursor c = context.getContentResolver().query(
                Uri.parse(fileUri),
                new String[] { DocumentsContract.Document.COLUMN_DOCUMENT_ID },
                null, null, null)) {
            return c != null && c.getCount() > 0;
        } catch (Exception e) {
            return false;
        }
    }

    @SuppressLint("unused")
    public static boolean isExternalStoragePreservedLegacy() {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && Environment.isExternalStorageLegacy();
    }

    @SuppressLint("unused")
    public static String[] listContentUriDir(String uriString) {
        if (context == null) return new String[0];
        ArrayList<String> list = new ArrayList<>();
        try {
            Uri uri = Uri.parse(uriString);
            Uri children = DocumentsContract.buildChildDocumentsUriUsingTree(uri, DocumentsContract.getDocumentId(uri));
            ContentResolver cr = context.getContentResolver();
            try (Cursor c = cr.query(children, COLUMNS, null, null, null)) {
                while (c != null && c.moveToNext()) {
                    String mime = c.getString(3);
                    String prefix = DocumentsContract.Document.MIME_TYPE_DIR.equals(mime) ? "D|" : "F|";
                    list.add(prefix + c.getLong(1) + "|" + c.getString(0) + "|" + c.getLong(4));
                }
            }
        } catch (Exception ignored) {}
        return list.toArray(new String[0]);
    }

    @SuppressLint("unused")
    public static void showInputDialog(String initialText, int maxLen) {
        new Handler(Looper.getMainLooper()).post(() -> {
            Activity host = getActiveActivity();
            if (host == null) {
                submitInput("");
                return;
            }
            if (inputDialog != null) return;
            EditText editText = new EditText(host);
            editText.setLines(2);
            editText.setText(initialText != null ? initialText : "");
            float density = host.getResources().getDisplayMetrics().density;
            LinearLayout container = new LinearLayout(host);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            int margin = (int) (density * 20);
            params.setMargins(margin, (int) (density * 8), margin, 0);
            container.addView(editText, params);

            inputDialog = new AlertDialog.Builder(host)
                .setTitle("Enter text")
                .setView(container)
                .setPositiveButton(android.R.string.ok, (d, i) -> {
                    submitInput(editText.getText().toString());
                    inputDialog = null;
                })
                .setNegativeButton(android.R.string.cancel, (d, i) -> {
                    submitInput("");
                    inputDialog = null;
                })
                .setOnCancelListener(d -> {
                    submitInput("");
                    inputDialog = null;
                })
                .create();
            inputDialog.show();
        });
    }

    @SuppressLint("unused")
    public static void closeInputDialog() {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (inputDialog != null) {
                submitInput("");
                inputDialog.dismiss();
                inputDialog = null;
            }
        });
    }

    private static void finishQuestionDialog(long id, int result) {
        if (questionDialog != null && questionDialogId == id) {
            questionDialog = null;
            submitQuestionDialogResponse(id, result);
        }
    }

    @SuppressLint("unused")
    public static void showQuestionDialog(long id, String text, String yesText, String noText) {
        new Handler(Looper.getMainLooper()).post(() -> {
            Activity host = getActiveActivity();
            if (host == null) {
                submitQuestionDialogResponse(id, 0);
                return;
            }
            if (questionDialog != null) return;
            LinearLayout container = new LinearLayout(host);
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            );
            float density = host.getResources().getDisplayMetrics().density;
            int margin = (int) (density * 20);
            params.setMargins(margin, (int) (density * 10), margin, 0);
            TextView tv = new TextView(host);
            tv.setText(text != null ? text : "");
            container.addView(tv, params);

            AlertDialog.Builder b = new AlertDialog.Builder(host)
                .setTitle("Notice")
                .setView(container)
                .setPositiveButton(
                    (yesText == null || yesText.isEmpty()) ? host.getString(android.R.string.ok) : yesText,
                    (d, i) -> finishQuestionDialog(id, 0)
                );
            if (noText != null && !noText.isEmpty()) {
                b.setNegativeButton(noText, (d, i) -> finishQuestionDialog(id, 1));
            }
            questionDialog = b.create();
            questionDialogId = id;
            questionDialog.setOnCancelListener(d -> finishQuestionDialog(id, -1));
            questionDialog.show();
        });
    }

    @SuppressLint("unused")
    public static void closeQuestionDialog(long id) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (questionDialog != null && questionDialogId == id) {
                questionDialog.dismiss();
                questionDialog = null;
            }
        });
    }

    @SuppressLint("unused")
    public static void exitInstance() {
        new Handler(Looper.getMainLooper()).post(() -> {
            ExitListener l = exitListener;
            if (l != null) {
                l.onExitRequested();
            } else {
                Activity a = getActiveActivity();
                if (a != null) a.finish();
            }
        });
    }

    @SuppressLint("unused")
    public static void prepareAudioRecord() {}

    @SuppressLint("unused")
    public static boolean openWebPage(String url) {
        if (context == null) return false;
        try {
            Intent intent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    // ------------------------------------------------------------------
    // Exact native JNI methods exported by EKA2L1 libnative-lib.so
    // ------------------------------------------------------------------

    private static native void debugCloseNative();
    private static native void setDirectory(String path);
    private static native boolean startNative(int debugControlPort);
    private static native String[] getApps();
    public static native void launchApp(int uid);
    public static native void surfaceChanged(Surface surface, int width, int height);
    public static native void surfaceDestroyed();
    public static native void surfaceRedrawNeeded();
    public static native void pressKey(int key, int keyState);
    public static native void touchScreen(int x, int y, int z, int action, int id);
    public static native int installApp(String path);
    public static native String[] getDevices();
    public static native String[] getDeviceFirmwareCodes();
    public static native void setCurrentDevice(int id, boolean isTemporary);
    public static native void setDeviceName(int id, String newName);
    public static native void rescanDevices();
    public static native boolean deleteDevice(int id);
    public static native int getCurrentDevice();
    public static native boolean isTouchScreenDevice(String firmwareCode);
    public static native int installDevice(String rpkgPath, String romPath, boolean installRPKG, boolean isolateDrives);
    public static native boolean doesRomNeedRPKG(String romPath);
    public static native String[] getPackages();
    public static native void uninstallPackage(int uid, int extIndex);
    public static native void mountSdCard(String path);
    public static native int installNGageGame(String path);
    public static native void loadConfig();
    public static native boolean validHostMapping(String hostname, String target);
    public static native void setLanguage(int languageId);
    public static native void setRtosLevel(int level);
    public static native void updateAppSetting(int uid);
    public static native int[] getScreenModeSizes();
    public static native Bitmap getAppIcon(long uid);
    public static native String[] getLanguageIds();
    public static native String[] getLanguageNames();
    public static native void setScreenParams(int backgroundColor, int scaleRatio, int scaleType, int gravity, String bgImgPath, float bgImgOpacity, boolean bgImgKeepAspect);
    public static native boolean runTest(String testName);
    public static native void submitInput(String text);
    public static native void submitQuestionDialogResponse(long id, int value);
    public static native String[] getSuccessInstalledLicenseGames();
    public static native String[] getFailedInstalledLicenseGames();
    public static native boolean installNG2Licenses(String content);
    public static native void setCurrentMMCID(String newMMCID);
    public static native boolean saveScreenshotTo(String filePath);
    public static native int saveState();
    public static native int loadState(long id);
    public static native long[] getSaveStates();
    public static native byte[] getSaveStateThumbnail(long id, int[] size);
}
