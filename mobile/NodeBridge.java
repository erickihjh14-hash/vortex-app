package com.vortex.app;

import android.content.Context;
import android.content.res.AssetManager;
import android.util.Log;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Starts the embedded Vortex server (Node.js from libnode.so, nodejs-mobile)
 * inside the app process. On first launch the bundled server (assets/server.zip:
 * the server bundle plus its better-sqlite3 native module for Android arm64)
 * is extracted to the app files directory, then Node runs it on
 * http://127.0.0.1:3001 — the Capacitor UI talks to it via VITE_API_BASE_URL.
 *
 * Native .node modules cannot be dlopen'ed from the files directory on modern
 * Android (W^X), so libvsq3.so ships in jniLibs (the native library dir) and
 * better-sqlite3's expected .node path is a symlink into it.
 */
public final class NodeBridge {
    private static final String TAG = "VortexNode";
    private static final String SERVER_ZIP = "server.zip";
    // Bump when the bundled server or its native addon changes so existing
    // installs re-extract server.zip instead of reusing the stale copy in
    // the files dir ("2": Bionic better-sqlite3 + Capacitor CORS origins).
    private static final String SERVER_VERSION = "2";
    private static volatile boolean started = false;

    static {
        System.loadLibrary("node");
        System.loadLibrary("vortexnode");
    }

    private NodeBridge() {}

    public static synchronized void start(Context context) {
        if (started) return;
        started = true;
        final Context app = context.getApplicationContext();
        new Thread(() -> {
            try {
                run(app);
            } catch (Throwable t) {
                Log.e(TAG, "Failed to start embedded Vortex server", t);
            }
        }, "vortex-node").start();
    }

    private static void run(Context app) throws IOException {
        File files = app.getFilesDir();
        File serverDir = new File(files, "server");
        File marker = new File(serverDir, ".vortex-version");
        if (!SERVER_VERSION.equals(readMarker(marker))) {
            deleteRecursively(serverDir);
            serverDir.mkdirs();
            unzip(app.getAssets(), SERVER_ZIP, serverDir);
            writeMarker(marker, SERVER_VERSION);
        }

        // Symlink better-sqlite3's addon into the native library dir so the
        // Android linker namespace accepts it (see class javadoc).
        File releaseDir = new File(serverDir,
                "node_modules/better-sqlite3/build/Release");
        releaseDir.mkdirs();
        File addon = new File(releaseDir, "better_sqlite3.node");
        String nativeLib = new File(app.getApplicationInfo().nativeLibraryDir, "libvsq3.so").getAbsolutePath();
        try {
            if (Files.isSymbolicLink(addon.toPath())) Files.delete(addon.toPath());
            else if (addon.exists()) addon.delete();
            Files.createSymbolicLink(addon.toPath(), Path.of(nativeLib));
        } catch (IOException e) {
            Log.w(TAG, "Could not symlink better_sqlite3.node -> " + nativeLib, e);
        }

        File dataDir = new File(files, "data");
        dataDir.mkdirs();
        File cacheDir = new File(files, "cache");
        cacheDir.mkdirs();

        nativeSetEnv("HOME", files.getAbsolutePath());
        nativeSetEnv("TMPDIR", cacheDir.getAbsolutePath());
        nativeSetEnv("NODE_ENV", "production");
        nativeSetEnv("PORT", "3001");
        nativeSetEnv("HOST", "127.0.0.1");
        nativeSetEnv("FREEAPI_DB_PATH", new File(dataDir, "vortex.db").getAbsolutePath());
        nativeSetEnv("FREEAPI_ENV_PATH", new File(files, ".env").getAbsolutePath());
        nativeSetEnv("VORTEX_NODE_LOG", new File(files, "node.log").getAbsolutePath());

        String index = new File(serverDir, "index.mjs").getAbsolutePath();
        String preload = new File(serverDir, "preload.cjs").getAbsolutePath();
        Log.i(TAG, "Starting embedded Vortex server: " + index);
        int rc = startNodeWithArguments(new String[]{"node", "--require", preload, index});
        Log.i(TAG, "Embedded Vortex server exited with code " + rc);
    }

    private static String readMarker(File marker) {
        try {
            if (!marker.isFile()) return null;
            return new String(Files.readAllBytes(marker.toPath())).trim();
        } catch (IOException e) {
            return null;
        }
    }

    private static void writeMarker(File marker, String version) throws IOException {
        Files.write(marker.toPath(), version.getBytes());
    }

    private static void unzip(AssetManager assets, String assetName, File outDir) throws IOException {
        try (InputStream in = assets.open(assetName);
             ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];
            while ((entry = zip.getNextEntry()) != null) {
                File out = new File(outDir, entry.getName());
                String canonical = out.getCanonicalPath();
                if (!canonical.startsWith(outDir.getCanonicalPath() + File.separator)) {
                    throw new IOException("Zip entry outside target dir: " + entry.getName());
                }
                if (entry.isDirectory()) {
                    out.mkdirs();
                } else {
                    out.getParentFile().mkdirs();
                    try (FileOutputStream fos = new FileOutputStream(out)) {
                        int n;
                        while ((n = zip.read(buffer)) > 0) fos.write(buffer, 0, n);
                    }
                }
                zip.closeEntry();
            }
        }
    }

    private static void deleteRecursively(File f) {
        if (f == null || !f.exists()) return;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) for (File c : children) deleteRecursively(c);
        }
        f.delete();
    }

    private static native void nativeSetEnv(String name, String value);
    private static native int startNodeWithArguments(String[] arguments);
}
