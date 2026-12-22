package org.ballanced.app;

import org.nemo2.android.ProjectStore;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Locale;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

final class GameProject {
    final File entry;
    final int levels;

    static File require(File parent, String name) throws IOException {
        File file = ProjectStore.child(parent, name);
        if (!file.isFile() || file.length() == 0) throw new IOException("Invalid file · " + name);
        return file;
    }

    // In the v8 release, the AllLevel table in Levelinit lists every map.
    // Removing only the map leaves a selectable but unusable menu entry.
    private static int declaredLevels(File file) throws IOException {
        try (RandomAccessFile data = new RandomAccessFile(file, "r")) {
            if (data.readLong() != 0x4e656d6f20466900L) throw new IOException("Invalid Levelinit.nmo");
            data.seek(16);
            if (Integer.reverseBytes(data.readInt()) != 8) return 0;
            data.seek(28);
            int header = Integer.reverseBytes(data.readInt());
            int packed = Integer.reverseBytes(data.readInt());
            int size = Integer.reverseBytes(data.readInt());
            if (header < 0 || packed <= 0 || size <= 0 || packed > 8 * 1024 * 1024 ||
                    size > 8 * 1024 * 1024 || 64L + header + packed > file.length())
                throw new IOException("Incomplete Levelinit.nmo");
            data.seek(64L + header);
            byte[] bytes = new byte[packed];
            data.readFully(bytes);
            if (size != packed) {
                Inflater inflater = new Inflater();
                try {
                    inflater.setInput(bytes);
                    bytes = new byte[size];
                    if (inflater.inflate(bytes) != size || !inflater.finished())
                        throw new IOException("Cannot read the level list");
                } catch (DataFormatException e) {
                    throw new IOException("Corrupt level list", e);
                } finally {
                    inflater.end();
                }
            }
            String table = new String(bytes, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
            if (!table.contains("level_12.nmo\0")) return 0;
            return table.contains("level_13.nmo\0") ? 13 : 12;
        }
    }

    // Every import gets a new private directory, even when replacing the same ZIP.
    String entryPath(File storage) {
        return storage.getName() + "/" + storage.toPath().relativize(entry.toPath());
    }

    static File cachedEntry(File storage, String path) throws IOException {
        if (path == null || !path.startsWith(storage.getName() + "/")) return null;
        File file = new File(storage.getParentFile(), path);
        if (!file.getName().equalsIgnoreCase("base.cmo") ||
                !file.getCanonicalFile().toPath().startsWith(storage.getCanonicalFile().toPath())) return null;
        return file.isFile() && file.length() > 0 ? file : null;
    }

    GameProject(File storage) throws IOException {
        ArrayList<File> candidates = new ArrayList<>();
        ProjectStore.collect(storage, candidates, ".cmo");
        candidates.removeIf(file -> !file.getName().equalsIgnoreCase("base.cmo"));
        if (candidates.size() != 1) throw new IOException("Choose a game folder containing exactly one base.cmo.");
        File root = candidates.get(0).getParentFile();
        entry = require(root, "base.cmo");
        require(root, "Database.tdb");
        for (String name : new String[]{"Textures", "Sounds", "Text", "3D Entities"}) {
            String[] files = ProjectStore.child(root, name).list();
            if (files == null || files.length == 0) throw new IOException("Empty resource directory · " + name);
        }
        File text = ProjectStore.child(root, "Text");
        for (int i = 1; i <= 5; ++i) require(text, "Tutorial" + i + ".txt");
        File objects = ProjectStore.child(root, "3D Entities");
        require(objects, "Menu.nmo");
        require(objects, "MenuLevel.nmo");
        int expected = declaredLevels(require(objects, "Levelinit.nmo"));
        File maps = ProjectStore.child(objects, "Level");
        for (int i = 1; i <= 12; ++i) require(maps, String.format(Locale.ROOT, "Level_%02d.NMO", i));
        File[] extra = maps.listFiles(f -> "Level_13.NMO".equalsIgnoreCase(f.getName()));
        if (extra == null) throw new IOException("Cannot read the level folder");
        if (extra.length > 0) require(maps, "Level_13.NMO");
        if (expected == 13 && extra.length == 0)
            throw new IOException("This edition requires Level_13.NMO. Import the complete 13-level game.");
        levels = expected != 0 ? expected : (extra.length == 1 ? 13 : 12);
    }
}
