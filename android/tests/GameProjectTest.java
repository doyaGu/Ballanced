package org.ballanced.app;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.zip.DeflaterOutputStream;

public final class GameProjectTest {
    private static void put(File root, String name) throws IOException {
        File file = new File(root, name);
        Files.createDirectories(file.getParentFile().toPath());
        Files.write(file.toPath(), new byte[]{1});
    }

    private static void levelTable(File root, int levels) throws IOException {
        byte[] payload = ("Level_12.NMO\0" + (levels == 13 ? "Level_13.nmo\0" : ""))
                .getBytes(StandardCharsets.US_ASCII);
        ByteArrayOutputStream packed = new ByteArrayOutputStream();
        try (DeflaterOutputStream out = new DeflaterOutputStream(packed)) { out.write(payload); }
        byte[] bytes = levels == 13 ? packed.toByteArray() : payload;
        ByteBuffer file = ByteBuffer.allocate(64 + bytes.length).order(ByteOrder.LITTLE_ENDIAN);
        file.put("Nemo Fi\0".getBytes(StandardCharsets.US_ASCII));
        file.putInt(16, 8).putInt(32, bytes.length).putInt(36, payload.length);
        file.position(64).put(bytes);
        Files.write(new File(root, "3D Entities/Levelinit.nmo").toPath(), file.array());
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 2) {
            int levels = new GameProject(new File(args[0])).levels;
            if (levels != Integer.parseInt(args[1])) throw new AssertionError(levels);
            return;
        }
        File root = new File(args[0]);
        for (String name : new String[]{"base.CMO", "database.tdb", "Sounds/test.wav", "Textures/test.bmp",
                                        "3D Entities/Menu.nmo", "3D Entities/MenuLevel.nmo"})
            put(root, name);
        levelTable(root, 12);
        for (int i = 1; i <= 5; ++i) put(root, "Text/Tutorial" + i + ".txt");
        for (int i = 1; i <= 13; ++i) {
            if (i == 13) {
                levelTable(root, 13);
                try {
                    new GameProject(root);
                    throw new AssertionError("Accepted 13-level menu without map");
                } catch (IOException expected) {
                    if (!expected.getMessage().contains("Level_13.NMO")) throw expected;
                }
            }
            put(root, String.format(Locale.ROOT, "3D Entities/Level/level_%02d.nmo", i));
            try {
                if (new GameProject(root).levels != i || i < 12) throw new AssertionError(i);
            } catch (IOException e) {
                if (i >= 12) throw e;
            }
        }
        GameProject game = new GameProject(root);
        String path = game.entryPath(root);
        File text = new File(root, "Text");
        put(root, "nested/base.cmo");
        File nested = new File(root, "nested/base.cmo");
        if (!nested.equals(GameProject.cachedEntry(root, root.getName() + "/nested/base.cmo")))
            throw new AssertionError("Nested game entry");
        Files.delete(nested.toPath());
        if (!game.entry.equals(GameProject.cachedEntry(root, path)) ||
                GameProject.cachedEntry(root, null) != null ||
                GameProject.cachedEntry(text, path) != null ||
                GameProject.cachedEntry(text, "Text/../base.CMO") != null ||
                GameProject.cachedEntry(root, root.getName() + "/database.tdb") != null ||
                GameProject.cachedEntry(root, root.getName() + "/missing/base.cmo") != null)
            throw new AssertionError("Only reuse a valid entry from the active import");
        if (Directions.joystick(.1f, .1f, 0) != 0 || Directions.buttons(0, 0, 0) != 0)
            throw new AssertionError("dead zone");
        int[] expected = {12, 8, 9, 4, 0, 1, 6, 2, 3};
        for (int i = 0; i < 9; ++i) {
            float x = (i % 3 - 1) * .8f, y = (i / 3 - 1) * .8f;
            if (Directions.joystick(x, y, 0) != expected[i] || Directions.buttons(x, y, 0) != expected[i])
                throw new AssertionError(i);
        }
        int right = Directions.RIGHT, diagonal = right | Directions.DOWN;
        if (Directions.joystick(.16f, 0, 0) != 0 || Directions.joystick(.19f, 0, 0) != right ||
                Directions.joystick(.16f, 0, right) != right || Directions.joystick(.13f, 0, right) != 0)
            throw new AssertionError("stick activation and return");
        for (int i = 0; i < 8; ++i) {
            double edge = Math.toRadians(45 * i + 22.5);
            int first = stick(edge - .2, 0), next = stick(edge + .2, 0);
            if (first == next || stick(edge + .04, first) != first || stick(edge - .04, next) != next ||
                    stick(edge + .12, first) != next || stick(edge - .12, next) != first ||
                    stick(edge + Math.PI - .2, first) == first)
                throw new AssertionError("stick boundary " + i);
        }
        if (Directions.joystick(-.9f, 0, right) != Directions.LEFT ||
                Directions.buttons(.8f, .35f, right) != right || Directions.buttons(.8f, .4f, right) != diagonal ||
                Directions.buttons(.8f, .32f, diagonal) != diagonal || Directions.buttons(.8f, .25f, diagonal) != right ||
                Directions.buttons(0, 0, right) != 0 || Directions.buttons(1.1f, 0, right) != 0)
            throw new AssertionError("reversal or button transition");
        checkControls();
        checkStickTravel();
        checkIndependentKeys();
        System.out.println("GameProject: incomplete, 12 and 13 levels, joystick, buttons and camera controls passed");
    }

    private static void checkControls() {
        Directions keys = new Directions();
        int left = Directions.LEFT, right = Directions.RIGHT, down = Directions.DOWN;
        int turnRight = Directions.SHIFT | right;
        keys.move(down, 1);
        if (keys.poll(0) != down) throw new AssertionError("start moving");
        keys.turn(right);
        if (keys.poll(down) != turnRight) throw new AssertionError("turn while moving");
        keys.move(left | down, 1);
        if (keys.poll(turnRight) != (left | down)) throw new AssertionError("resume latest direction");
        keys.turn(right);
        if (keys.poll(left | down) != 0) throw new AssertionError("release opposite arrow");
        keys.lift();
        if (keys.poll(0) != turnRight || keys.poll(turnRight) != 0) throw new AssertionError("lift during turn");

        keys.move(right, 1);
        keys.move(left, 1);
        if (keys.poll(0) != left) throw new AssertionError("fast reversal");
        keys.move(0, 0);
        if (keys.poll(left) != 0) throw new AssertionError("center");
        keys.move(right, 1);
        keys.lift();
        if (keys.poll(0) != right || keys.poll(right) != 0) throw new AssertionError("short tap");
        keys.move(left, 1);
        keys.turn(right);
        keys.reset();
        if (keys.poll(0) != 0) throw new AssertionError("cancel both touches");
    }

    private static void checkIndependentKeys() {
        Directions keys = new Directions();
        int up = Directions.UP, down = Directions.DOWN, left = Directions.LEFT, right = Directions.RIGHT;
        int vertical = up | down, horizontal = left | right;
        keys.setKeys(vertical, down);
        if (keys.poll(0) != down || keys.poll(down) != down) throw new AssertionError("hold straight");
        keys.setKeys(horizontal, left);
        if (keys.poll(down) != (down | left)) throw new AssertionError("two-key diagonal");
        keys.setKeys(horizontal, right);
        if (keys.poll(down | left) != (down | right)) throw new AssertionError("slide across");
        keys.setKeys(vertical, up);
        if (keys.poll(down | right) != (up | right)) throw new AssertionError("slide up");
        keys.setKeys(horizontal, left);
        keys.setKeys(vertical, down);
        if (keys.poll(up | right) != (down | left)) throw new AssertionError("reverse both axes");
        keys.setKeys(horizontal, left | right);
        if (keys.poll(down | left) != down) throw new AssertionError("opposite keys");
        keys.setKeys(horizontal, right);
        if (keys.poll(down) != (down | right)) throw new AssertionError("restore held key");
        keys.setKeys(vertical, 0);
        if (keys.poll(down | right) != right) throw new AssertionError("release first finger");
        keys.setKeys(horizontal, 0);
        if (keys.poll(right) != 0) throw new AssertionError("release last finger");
        keys.setKeys(horizontal, left);
        keys.setKeys(horizontal, 0);
        if (keys.poll(0) != left || keys.poll(left) != 0) throw new AssertionError("tap");
        keys.setKeys(horizontal, right);
        keys.reset();
        keys.setKeys(vertical, down);
        if (keys.poll(0) != down) throw new AssertionError("stale key after reset");
    }

    private static void checkStickTravel() {
        int down = Directions.DOWN, up = Directions.UP;
        if (Directions.joystick(.13f, .235f, down) != down ||
                Directions.joystick(.235f, .235f, down) != (down | Directions.RIGHT))
            throw new AssertionError("fine steering");
        Directions keys = new Directions();
        keys.move(down, .25f);
        if (keys.poll(0) != down) throw new AssertionError("first nudge");
        keys.move(down, .26f);
        if (keys.poll(down) != 0) throw new AssertionError("jitter retriggered a nudge");
        keys.move(up, .25f);
        if (keys.poll(0) != up) throw new AssertionError("immediate countersteer");
        keys.turn(Directions.LEFT);
        if (keys.poll(up) != (Directions.SHIFT | Directions.LEFT)) throw new AssertionError("turn between nudges");
        int light = presses(keys, .25f), medium = presses(keys, .45f);
        if (light == 0 || light >= medium || medium >= 60 || presses(keys, .65f) != 60)
            throw new AssertionError("increasing stick travel");
        keys.move(down, .26f);
        keys.poll(up);
        keys.lift();
        for (int i = 0; i < 15; ++i)
            if (keys.poll(0) != 0) throw new AssertionError("nudge after lift");
    }

    private static int presses(Directions keys, float radius) {
        int count = 0, previous = 0;
        for (int i = 0; i < 60; ++i) {
            keys.move(Directions.UP, radius);
            previous = keys.poll(previous);
            if (previous == Directions.UP) ++count;
        }
        return count;
    }

    private static int stick(double angle, int previous) {
        return Directions.joystick((float)Math.cos(angle), (float)Math.sin(angle), previous);
    }
}
