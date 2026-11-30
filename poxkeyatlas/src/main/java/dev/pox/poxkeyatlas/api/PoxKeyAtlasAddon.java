package dev.pox.poxkeyatlas.api;

/**
 * Entry point for PoxKeyAtlas add-ons. Declare it in the add-on's fabric.mod.json:
 * <pre>"entrypoints": { "poxkeyatlas": ["my.addon.MyPoxKeyAtlasAddon"] }</pre>
 */
public interface PoxKeyAtlasAddon {
    void init(PoxKeyAtlasApi api);
}
