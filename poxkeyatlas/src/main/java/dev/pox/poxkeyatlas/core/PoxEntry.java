package dev.pox.poxkeyatlas.core;

import net.minecraft.client.gui.screen.Screen;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * One tile in the mod list. Created by a mod in its {@link PoxEntrypoint}.
 *
 * <pre>{@code
 * hub.add(PoxEntry.of("poxmusic", "PoxMusic")
 *     .description("YouTube Music in the background")
 *     .iconFromAtlas(PoxMusicClient.class, "/assets/poxmusic/textures/gui/icons.png", Icon.MUSIC.ordinal())
 *     .opens(parent -> new MusicScreen(parent))
 *     .settings(parent -> new MusicSettingsScreen(parent))
 *     .status(() -> player.isPlaying() ? "Playing" : null));
 * }</pre>
 *
 * API rule: methods are only ever added, never removed or changed, so mods built against an older
 * the shared keep working with a newer one.
 */
public final class PoxEntry {
	private final String id;
	private final String name;
	private String description = "";
	private String libraryIcon = "APPS";
	private Class<?> atlasOwner;
	private String atlasPath;
	private int atlasIndex;
	private Function<Screen, Screen> screen;
	private Function<Screen, Screen> settings;
	private Supplier<String> status;
	private int order = 100;
	private String category = "main";
	private int color = 0xFF3B82F6;

	private PoxEntry(String id, String name) {
		this.id = id;
		this.name = name;
	}

	/** @param id the mod id, @param name the name shown on the tile */
	public static PoxEntry of(String id, String name) {
		return new PoxEntry(id, name);
	}

	/** Short text below the name (one line, trimmed if too long; the full text is in the tooltip). */
	public PoxEntry description(String text) {
		this.description = text == null ? "" : text;
		return this;
	}

	/** Icon from the shared PoxUI library by name, e.g. "HEART", "GEAR". Unknown names fall back to APPS. */
	public PoxEntry icon(String libraryIconName) {
		this.libraryIcon = libraryIconName;
		return this;
	}

	/**
	 * Icon from the mod's own PoxUI atlas (made by draw_icons.py: 48x48 cells, 8 per row, R/G/B = main/accent/dim).
	 * Use this for icons the shared library does not have yet.
	 *
	 * @param owner any class of the mod (its class loader finds the file)
	 * @param path  class path of the atlas, e.g. "/assets/poxmusic/textures/gui/icons.png"
	 * @param index cell index (= the ordinal of the mod's Icon enum)
	 */
	public PoxEntry iconFromAtlas(Class<?> owner, String path, int index) {
		this.atlasOwner = owner;
		this.atlasPath = path;
		this.atlasIndex = index;
		return this;
	}

	/**
	 * Icon from a normal PNG (e.g. the mod's 16x16 pixel-art logo), drawn in its own colours.
	 * Pixel art (32 px or smaller) is drawn sharp, bigger pictures smooth.
	 *
	 * @param owner any class of the mod (its class loader finds the file)
	 * @param path  class path of the PNG, e.g. "/assets/poxshapes/textures/gui/icon.png"
	 */
	public PoxEntry iconImage(Class<?> owner, String path) {
		this.atlasOwner = owner;
		this.atlasPath = path;
		this.atlasIndex = -1;
		return this;
	}

	/** Screen that opens when the tile is clicked. Gets the hub as parent (go back to it on Esc). */
	public PoxEntry opens(Function<Screen, Screen> screenFactory) {
		this.screen = screenFactory;
		return this;
	}

	/** Optional settings screen, opened by the small gear on the tile. */
	public PoxEntry settings(Function<Screen, Screen> settingsFactory) {
		this.settings = settingsFactory;
		return this;
	}

	/** Optional live status shown instead of the description (return null for none), e.g. "Playing". */
	public PoxEntry status(Supplier<String> status) {
		this.status = status;
		return this;
	}

	/** Sort order in the hub (lower first, default 100, then by name). */
	public PoxEntry order(int order) {
		this.order = order;
		return this;
	}

	/**
	 * Hub tab of the tile (API 17): {@link PoxHubTabs#MAIN} (default) or a tab a mod made with
	 * {@link PoxHubTabs#define}. The hub shows tabs only when tiles sit in more than one visible tab.
	 */
	public PoxEntry category(String tabId) {
		this.category = tabId == null || tabId.isEmpty() ? "main" : tabId;
		return this;
	}

	public String category() { return category; }

	/**
	 * Colour of the mod in the hub (API 18): tile band / plate, hover border. ARGB, e.g. 0xFF34D399. Default: PoxUI
	 * accent blue. Goes well with a full-colour {@link #iconImage} (96x96 recommended).
	 */
	public PoxEntry color(int argb) {
		this.color = 0xFF000000 | argb;
		return this;
	}

	public int color() { return color; }
	public String id() { return id; }
	public String name() { return name; }
	public String description() { return description; }
	public String libraryIcon() { return libraryIcon; }
	public Class<?> atlasOwner() { return atlasOwner; }
	public String atlasPath() { return atlasPath; }
	public int atlasIndex() { return atlasIndex; }
	public Function<Screen, Screen> screen() { return screen; }
	public Function<Screen, Screen> settingsScreen() { return settings; }
	public int order() { return order; }

	/** Current status text or null. Exceptions from the mod are swallowed. */
	public String currentStatus() {
		if (status == null) return null;
		try {
			return status.get();
		} catch (Throwable t) {
			return null;
		}
	}
}
