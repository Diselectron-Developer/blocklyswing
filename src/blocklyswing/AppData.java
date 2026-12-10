/*
 * BlocklySwing - Blockly-style visual block editor for Arduino.
 * Copyright 2026 the BlocklySwing authors. Developed by Saliya Ruchiranga.
 * Sponsored by digimetz (https://digimetz.com).
 * Licensed under the Apache License, Version 2.0; see the LICENSE and NOTICE files.
 */
package blocklyswing;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;

/**
 * Where BlocklySwing keeps its own files: a {@code data} folder next to the
 * jar (the project folder when run from NetBeans), so the app is portable
 * and nothing goes into the registry or the user folder.
 *
 * <pre>
 * data/settings.properties   settings (was the registry)
 * data/build/sketches, out   what Verify / Upload compile
 * data/build/cache           arduino-cli's compiled cores
 * data/autosave              crash recovery
 * data/logs                  default folder for Save log…
 * </pre>
 *
 * If that folder can't be written (e.g. under Program Files), the user
 * folder's .blocklyswing is used instead ({@link #fellBack()}). The system
 * property {@code blocklyswing.data} picks another folder (tests use it).
 */
final class AppData {

    private static File dir;
    private static boolean fellBack;
    private static FilePrefs root;

    private AppData() {
    }

    /** The data folder (created if needed). */
    static synchronized File dir() {
        if (dir == null) {
            String forced = System.getProperty("blocklyswing.data");
            File want = forced != null && !forced.isEmpty() ? new File(forced) : new File(appFolder(), "data");
            if (writable(want)) {
                dir = want.getAbsoluteFile();
            } else {
                dir = new File(System.getProperty("user.home"), ".blocklyswing").getAbsoluteFile();
                fellBack = true;
                writable(dir);
            }
        }
        return dir;
    }

    /** True when the folder next to the app couldn't be used (the user folder is used instead). */
    static boolean fellBack() {
        dir();
        return fellBack;
    }

    static File sub(String name) {
        File f = new File(dir(), name);
        f.mkdirs();
        return f;
    }

    static File build() {
        return sub("build");
    }

    static File autosave() {
        return sub("autosave");
    }

    static File logs() {
        return sub("logs");
    }

    static File buildCache() {
        return sub("build" + File.separator + "cache");
    }

    /**
     * The jar's folder; for classes in a folder (NetBeans' build/classes),
     * the project folder (the one with build.xml or nbproject).
     */
    static File appFolder() {
        try {
            File code = new File(AppData.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (code.isFile()) {
                return code.getAbsoluteFile().getParentFile();
            }
            File d = code.getAbsoluteFile();
            for (int i = 0; i < 4 && d != null; i++, d = d.getParentFile()) {
                if (new File(d, "build.xml").isFile() || new File(d, "nbproject").isDirectory()) {
                    return d;
                }
            }
            return code.getAbsoluteFile();
        } catch (Exception e) { // no code source: the working folder
            return new File(System.getProperty("user.dir")).getAbsoluteFile();
        }
    }

    private static boolean writable(File d) {
        try {
            Files.createDirectories(d.toPath());
            File probe = File.createTempFile("probe", ".tmp", d);
            return probe.delete();
        } catch (IOException | SecurityException e) {
            return false;
        }
    }

    // ── Settings ─────────────────────────────────────────────────────────────
    /** BlocklySwing's settings, kept in data/settings.properties. */
    static synchronized Preferences prefs() {
        if (root == null) {
            File f = new File(dir(), "settings.properties");
            boolean fresh = !f.exists();
            root = new FilePrefs(f);
            if (fresh) {
                migrateOldSettings(root.node("/blocklyswing"));
            }
        }
        return root.node("/blocklyswing");
    }

    /** First run: bring over the settings the registry held (and an old crash's autosaves). */
    private static void migrateOldSettings(Preferences to) {
        if (System.getProperty("blocklyswing.data") != null) {
            return; // a chosen folder (tests): start clean
        }
        try {
            Preferences r = Preferences.userRoot();
            for (String node : new String[]{"/blocklyswing", "/v2"}) {
                if (r.nodeExists(node) && copySettings(r.node(node), to)) {
                    break;
                }
            }
        } catch (BackingStoreException | RuntimeException ignored) {
            // settings are a convenience: start fresh if the old ones can't be read
        }
        File oldAuto = new File(new File(System.getProperty("user.home"), ".blocklyswing"), "autosave");
        File[] old = oldAuto.listFiles();
        if (old != null && !fellBack) {
            for (File f : old) {
                try {
                    Files.copy(f.toPath(), new File(autosave(), f.getName()).toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException ignored) {
                }
            }
        }
    }

    /** Copy every key when {@code to} is still empty. True if something was copied. */
    static boolean copySettings(Preferences from, Preferences to) throws BackingStoreException {
        if (to.keys().length > 0 || from.keys().length == 0) {
            return false;
        }
        for (String k : from.keys()) {
            String v = from.get(k, null);
            if (v != null) {
                to.put(k, v);
            }
        }
        to.flush();
        return true;
    }

    /**
     * Preferences kept in one properties file ("/node/path/key=value").
     * Changes are written shortly after they happen (and at exit), to a
     * temporary file first so a crash can't leave half a file.
     */
    static final class FilePrefs extends AbstractPreferences {

        private final Store store;

        /** Shared by all nodes of one file. */
        private static final class Store {
            final File file;
            final TreeMap<String, String> map = new TreeMap<>();
            boolean dirty;
            Thread writer;

            Store(File file) {
                this.file = file;
            }
        }

        FilePrefs(File file) {
            super(null, "");
            store = new Store(file);
            if (file.isFile()) {
                Properties p = new Properties();
                try (InputStream in = new FileInputStream(file)) {
                    p.load(in);
                    for (String k : p.stringPropertyNames()) {
                        store.map.put(k, p.getProperty(k));
                    }
                } catch (IOException ignored) { // unreadable: start fresh
                }
            }
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                synchronized (store) {
                    if (store.dirty) {
                        write(store);
                    }
                }
            }, "settings-save"));
        }

        private FilePrefs(FilePrefs parent, String name) {
            super(parent, name);
            store = parent.store;
        }

        @Override
        public boolean isUserNode() {
            return true; // (the default asks Preferences.userRoot(), i.e. the registry)
        }

        private String key(String k) {
            String p = absolutePath();
            return (p.equals("/") ? "" : p) + "/" + k;
        }

        @Override
        protected void putSpi(String k, String v) {
            synchronized (store) {
                if (!v.equals(store.map.put(key(k), v))) {
                    changed();
                }
            }
        }

        @Override
        protected String getSpi(String k) {
            synchronized (store) {
                return store.map.get(key(k));
            }
        }

        @Override
        protected void removeSpi(String k) {
            synchronized (store) {
                if (store.map.remove(key(k)) != null) {
                    changed();
                }
            }
        }

        @Override
        protected void removeNodeSpi() {
            synchronized (store) {
                String prefix = key("");
                store.map.keySet().removeIf(s -> s.startsWith(prefix));
                changed();
            }
        }

        @Override
        protected String[] keysSpi() {
            synchronized (store) {
                String prefix = key("");
                List<String> l = new ArrayList<>();
                for (String s : store.map.tailMap(prefix).keySet()) {
                    if (!s.startsWith(prefix)) {
                        break;
                    }
                    String rest = s.substring(prefix.length());
                    if (rest.indexOf('/') < 0) {
                        l.add(rest);
                    }
                }
                return l.toArray(new String[0]);
            }
        }

        @Override
        protected String[] childrenNamesSpi() {
            synchronized (store) {
                String prefix = key("");
                Set<String> names = new LinkedHashSet<>();
                for (String s : store.map.tailMap(prefix).keySet()) {
                    if (!s.startsWith(prefix)) {
                        break;
                    }
                    String rest = s.substring(prefix.length());
                    int slash = rest.indexOf('/');
                    if (slash > 0) {
                        names.add(rest.substring(0, slash));
                    }
                }
                return names.toArray(new String[0]);
            }
        }

        @Override
        protected AbstractPreferences childSpi(String name) {
            return new FilePrefs(this, name);
        }

        @Override
        protected void syncSpi() {
        }

        @Override
        protected void flushSpi() {
            synchronized (store) {
                if (store.dirty) {
                    write(store);
                }
            }
        }

        /** Write in a moment (many changes in a row become one write). */
        private void changed() {
            store.dirty = true;
            if (store.writer == null) {
                store.writer = new Thread(() -> {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException ignored) {
                    }
                    synchronized (store) {
                        store.writer = null;
                        if (store.dirty) {
                            write(store);
                        }
                    }
                }, "settings-write");
                store.writer.setDaemon(true);
                store.writer.start();
            }
        }

        private static void write(Store s) {
            Properties p = new Properties() {
                @Override
                public synchronized Enumeration<Object> keys() { // sorted, so the file is easy to read
                    return Collections.enumeration(new java.util.TreeSet<Object>(super.keySet()));
                }
            };
            for (Map.Entry<String, String> e : s.map.entrySet()) {
                p.setProperty(e.getKey(), e.getValue());
            }
            File tmp = new File(s.file.getPath() + ".tmp");
            try {
                if (s.file.getParentFile() != null) {
                    Files.createDirectories(s.file.getParentFile().toPath());
                }
                try (OutputStream out = new FileOutputStream(tmp)) {
                    p.store(out, "BlocklySwing settings");
                }
                try {
                    Files.move(tmp.toPath(), s.file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException atomicNotSupported) {
                    Files.move(tmp.toPath(), s.file.toPath(), StandardCopyOption.REPLACE_EXISTING);
                }
                s.dirty = false;
            } catch (IOException ignored) { // settings are best-effort
            }
        }
    }
}
