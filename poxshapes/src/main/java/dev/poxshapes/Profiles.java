package dev.poxshapes;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/**
 * Settings profiles: save all settings under a name and switch between them (e.g. "Building", "Planning",
 * "Recording a video"). A few ready-made profiles are built in. Stored in config/poxshapes/profiles.
 */
public final class Profiles {
    private Profiles() {}

    /** Built-in profiles: name, description, changes on top of the defaults. */
    public record Builtin(String name, String desc, Consumer<Void> apply) {}

    public static final List<Builtin> BUILTIN = List.of(
            new Builtin("Default", "All settings as they come with the mod", v -> {}),
            new Builtin("Builder", "All building helpers on: guide beam, place hints, check, layer mode, materials", v -> {
                Settings.guideBeam = true; Settings.placeHints = true; Settings.checkWrong = true; Settings.layerMode = 1;
                Settings.scaffoldHints = true; Settings.markOrientation = true; Settings.hudMaterials = true; Settings.autoRefill = true;
            }),
            new Builtin("Minimal", "Just the cubes: small HUD, no sounds, no helpers", v -> {
                Settings.hudMaterials = false; Settings.hudSession = false; Settings.hudOffset = false; Settings.sounds = false;
                Settings.guideBeam = false; Settings.placeHints = false; Settings.scaffoldHints = false; Settings.chestHighlight = false;
                Settings.animations = false;
            }),
            new Builtin("Performance", "For slow computers: short render distance, no mini blocks, no animations", v -> {
                Settings.perfMode = true; Settings.renderDistance = 64; Settings.blueprintMini = false; Settings.cubeAnim = false;
                Settings.animations = false; Settings.shading = false;
            }),
            new Builtin("Video", "Clean screen for recordings: no HUD, no sounds, smooth animations", v -> {
                Settings.hud = false; Settings.sounds = false; Settings.tooltips = false; Settings.animPlace = false;
            }));

    static Path dir() { return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("poxshapes").resolve("profiles"); }

    /** Names of the saved profiles, sorted. */
    public static List<String> saved() {
        List<String> l = new ArrayList<>();
        try (var s = Files.list(dir())) {
            s.forEach(p -> { String n = p.getFileName().toString(); if (n.endsWith(".json")) l.add(n.substring(0, n.length() - 5)); });
        } catch (Exception ignored) {}
        l.sort(String.CASE_INSENSITIVE_ORDER);
        return l;
    }

    static String safe(String name) { return name.replaceAll("[^\\p{L}\\p{N} _\\-]", "").trim(); }

    public static boolean save(String name) {
        String n = safe(name);
        if (n.isEmpty()) return false;
        try {
            Files.createDirectories(dir());
            Files.writeString(dir().resolve(n + ".json"), Settings.toJson().toString(), StandardCharsets.UTF_8);
            Stats.toast("Profile \"" + n + "\" saved");
            return true;
        } catch (Exception e) {
            Stats.toast("Could not save the profile");
            return false;
        }
    }

    public static void load(String name) {
        try {
            JsonObject o = JsonParser.parseString(Files.readString(dir().resolve(safe(name) + ".json"), StandardCharsets.UTF_8)).getAsJsonObject();
            applied(() -> Settings.fromJson(o), name);
        } catch (Exception e) {
            Stats.toast("Could not read the profile");
        }
    }

    public static void apply(Builtin b) {
        applied(() -> { Settings.reset(); b.apply().accept(null); }, b.name());
    }

    private static void applied(Runnable r, String name) {
        boolean hudEdit = Settings.hud;
        r.run();
        current = name;
        ShapeManager.markAllMeshesDirty();
        ShapeManager.markDirty();
        Stats.toast("Profile: " + name + (hudEdit && !Settings.hud ? " (HUD off)" : ""));
    }

    public static void delete(String name) {
        try { dev.poxshapes.core.PoxFiles.delete(dir().resolve(safe(name) + ".json")); } catch (Exception ignored) {}
        if (name.equals(current)) current = null;
    }

    /** Name of the profile loaded last (this session), or null. */
    public static String current;
}
