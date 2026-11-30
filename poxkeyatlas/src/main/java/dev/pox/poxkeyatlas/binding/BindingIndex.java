package dev.pox.poxkeyatlas.binding;

import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.resource.language.I18n;
import net.minecraft.client.util.InputUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Snapshot of all key bindings: which keys they sit on, and which mod they belong to. */
public final class BindingIndex {
    public final Map<Long, List<KeyBinding>> byKey = new HashMap<>();
    public final Map<String, List<KeyBinding>> byMod = new LinkedHashMap<>();
    private final Map<KeyBinding, String> modOf = new IdentityHashMap<>();
    private static final Map<String, String> MOD_NAMES = new HashMap<>();

    public BindingIndex() {
        rebuild();
    }

    /** An add-on wants this binding left out right now (PoxKeyAtlasApi.leaveOut). */
    public static boolean leftOut(KeyBinding kb, String mod) {
        return dev.pox.poxkeyatlas.api.PoxKeyAtlasApi.isLeftOut(kb, mod);
    }

    public void rebuild() {
        byKey.clear();
        byMod.clear();
        modOf.clear();
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null || client.options == null) {
            return;
        }
        Map<String, List<KeyBinding>> mods = new HashMap<>();
        for (KeyBinding kb : client.options.allKeys) {
            String mod = ModAttribution.modIdOf(kb);
            if (leftOut(kb, mod)) continue; // 1.7.0: add-ons may leave bindings out
            modOf.put(kb, mod);
            mods.computeIfAbsent(mod, m -> new ArrayList<>()).add(kb);
            InputUtil.Key key = KeyBindingHelper.getBoundKeyOf(kb);
            if (key != null && key.getCode() != InputUtil.UNKNOWN_KEY.getCode()) {
                byKey.computeIfAbsent(keyId(key), k -> new ArrayList<>()).add(kb);
            }
        }
        Comparator<KeyBinding> byName = Comparator.comparing(BindingIndex::name, String.CASE_INSENSITIVE_ORDER);
        for (List<KeyBinding> list : byKey.values()) {
            list.sort(byName);
        }
        List<String> order = new ArrayList<>(mods.keySet());
        order.sort((a, b) -> {
            int ra = rank(a), rb = rank(b);
            if (ra != rb) {
                return Integer.compare(ra, rb);
            }
            return modName(a).compareToIgnoreCase(modName(b));
        });
        for (String mod : order) {
            List<KeyBinding> list = mods.get(mod);
            list.sort(byName);
            byMod.put(mod, list);
        }
    }

    private static int rank(String mod) {
        if (ModAttribution.MINECRAFT.equals(mod)) {
            return 0;
        }
        return ModAttribution.UNKNOWN.equals(mod) ? 2 : 1;
    }

    public List<KeyBinding> at(long id) {
        List<KeyBinding> list = byKey.get(id);
        return list == null ? Collections.emptyList() : list;
    }

    public String modOf(KeyBinding kb) {
        String mod = modOf.get(kb);
        return mod == null ? ModAttribution.modIdOf(kb) : mod;
    }

    public static long keyId(InputUtil.Type type, int code) {
        return ((long) type.ordinal() << 32) | (code & 0xFFFFFFFFL);
    }

    public static long keyId(InputUtil.Key key) {
        return keyId(key.getCategory(), key.getCode());
    }

    public static boolean isUnbound(KeyBinding kb) {
        InputUtil.Key key = KeyBindingHelper.getBoundKeyOf(kb);
        return key == null || key.getCode() == InputUtil.UNKNOWN_KEY.getCode();
    }

    public static String name(KeyBinding kb) {
        return I18n.translate(kb.getTranslationKey());
    }

    public static String modName(String modId) {
        if (ModAttribution.MINECRAFT.equals(modId)) {
            return "Minecraft";
        }
        if (ModAttribution.UNKNOWN.equals(modId)) {
            return "Other";
        }
        return MOD_NAMES.computeIfAbsent(modId, id -> FabricLoader.getInstance().getModContainer(id)
                .map(c -> c.getMetadata().getName())
                .orElse(id));
    }

    /** Rebinds a key binding and writes options.txt. */
    public static void bind(KeyBinding kb, InputUtil.Key key) {
        MinecraftClient client = MinecraftClient.getInstance();
        kb.setBoundKey(key);
        KeyBinding.updateKeysByCode();
        client.options.write();
    }

    public static void unbind(KeyBinding kb) {
        bind(kb, InputUtil.UNKNOWN_KEY);
    }
}
