package dev.pox.poxbattle.render;

import dev.pox.poxbattle.PoxBattle;
import dev.pox.poxbattle.data.Data;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.joml.Quaternionf;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;

/**
 * Draws Cobblemon's own Pokemon models (with their textures) in the battle screen through Cobblemon's GUI helper
 * drawProfilePokemon. Reached by reflection, so PoxBattle needs no compile dependency on Cobblemon and simply shows
 * no models if a Cobblemon version changes the helper. By default a model stands still (its state gets no time).
 * Where a caller sets {@link #live} around its draw (battle stage, the big views) and the setting "Pokemon
 * animations" is on, the state gets the real time between frames, so Cobblemon's own idle animation plays, and
 * {@link #play} starts one of the model's named animations (physical, special, status, recoil, faint, cry) - the
 * same ones Cobblemon plays in its battles. A model without such an animation simply does nothing. No camera moves.
 */
public final class Models {
	private Models() {}

	private static boolean ready, broken;
	private static Method draw, byName, byDex, forms, formOnlyId, aspects, resourceId;
	/** Cobblemon's model resolvers per species (Pokemon without one would show Cobblemon's stand-in doll). */
	private static Map<?, ?> variations;
	private static Method variantList, variantAspects, repoVariations;
	private static Object repoInstance;
	private static Constructor<?> renderable, floating;
	private static Method portrait, setAspects, addFirst, getPrimary, getActive;

	/** Set by a caller around its draw calls: these models move (see the class comment). Always reset to false after. */
	public static boolean live;
	private static final Map<Object, Long> LAST_DRAW = new IdentityHashMap<>();
	/** The state last drawn live per key ("p1", "p2", "dex", ...): what {@link #play} talks to. */
	private static final Map<String, Object> LIVE_STATE = new HashMap<>();

	private static boolean animated() { return live && dev.pox.poxbattle.Config.get().modelAnimations; }

	/** Starts the first of the named animations the model drawn live under this key has; nothing if it has none. */
	public static void play(String key, String... names) {
		Object st = LIVE_STATE.get(key);
		if (st == null || addFirst == null || !dev.pox.poxbattle.Config.get().modelAnimations) return;
		try {
			addFirst.invoke(st, new LinkedHashSet<>(Arrays.asList(names)));
		} catch (Throwable t) {
			warnOnce("animation " + names[0], "could not start: " + (t.getCause() != null ? t.getCause() : t));
		}
	}

	/** The pose type drawn per key ("dex" ...) instead of the profile pose: "WALK", "SLEEP" ... (see {@link #pose}). */
	private static final Map<String, Object> POSE_FOR = new HashMap<>();
	private static final Map<String, String> POSE_NAME = new HashMap<>();
	private static Class<?> poseTypeClass;

	/** Draws the model under this key in another pose type ("WALK", "SLEEP", "FLY" ...); "" = the usual profile pose. */
	public static void pose(String key, String type) {
		if (type == null || type.isEmpty() || poseTypeClass == null) { POSE_FOR.remove(key); POSE_NAME.remove(key); return; }
		try { POSE_FOR.put(key, poseTypeClass.getField(type).get(null)); POSE_NAME.put(key, type); } catch (Throwable t) { POSE_FOR.remove(key); POSE_NAME.remove(key); }
	}

	/** A pose drawn per key by its name, e.g. the battle stance ("battle-standing"); see {@link #battlePose}. */
	private static final Map<String, String> FORCED_POSE = new HashMap<>();
	private static java.lang.reflect.Field poseCondition;

	/**
	 * Draws the model under this key in its battle stance (null = back to normal). Menus never pick a battle pose by
	 * themselves (Cobblemon asks for an entity in battle), but some models only show parts there: Ogerpon wears its
	 * mask only in battle. Same pose type as standing, so the frame stays.
	 */
	public static void battlePose(String key, String poseName) {
		if (poseName == null || poseName.isEmpty()) { if (FORCED_POSE.remove(key) != null) pose(key, ""); return; }
		FORCED_POSE.put(key, poseName);
		pose(key, "STAND");
	}

	/** The names of the battle poses of the model last drawn live under this key ("battle-standing" ...). */
	@SuppressWarnings("unchecked")
	public static List<String> battlePoses(String key) {
		List<String> out = new ArrayList<>();
		Object st = LIVE_STATE.get(key);
		if (st == null) return out;
		try {
			Object model = st.getClass().getMethod("getCurrentModel").invoke(st);
			if (model == null) return out;
			for (Map.Entry<String, ?> e : ((Map<String, ?>) model.getClass().getMethod("getPoses").invoke(model)).entrySet()) {
				Object pz = e.getValue();
				String n = String.valueOf(pz.getClass().getMethod("getPoseName").invoke(pz));
				if ((e.getKey() + " " + n).toLowerCase(Locale.ROOT).contains("battle")) out.add(e.getKey());
			}
		} catch (Throwable t) {
			warnOnce("battle poses of " + key, "could not read the model's poses: " + t);
		}
		return out;
	}

	/** For one drawing: every pose of the model is unsuitable except the wanted one. Returns what to put back. */
	@SuppressWarnings("unchecked")
	private static List<Object[]> forcePose(Object state, String wanted) {
		List<Object[]> back = new ArrayList<>();
		try {
			Object model = state.getClass().getMethod("getCurrentModel").invoke(state);
			if (model == null) return back;   // the first drawing: known from the next one on
			Map<String, ?> poses = (Map<String, ?>) model.getClass().getMethod("getPoses").invoke(model);
			if (!poses.containsKey(wanted)) return back;
			if (poseCondition == null) {
				poseCondition = poses.get(wanted).getClass().getDeclaredField("condition");
				poseCondition.setAccessible(true);
			}
			Class<?> fn = poseCondition.getType();
			Object yes = java.lang.reflect.Proxy.newProxyInstance(fn.getClassLoader(), new Class<?>[]{fn}, (p, mth, a) -> mth.getName().equals("invoke") ? Boolean.TRUE : null);
			Object no = java.lang.reflect.Proxy.newProxyInstance(fn.getClassLoader(), new Class<?>[]{fn}, (p, mth, a) -> mth.getName().equals("invoke") ? Boolean.FALSE : null);
			for (Map.Entry<String, ?> e : poses.entrySet()) {
				back.add(new Object[]{e.getValue(), poseCondition.get(e.getValue())});
				poseCondition.set(e.getValue(), e.getKey().equals(wanted) ? yes : no);
			}
		} catch (Throwable t) {
			unforce(back);
			back.clear();
			warnOnce("forced pose " + wanted, "could not show this pose: " + t);
		}
		return back;
	}

	private static void unforce(List<Object[]> back) {
		for (Object[] b : back) try { poseCondition.set(b[0], b[1]); } catch (Throwable ignored) {}
	}

	/** The pose types to offer, in this order, with their names for the player. */
	public static final String[][] POSE_TYPES = {{"STAND", "Standing"}, {"WALK", "Walking"}, {"SLEEP", "Sleeping"}, {"HOVER", "Hovering"},
		{"FLY", "Flying"}, {"FLOAT", "Floating"}, {"SWIM", "Swimming"}, {"GLIDE", "Gliding"}};

	/**
	 * What the model last drawn live under this key can do: [0] = the pose types it has a pose for ("WALK" ...),
	 * [1] = the names of its animations that can be played ("cry", "physical" ...). Empty lists when it was not drawn
	 * live yet (animations switched off) or the game's classes are different.
	 */
	@SuppressWarnings("unchecked")
	public static List<List<String>> moves(String key) {
		List<String> poses = new ArrayList<>(), anims = new ArrayList<>();
		Object st = LIVE_STATE.get(key);
		if (st != null) try {
			Object model = st.getClass().getMethod("getCurrentModel").invoke(st);
			if (model != null) {
				Set<String> types = new HashSet<>();
				for (Object pz : ((Map<String, ?>) model.getClass().getMethod("getPoses").invoke(model)).values())
					for (Object t : (Set<?>) pz.getClass().getMethod("getPoseTypes").invoke(pz)) types.add(String.valueOf(t));
				for (String[] pt : POSE_TYPES) if (types.contains(pt[0])) poses.add(pt[0]);
				anims.addAll(new TreeSet<>(((Map<String, ?>) model.getClass().getMethod("getAnimations").invoke(model)).keySet()));
			}
		} catch (Throwable t) {
			warnOnce("moves of " + key, "could not read the model's poses: " + t);
		}
		return List.of(poses, anims);
	}

	/** Whether the model under this key is in a played animation right now (test bench, and to hold a fainting model). */
	public static boolean playing(String key) {
		Object st = LIVE_STATE.get(key);
		if (st == null || getPrimary == null) return false;
		try {
			return getPrimary.invoke(st) != null || (getActive != null && !((Collection<?>) getActive.invoke(st)).isEmpty());
		} catch (Throwable t) {
			return false;
		}
	}
	private static Object poseProfile, transformProfile;
	/** species name -> RenderablePokemon (Optional.empty() = no model for it). */
	private static final Map<String, Optional<Object>> RENDERABLE = new HashMap<>();
	/** "side:species" -> pose state, kept so a model keeps its pose. */
	private static final Map<String, Object> STATES = new HashMap<>();

	private static boolean init() {
		if (ready || broken) return ready;
		try {
			ClassLoader cl = Models.class.getClassLoader();
			Class<?> utils = Class.forName("com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt", false, cl);
			Class<?> cRenderable = Class.forName("com.cobblemon.mod.common.pokemon.RenderablePokemon", false, cl);
			Class<?> cSpecies = Class.forName("com.cobblemon.mod.common.pokemon.Species", false, cl);
			Class<?> cForm = Class.forName("com.cobblemon.mod.common.pokemon.FormData", false, cl);
			Class<?> cDex = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies", false, cl);
			Class<?> cPose = Class.forName("com.cobblemon.mod.common.entity.PoseType", false, cl);
			Class<?> cTransform = Class.forName("com.cobblemon.mod.common.client.gui.ProfileTransformType", false, cl);
			Class<?> cFloating = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.FloatingState", false, cl);
			for (Method m : utils.getMethods())
				if (m.getName().equals("drawProfilePokemon") && m.getParameterCount() == 16 && m.getParameterTypes()[0] == cRenderable) draw = m;
			byName = cDex.getMethod("getByName", String.class);
			byDex = cDex.getMethod("getByPokedexNumber", int.class, String.class);
			forms = cSpecies.getMethod("getForms");
			formOnlyId = cForm.getMethod("formOnlyShowdownId");
			aspects = cForm.getMethod("getAspects");
			for (Constructor<?> c : cRenderable.getConstructors()) if (c.getParameterCount() == 3) renderable = c;
			floating = cFloating.getConstructor();
			try {
				Class<?> gui = Class.forName("com.cobblemon.mod.common.api.gui.GuiUtilsKt", false, cl);
				for (Method m : gui.getMethods())
					if (m.getName().equals("drawPosablePortrait") && m.getParameterCount() == 7 && m.getParameterTypes()[4] == boolean.class) portrait = m;
				for (Method m : cFloating.getMethods()) if (m.getName().equals("setCurrentAspects")) setAspects = m;
				for (Method m : cFloating.getMethods()) {
					if (m.getName().equals("addFirstAnimation") && m.getParameterCount() == 1) addFirst = m;
					if (m.getName().equals("getPrimaryAnimation") && m.getParameterCount() == 0) getPrimary = m;
					if (m.getName().equals("getActiveAnimations") && m.getParameterCount() == 0) getActive = m;
				}
			} catch (Throwable t) {
				portrait = null;
			}
			try {
				resourceId = cSpecies.getMethod("getResourceIdentifier");
				Class<?> repo = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository", false, cl);
				repoInstance = repo.getField("INSTANCE").get(null);
				repoVariations = repo.getMethod("getVariations");
				variations = (Map<?, ?>) repoVariations.invoke(repoInstance);
			} catch (Throwable t) {
				variations = null;   // cannot tell: draw everything
			}
			poseProfile = cPose.getField("PROFILE").get(null);
			poseTypeClass = cPose;
			transformProfile = cTransform.getField("PROFILE").get(null);
			ready = draw != null && renderable != null;
			if (!ready) broken = true;
		} catch (Throwable t) {
			broken = true;
			PoxBattle.LOG.warn("PoxBattle: Pokemon models not available ({})", t.toString());
		}
		return ready;
	}

	/** Cobblemon species and the aspects of the form for a PoxBattle species name, or null. */
	private record Resolved(Object species, Set<String> formAspects, Set<String> allFormAspects, Map<String, Object> serverForms) {}

	/** Test bench: how many Pokemon have forms that only the game knows, with examples. */
	public static String benchServerForms() {
		int n = 0;
		StringBuilder ex = new StringBuilder();
		for (Data.Species sp : Data.get().species) {
			if (sp.base() != null && !sp.base().isEmpty() && !sp.base().equals(sp.name())) continue;
			Optional<Resolved> r = init() ? resolve(sp.name()) : Optional.empty();
			if (r.isEmpty() || r.get().serverForms().isEmpty()) continue;
			n++;
			if (n <= 14) { ex.append(' ').append(sp.name()).append(r.get().serverForms().keySet()); ServerForm f = serverForm(sp.name(), r.get().serverForms().keySet().iterator().next()); if (n <= 3 && f != null) ex.append(f); }
		}
		return n + " Pokemon |" + ex;
	}

	/** A form the game (the server's species data) has but the battle data does not know yet, e.g. a new "Bond" form. */
	public record ServerForm(String name, List<String> types, Map<String, Integer> stats, List<String> abilities, double weightkg) {}

	/**
	 * The game's own data of such a form, by the aspect it is shown with in the skin list - or null when the aspect is
	 * a plain skin. Types, base stats and abilities as Cobblemon has them.
	 */
	public static ServerForm serverForm(String speciesName, String aspect) {
		if (aspect == null || aspect.isEmpty() || !init()) return null;
		Optional<Resolved> r = resolve(speciesName);
		Object f = r.isEmpty() ? null : r.get().serverForms().get(aspect);
		if (f == null) return null;
		try {
			List<String> types = new ArrayList<>();
			for (String m : new String[]{"getPrimaryType", "getSecondaryType"}) {
				Object t = f.getClass().getMethod(m).invoke(f);
				if (t != null) { String n = String.valueOf(t.getClass().getMethod("getName").invoke(t)); types.add(Character.toUpperCase(n.charAt(0)) + n.substring(1).toLowerCase(Locale.ROOT)); }
			}
			Map<String, Integer> stats = new HashMap<>();
			for (Map.Entry<?, ?> e : ((Map<?, ?>) f.getClass().getMethod("getBaseStats").invoke(f)).entrySet()) {
				java.lang.reflect.Method id = e.getKey().getClass().getMethod("getShowdownId");
				id.setAccessible(true);
				stats.put(String.valueOf(id.invoke(e.getKey())), (Integer) e.getValue());
			}
			List<String> abilities = new ArrayList<>();
			Object pool = f.getClass().getMethod("getAbilities").invoke(f);
			if (pool instanceof Iterable<?> it) for (Object pa : it) {
				java.lang.reflect.Method tm = pa.getClass().getMethod("getTemplate");
				tm.setAccessible(true);
				Object tpl = tm.invoke(pa);
				String id = String.valueOf(tpl.getClass().getMethod("getName").invoke(tpl));
				Data.Named known = Data.get().abilityById.get(Data.toId(id));
				String shown = known != null ? known.name() : Character.toUpperCase(id.charAt(0)) + id.substring(1);
				if (!abilities.contains(shown)) abilities.add(shown);
			}
			double kg = ((Number) f.getClass().getMethod("getWeight").invoke(f)).doubleValue() / 10.0;
			Data.Species sp = Data.get().speciesById.get(Data.toId(speciesName));
			String base = sp == null ? speciesName : sp.base() == null || sp.base().isEmpty() ? sp.name() : sp.base();
			// the same types and base stats as the Pokemon itself: only a look (Unown's letters ...), nothing to tell
			if (sp != null && sp.types().equals(types) && sp.stats().equals(stats)) return null;
			return new ServerForm(base + "-" + f.getClass().getMethod("getName").invoke(f), types, stats, abilities, kg);
		} catch (Throwable t) {
			warnOnce(speciesName + "|" + aspect, "form data not readable: " + t);
			return null;
		}
	}
	private static final Map<String, Optional<Resolved>> RESOLVED = new HashMap<>();

	/** Failed lookups are tried again after this time (resources and the server's Pokemon data can still arrive). */
	private static final long RETRY_MS = 10_000;
	private static final Map<String, Long> RETRY_AT = new HashMap<>();
	private static final Set<String> WARNED = new HashSet<>();

	private static void warnOnce(String name, String why) {
		FAILURES.put(name, why);
		if (WARNED.add(name)) PoxBattle.LOG.warn("PoxBattle: no model for {} ({})", name, why);
	}

	/** Cobblemon's current model resolvers (looked up each time: a resource reload may replace the map). */
	private static Map<?, ?> variations() {
		try {
			if (repoInstance != null && repoVariations != null) return (Map<?, ?>) repoVariations.invoke(repoInstance);
		} catch (Throwable ignored) {}
		return variations;
	}

	private static <T> Optional<T> cached(Map<String, Optional<T>> cache, String key, java.util.function.Function<String, Optional<T>> make) {
		Optional<T> v = cache.get(key);
		if (v != null && (v.isPresent() || System.currentTimeMillis() < RETRY_AT.getOrDefault("c:" + key, 0L))) return v;
		v = make.apply(key);
		cache.put(key, v);
		if (v.isEmpty()) RETRY_AT.put("c:" + key, System.currentTimeMillis() + RETRY_MS);
		return v;
	}

	private static Optional<Resolved> resolve(String speciesName) {
		return cached(RESOLVED, speciesName, n -> {
			Data.Species sp = Data.get().speciesById.get(Data.toId(n));
			String base = sp == null ? n : sp.base() == null || sp.base().isEmpty() ? sp.name() : sp.base();
			Object species;
			// the form as Cobblemon names it: Delta may list a look as its own Pokemon ("Absovoir-Flare", #2136)
			// where Cobblemon has one Pokemon with looks ("absovoir" #2139, aspects flare / plasma)
			String formeName = sp == null || sp.forme() == null ? "" : sp.forme();
			// some entries of the data have no forme name ("Celebi-Delta", "Keldeo-Delta"): the rest of the name is it
			if (formeName.isEmpty() && sp != null && !sp.name().equals(base) && sp.name().startsWith(base + "-"))
				formeName = sp.name().substring(base.length() + 1);
			// Bond forms: the game's form "bond" is what the Pokemon turns into (the data names that after the ability,
			// "Crawdaunt-Crush"); the data's "<name>-Bond" is the normal Pokemon before it changes
			if (sp != null && Data.get().isBondForm(sp.name())) formeName = "Bond";
			else if (sp != null && Data.get().isBondHolder(sp.name())) formeName = "";
			try {
				species = byName.invoke(null, Data.toId(base));
				if (species == null) {
					String[] parts = (sp == null ? n : sp.name()).split("-");
					for (int k = parts.length - 1; k >= 1 && species == null; k--) {
						species = byName.invoke(null, Data.toId(String.join("-", Arrays.copyOf(parts, k))));
						if (species != null) formeName = String.join("-", Arrays.copyOfRange(parts, k, parts.length));
					}
				}
				if (species == null && sp != null && sp.num() > 0) {
					// numbers differ between the Delta data and Cobblemon: only a Pokemon with the same name start counts
					Object byNum = byDex.invoke(null, (int) sp.num(), "cobblemon");
					String path = byNum == null ? "" : Data.toId(String.valueOf(resourceId.invoke(byNum)).replaceFirst("^.*:", ""));
					String want = Data.toId(base);
					if (!path.isEmpty() && (want.startsWith(path) || path.startsWith(want))) species = byNum;
				}
			} catch (Throwable t) {
				warnOnce(n, "species lookup failed: " + t);
				return Optional.empty();
			}
			if (species == null) { warnOnce(n, "Cobblemon has no Pokemon '" + Data.toId(base) + "'"); return Optional.empty(); }
			// a Bond form of a form ("Lucario-Delta-Aura"): the game calls it "bond" on top of that form ("Delta-Bond")
			if (sp != null && Data.get().isBondForm(sp.name()) && formeName.contains("-"))
				formeName = formeName.substring(0, formeName.lastIndexOf('-')) + "-Bond";
			// Pokemon without a model of their own are drawn with Cobblemon's stand-in (as in the world)
			Set<String> asp = new HashSet<>(), all = new HashSet<>();
			Map<String, Object> serverOnly = new HashMap<>();
			String forme = Data.toId(formeName);
			try {
				Set<String> knownFormes = formeIds(Data.get()).getOrDefault(Data.toId(base), Set.of());
				for (Object f : (List<?>) forms.invoke(species)) {
					List<String> fa = new ArrayList<>();
					for (Object a : (List<?>) aspects.invoke(f)) fa.add(String.valueOf(a));
					// a form of the game that the battle data has no Pokemon for (a new form of the server): it is
					// shown as a look of the Pokemon, with the game's own data of it
					String fid = String.valueOf(formOnlyId.invoke(f));
					boolean known = fa.isEmpty() || fid.isEmpty() || fa.get(0).startsWith("region-bias") || knownFormes.contains(fid) || fa.stream().anyMatch(a -> formLike(a, n))
						|| Data.get().speciesById.containsKey(Data.toId(base) + fid);
					if (!known && sp != null) { serverOnly.put(fa.get(0), f); continue; }
					all.addAll(fa);
					if (!forme.isEmpty() && String.valueOf(formOnlyId.invoke(f)).equals(forme)) asp.addAll(fa);
				}
			} catch (Throwable t) {
				PoxBattle.LOG.warn("PoxBattle: forms of {} not readable ({}), using the form name", n, t.toString());
			}
			// forms Cobblemon's species data does not know (Delta forms without the server's data): the forme names
			// of the Delta data that the model variants use as aspects ("delta", "mega" ...)
			Set<String> used = variantAspects(species);
			for (String a : used) if (formLike(a, n)) all.add(a);
			if (asp.isEmpty() && !formeName.isEmpty()) {
				// whole forme name first ("Mega-X" -> "mega_x" / "mega-x" / "megax"), else its parts ("Delta-Summer")
				String low = formeName.toLowerCase(Locale.ROOT);
				for (String full : new String[]{low.replace('-', '_'), low, Data.toId(formeName)})
					if (asp.isEmpty() && used.contains(full)) asp.add(full);
				if (asp.isEmpty()) for (String part : formeName.split("-")) { String id = Data.toId(part); if (used.contains(id)) asp.add(id); }
			}
			// the species data's aspects that no look uses (offline, or the pack names them differently: Cobblemon's
			// "resolute-form" against the pack's "resolute"): the form's name decides, as for unknown forms
			if (!asp.isEmpty() && !formeName.isEmpty()) {
				boolean anyUsed = false;
				for (String a : asp) if (used.contains(a)) anyUsed = true;
				if (!anyUsed) {
					String low = formeName.toLowerCase(Locale.ROOT);
					Set<String> guess = new HashSet<>();
					for (String full : new String[]{low.replace('-', '_'), low, Data.toId(formeName)}) if (guess.isEmpty() && used.contains(full)) guess.add(full);
					if (guess.isEmpty()) for (String part : formeName.split("-")) { String id = Data.toId(part); if (used.contains(id)) guess.add(id); }
					if (!guess.isEmpty()) { asp.clear(); asp.addAll(guess); }
				}
			}
			// a part of the form's name that only appears inside a longer aspect of the looks: "Delta-Autumn" ->
			// "snor-autumn", "Ruby" -> "ruby_underground" (only when that part matched nothing else, and only one look has it)
			if (!formeName.isEmpty()) for (String part : formeName.split("-")) {
				String id = Data.toId(part);
				if (id.length() < 3 || asp.contains(id)) continue;
				boolean inAsp = false;
				for (String a : asp) for (String t : a.split("[-_]")) if (t.equals(id)) inAsp = true;
				if (inAsp) continue;
				List<String> found = new ArrayList<>();
				for (String a : used) {
					if (a.equals(id)) continue;
					for (String t : a.split("[-_]")) if (t.equals(id)) { found.add(a); break; }
				}
				if (found.size() == 1) { asp.add(found.get(0)); all.add(found.get(0)); }
			}
			// a form of a form whose look has an aspect of its own, named the other way round: "ATOM-Mega" is drawn for
			// the aspects "atom" + "mega-atom", not "mega" (that one is the plain Mega's look)
			String[] parts = formeName.split("-");
			for (int i = 0; i < parts.length; i++) for (int j = 0; j < parts.length; j++) {
				if (i == j) continue;
				String x = Data.toId(parts[i]), y = Data.toId(parts[j]);
				for (String joined : new String[]{x + "-" + y, x + "_" + y}) {
					if (!used.contains(joined) || asp.contains(joined)) continue;
					asp.add(joined);
					all.add(joined);
					if (used.contains(y)) asp.add(y);
					boolean together = false;   // does any look ask for the joined aspect and the plain one at once?
					for (Set<String> v : variantSets(species)) if (v.contains(joined) && v.contains(x)) together = true;
					if (!together) asp.remove(x);
				}
			}
			fill(species, asp);
			return Optional.of(new Resolved(species, asp, all, serverOnly));
		});
	}

	/**
	 * The form's look may ask for more aspects than the form has: Delta Chatot's look is made for ["delta", "male"],
	 * Mega Ruby Diancie's for ["mega-ruby", "ruby_underground"]. When no look fits the form's aspects alone, the look
	 * that has all of them and needs the fewest more gives those (gender included).
	 */
	private static void fill(Object species, Set<String> asp) {
		if (asp.isEmpty()) return;
		List<Set<String>> sets = variantSets(species);
		for (Set<String> v : sets) if (asp.containsAll(v) && !java.util.Collections.disjoint(v, asp)) return;   // a look fits already
		Set<String> best = null;
		for (Set<String> v : sets) {
			if (!v.containsAll(asp)) continue;
			Set<String> more = new HashSet<>(v);
			more.removeAll(asp);
			more.remove("shiny");
			if (more.contains("female") && sets.stream().anyMatch(o -> o.containsAll(asp) && o.contains("male"))) continue;   // male first
			if (best == null || more.size() < best.size()) best = more;
		}
		if (best != null) asp.addAll(best);
	}

	/** Every aspect any model variant of the species uses. */
	private static Set<String> variantAspects(Object species) {
		Set<String> out = new HashSet<>();
		for (Set<String> a : variantSets(species)) out.addAll(a);
		return out;
	}

	private static List<Set<String>> variantSets(Object species) {
		List<Set<String>> out = new ArrayList<>();
		Map<?, ?> vars = variations();
		if (vars == null) return out;
		try {
			Object resolver = vars.get(resourceId.invoke(species));
			if (resolver == null) return out;
			if (variantList == null) variantList = resolver.getClass().getMethod("getVariations");
			for (Object v : (List<?>) variantList.invoke(resolver)) {
				if (variantAspects == null) variantAspects = v.getClass().getMethod("getAspects");
				Set<String> a = new HashSet<>();
				for (Object x : (Set<?>) variantAspects.invoke(v)) a.add(String.valueOf(x));
				out.add(a);
			}
		} catch (Throwable ignored) {}
		return out;
	}

	/** Cobblemon's Pokemon to draw (form aspects plus the extra ones: skin, shiny), or empty when there is no model. */
	private static Optional<Object> renderableOf(String speciesName, Set<String> extra) { return renderableOf(speciesName, extra, false); }

	private static Optional<Object> renderableOf(String speciesName, Set<String> extra, boolean noForm) {
		String key = speciesName + "|" + new TreeSet<>(extra) + (noForm ? "|noform" : "");
		return cached(RENDERABLE, key, k -> {
			Optional<Resolved> r = resolve(speciesName);
			if (r.isEmpty()) return Optional.empty();
			if (noForm && r.get().formAspects().isEmpty()) return Optional.empty();   // same as the normal try
			try {
				Set<String> asp = noForm ? new HashSet<>() : new HashSet<>(r.get().formAspects());
				asp.addAll(extra);
				complete(r.get().species(), asp, extra);
				return Optional.of(renderable.newInstance(r.get().species(), asp, ItemStack.EMPTY));
			} catch (Throwable t) {
				warnOnce(speciesName, "could not prepare " + asp(r.get(), extra) + ": " + t);
				return Optional.empty();
			}
		});
	}

	/**
	 * A look that only exists together with other aspects gets them: the server's "bond" look of Blaziken is made for
	 * ["bond", "delta"], so choosing "bond" alone would match no model variant and show the normal Pokemon. For every
	 * chosen aspect that no variant covers with the aspects at hand, the variant needing the fewest more is taken.
	 */
	private static void complete(Object species, Set<String> asp, Set<String> chosen) {
		try {
			List<Set<String>> sets = variantSets(species);
			for (String c : chosen) {
				if (NOT_SKINS.contains(c)) continue;
				Set<String> best = null;
				int bestMissing = Integer.MAX_VALUE;
				for (Set<String> v : sets) {
					if (!v.contains(c)) continue;
					int missing = 0;
					for (String a : v) if (!asp.contains(a) && !NOT_SKINS.contains(a)) missing++;
					if (missing < bestMissing) { bestMissing = missing; best = v; }
				}
				if (best != null && bestMissing > 0) for (String a : best) if (!NOT_SKINS.contains(a)) asp.add(a);
				// a look that exists only as shiny (the server's "egg_machine" skins) or for one gender gets that too
				for (String x : NOT_SKINS) {
					if (asp.contains(x) || x.equals("male") && asp.contains("female") || x.equals("female") && asp.contains("male")) continue;
					boolean any = false, every = true;
					for (Set<String> v : sets) if (v.contains(c)) { any = true; if (!v.contains(x)) every = false; }
					if (any && every) asp.add(x);
				}
			}
		} catch (Throwable ignored) {}
	}

	private static Set<String> asp(Resolved r, Set<String> extra) { Set<String> a = new TreeSet<>(r.formAspects()); a.addAll(extra); return a; }

	/** Whether this skin of the Pokemon exists only as shiny (then it is always drawn shiny). */
	public static boolean shinyOnly(String speciesName, String skin) {
		if (skin == null || skin.isEmpty() || speciesName == null || !init() || variations() == null) return false;
		try {
			Optional<Resolved> r = resolve(speciesName);
			if (r.isEmpty()) return false;
			boolean any = false;
			for (Set<String> v : variantSets(r.get().species())) if (v.contains(skin)) { any = true; if (!v.contains("shiny")) return false; }
			return any;
		} catch (Throwable t) {
			return false;
		}
	}

	/** Aspects that are not looks: forms come from the species, these from gender / shininess. */
	private static final Set<String> NOT_SKINS = Set.of("shiny", "female", "male");

	/**
	 * The looks ("skins") the loaded resources have for a Pokemon in its form: every aspect of the model variants
	 * made for exactly this form, minus form, gender and shiny aspects. On Cobblemon Delta these are the server's
	 * skins (galaxy, molten, pirate ...). Empty when there is no model or no skin.
	 */
	public static List<String> skins(String speciesName) {
		if (speciesName == null || speciesName.isEmpty() || !init() || variations() == null) return List.of();
		Optional<Resolved> r = resolve(speciesName);
		if (r.isEmpty()) return List.of();
		Set<String> out = new TreeSet<>();
		for (Set<String> v : variantSets(r.get().species())) {
			Set<String> a = new HashSet<>(v);
			Set<String> forms = new HashSet<>(a);
			forms.retainAll(r.get().allFormAspects());
			if (!forms.equals(r.get().formAspects())) continue;     // variant of another form
			a.removeAll(r.get().allFormAspects());
			a.removeAll(NOT_SKINS);
			a.removeIf(x -> formLike(x, speciesName));
			out.addAll(a);
		}
		return new ArrayList<>(out);
	}

	/**
	 * The files behind every look of a Pokemon in its form: look ("" = the normal one, else the skin's aspect) ->
	 * the ids of the model and of the textures (shiny and layers too) its model variants use. For
	 * {@link dev.pox.poxbattle.data.Textures}, which tells new and changed looks from these.
	 */
	public static Map<String, Set<String>> lookFiles(String speciesName) {
		Map<String, Set<String>> out = new TreeMap<>();
		if (speciesName == null || speciesName.isEmpty() || !init() || variations() == null) return out;
		Optional<Resolved> r = resolve(speciesName);
		if (r.isEmpty()) return out;
		try {
			Object resolver = variations().get(resourceId.invoke(r.get().species()));
			if (resolver == null) return out;
			if (variantList == null) variantList = resolver.getClass().getMethod("getVariations");
			for (Object v : (List<?>) variantList.invoke(resolver)) {
				if (variantAspects == null) variantAspects = v.getClass().getMethod("getAspects");
				Set<String> a = new HashSet<>();
				for (Object x : (Set<?>) variantAspects.invoke(v)) a.add(String.valueOf(x));
				Set<String> forms = new HashSet<>(a);
				forms.retainAll(r.get().allFormAspects());
				if (!forms.equals(r.get().formAspects())) continue;     // variant of another form
				a.removeAll(r.get().allFormAspects());
				a.removeAll(NOT_SKINS);
				a.removeIf(x -> formLike(x, speciesName));
				Set<String> files = new TreeSet<>();
				Object model = v.getClass().getMethod("getModel").invoke(v);
				if (model != null) files.add("model:" + model);
				textureIds(v.getClass().getMethod("getTexture").invoke(v), files);
				Object layers = v.getClass().getMethod("getLayers").invoke(v);
				if (layers instanceof List<?> l) for (Object layer : l) {
					try { textureIds(layer.getClass().getMethod("getTexture").invoke(layer), files); } catch (Throwable ignored) {}
				}
				if (files.isEmpty()) continue;
				if (a.isEmpty()) out.computeIfAbsent("", k -> new TreeSet<>()).addAll(files);
				else for (String skin : a) out.computeIfAbsent(skin, k -> new TreeSet<>()).addAll(files);
			}
		} catch (Throwable t) {
			warnOnce(speciesName, "look files not readable: " + t);
		}
		return out;
	}

	/** The files of one look: the model (a resource of the loaded packs, or null) and its textures (the main one first, then the layers'). */
	public record Files(Identifier model, List<Identifier> textures) {}

	/**
	 * The model file and the textures a Pokemon is drawn with in its form and the given look (skin, "shiny" ...), found
	 * the way the game does: every model variant whose aspects all apply sets what it names, later ones over earlier.
	 */
	public static Files files(String speciesName, Set<String> extra) {
		List<Identifier> tex = new ArrayList<>();
		if (speciesName == null || speciesName.isEmpty() || !init() || variations() == null) return new Files(null, tex);
		Optional<Resolved> r = resolve(speciesName);
		if (r.isEmpty()) return new Files(null, tex);
		String model = null;
		Set<String> main = new LinkedHashSet<>();
		Map<String, Set<String>> layerTex = new LinkedHashMap<>();
		try {
			Set<String> aspects = new HashSet<>(r.get().formAspects());
			aspects.addAll(extra);
			complete(r.get().species(), aspects, extra);
			Object resolver = variations().get(resourceId.invoke(r.get().species()));
			if (resolver == null) return new Files(null, tex);
			if (variantList == null) variantList = resolver.getClass().getMethod("getVariations");
			for (Object v : (List<?>) variantList.invoke(resolver)) {
				if (variantAspects == null) variantAspects = v.getClass().getMethod("getAspects");
				Set<String> a = new HashSet<>();
				for (Object x : (Set<?>) variantAspects.invoke(v)) a.add(String.valueOf(x));
				if (!aspects.containsAll(a)) continue;
				Object m = v.getClass().getMethod("getModel").invoke(v);
				if (m != null) model = String.valueOf(m);
				Set<String> t = new LinkedHashSet<>();
				textureIds(v.getClass().getMethod("getTexture").invoke(v), t);
				if (!t.isEmpty()) main = t;
				Object layers = v.getClass().getMethod("getLayers").invoke(v);
				if (layers instanceof List<?> l) for (Object layer : l) {
					try {
						Set<String> lt = new LinkedHashSet<>();
						textureIds(layer.getClass().getMethod("getTexture").invoke(layer), lt);
						String name = String.valueOf(layer.getClass().getMethod("getName").invoke(layer));
						if (!lt.isEmpty()) layerTex.put(name, lt);
					} catch (Throwable ignored) {}
				}
			}
		} catch (Throwable t) {
			warnOnce(speciesName, "files not readable: " + t);
		}
		for (String s : main) { Identifier id = Identifier.tryParse(s); if (id != null) tex.add(id); }
		for (Set<String> l : layerTex.values()) for (String s : l) { Identifier id = Identifier.tryParse(s); if (id != null && !tex.contains(id)) tex.add(id); }
		return new Files(modelFile(model), tex);
	}

	private static final Map<String, Optional<Identifier>> MODEL_FILES = new HashMap<>();

	/** The resource behind a model id of the game ("cobblemon:crawdaunt.geo" -> .../bedrock/pokemon/models/.../crawdaunt.geo.json). */
	private static Identifier modelFile(String model) {
		if (model == null) return null;
		return MODEL_FILES.computeIfAbsent(model, m -> {
			String file = "/" + m.substring(m.indexOf(':') + 1) + ".json";
			try {
				for (Identifier id : net.minecraft.client.MinecraftClient.getInstance().getResourceManager()
					.findResources("bedrock/pokemon/models", i -> i.getPath().endsWith(file)).keySet()) return Optional.of(id);
			} catch (Throwable ignored) {}
			return Optional.empty();
		}).orElse(null);
	}

	/** The texture ids of a Cobblemon texture supplier (one texture, or the frames of an animated one). */
	private static void textureIds(Object supplier, Set<String> out) {
		if (supplier == null) return;
		try {
			Object one = supplier.getClass().getMethod("getTexture").invoke(supplier);
			if (one != null) out.add(String.valueOf(one));
			return;
		} catch (Throwable ignored) {}
		try {
			for (Object f : (List<?>) supplier.getClass().getMethod("getFrames").invoke(supplier)) out.add(String.valueOf(f));
		} catch (Throwable ignored) {}
	}

	/**
	 * Aspects that stand for forms (when Cobblemon's species data lacks the form, e.g. without the server's data) or
	 * held cosmetic items: Mega / Primal / Gmax and the forme names this Pokemon has in the Delta data (delta, ultra ...).
	 */
	static boolean formLike(String aspect, String speciesName) {
		String a = aspect.toLowerCase(Locale.ROOT);
		if (a.startsWith("cosmetic_item") || a.startsWith("mega") || a.equals("primal") || a.equals("gmax") || a.equals("terastal")) return true;
		Data d = Data.get();
		Data.Species me = d.speciesById.get(Data.toId(speciesName));
		if (me == null) return false;
		String base = Data.toId(me.base() == null || me.base().isEmpty() ? me.name() : me.base());
		return formeIds(d).getOrDefault(base, Set.of()).contains(Data.toId(a));
	}

	private static Map<String, Set<String>> formeIds;
	private static int formeIdsFor = -1;

	/** Base Pokemon -> the ids of its forme names and their parts (built once per loaded data). */
	private static synchronized Map<String, Set<String>> formeIds(Data d) {
		if (formeIds != null && formeIdsFor == d.species.size()) return formeIds;
		Map<String, Set<String>> m = new HashMap<>();
		for (Data.Species sp : d.species) {
			if (sp.forme() == null || sp.forme().isEmpty()) continue;
			Set<String> ids = m.computeIfAbsent(Data.toId(sp.base() == null || sp.base().isEmpty() ? sp.name() : sp.base()), k -> new HashSet<>());
			ids.add(Data.toId(sp.forme()));
			for (String part : sp.forme().split("-")) ids.add(Data.toId(part));
			if (d.isBondForm(sp.name())) {   // the game's name of this form; also under the Pokemon itself when it is a form's form
				ids.add("bond");
				String root = sp.name().split("-")[0];
				m.computeIfAbsent(Data.toId(root), k -> new HashSet<>()).add("bond");
			}
		}
		formeIds = m;
		formeIdsFor = d.species.size();
		return m;
	}

	/** "summer_community" -> "Summer (community)", "shadow2" -> "Shadow 2". */
	public static String skinName(String aspect) {
		if (aspect == null || aspect.isEmpty()) return "Normal";
		String a = aspect;
		boolean community = a.endsWith("_community");
		if (community) a = a.substring(0, a.length() - 10);
		a = a.replaceAll("(\\D)(\\d+)$", "$1 $2").replace('_', ' ').replace('-', ' ');
		a = Character.toUpperCase(a.charAt(0)) + a.substring(1);
		return a + (community ? " (community)" : "");
	}

	/** The set's look as aspects: its skin (or "radiant") and "shiny". */
	public static Set<String> look(dev.pox.poxbattle.data.TeamSet set) {
		Set<String> extra = new HashSet<>();
		if (!set.skin.isEmpty()) extra.add(set.skin);
		if (set.shiny && !"radiant".equals(set.skin)) extra.add("shiny");   // Shiny or Radiant, never both
		return extra;
	}

	public static boolean hasModel(String speciesName) {
		return speciesName != null && !speciesName.isEmpty() && init() && resolve(speciesName).isPresent();
	}

	/**
	 * Draws a model in Cobblemon's profile frame anchored at (x, footY): the model's middle ends up about size px
	 * below that point and an average Pokemon is about 1.3 x size tall.
	 * yaw in degrees: 35 = facing the viewer, turned a little to the left (the opponent), 215 = seen from behind.
	 * Returns false when there is no model (the caller then shows nothing).
	 */
	public static boolean draw(DrawContext g, String side, String speciesName, int x, int footY, float size, float yaw) {
		return draw(g, side, speciesName, Set.of(), x, footY, size, yaw);
	}

	/** As above with extra aspects (a skin, "shiny"). */
	public static boolean draw(DrawContext g, String side, String speciesName, Set<String> extra, int x, int footY, float size, float yaw) {
		return draw(g, side, speciesName, extra, x, footY, size, yaw, 13);
	}

	/** As above, also tilted (pitch in degrees, 13 = Cobblemon's usual slightly-from-above view). */
	public static boolean draw(DrawContext g, String side, String speciesName, Set<String> extra, int x, int footY, float size, float yaw, float pitch) {
		if (speciesName == null || speciesName.isEmpty() || !init()) return false;
		// the exact look first; if the resources have nothing for it: without the form's aspects, then the base Pokemon
		if (drawOnce(g, side, speciesName, extra, false, x, footY, size, yaw, pitch)) return true;
		if (drawOnce(g, side, speciesName, extra, true, x, footY, size, yaw, pitch)) return true;
		Data.Species sp = Data.get().speciesById.get(Data.toId(speciesName));
		String base = sp == null || sp.base() == null || sp.base().isEmpty() ? null : sp.base();
		if (base != null && !Data.toId(base).equals(Data.toId(speciesName))) {
			if (drawOnce(g, side, base, extra, false, x, footY, size, yaw, pitch)) return true;
			if (!extra.isEmpty() && drawOnce(g, side, base, Set.of(), false, x, footY, size, yaw, pitch)) return true;
		}
		return false;
	}

	private static boolean drawOnce(DrawContext g, String side, String speciesName, Set<String> extra, boolean noForm, int x, int footY, float size, float yaw, float pitch) {
		Optional<Object> r = renderableOf(speciesName, extra, noForm);
		if (r.isEmpty()) return false;
		String key = side + ":" + speciesName + "|" + new TreeSet<>(extra) + (noForm ? "|noform" : "");
		Object state = STATES.computeIfAbsent(key, k -> {
			try { return floating.newInstance(); } catch (Throwable t) { return null; }
		});
		if (state == null) return false;
		MatrixStack m = g.getMatrices();
		m.push();
		MatrixStack.Entry mine = m.peek();
		try {
			m.translate(x, footY, 100);
			if (Boolean.getBoolean("poxbattle.benchModels")) g.fill(-2, -2, 2, 2, 0xFFFF00FF);
			float k = size / 20f;
			// the same scale in depth (squeezing it let close layers flicker in stripes); parts lying far back are not
			// hidden any more because the depth is cleared before each model
			m.scale(k, k, k);
			Quaternionf rot = new Quaternionf().rotationXYZ((float) Math.toRadians(pitch), (float) Math.toRadians(yaw), 0);
			// the background drawn before (the dark box) is in the depth buffer: parts of the model lying further back
			// were hidden behind it (Mewtwo's tail, the back half of Striding Sun). The depth is cleared first (only
			// inside the scissor box when one is set), so only the model itself decides what is in front.
			g.draw();
			com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
			// standing still: no time passes for the state. Live: the ticks since this state was last drawn (at most
			// three, so a model that was off screen does not jump through seconds of animation).
			float pt = 0f;
			if (animated()) {
				long now = System.nanoTime();
				Long last = LAST_DRAW.put(state, now);
				pt = last == null ? 0f : Math.min(3f, (now - last) / 50_000_000f);
				LIVE_STATE.put(side, state);
			}
			String forced = FORCED_POSE.get(side);
			List<Object[]> swapped = forced == null ? List.of() : forcePose(state, forced);
			try {
				draw.invoke(null, r.get(), m, rot, POSE_FOR.getOrDefault(side, poseProfile), state, pt, 20f, transformProfile, true, 1f, 1f, 1f, 1f, 0f, 0f, 15);
			} finally {
				unforce(swapped);
			}
			return true;
		} catch (Throwable t) {
			Throwable c = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
			String rk = speciesName + "|" + new TreeSet<>(extra) + (noForm ? "|noform" : "");
			RENDERABLE.put(rk, Optional.empty());
			RETRY_AT.put("c:" + rk, System.currentTimeMillis() + 60_000);
			warnOnce(speciesName + (noForm ? " (without form)" : ""), "drawing failed: " + c);
			// Cobblemon may stop half way with its own matrix steps still pushed: take them off again
			for (int i = 0; i < 32 && m.peek() != mine && !m.isEmpty(); i++) m.pop();
			return false;
		} finally {
			m.pop();
		}
	}

	// ------------------------------------------------------------------ uniform portraits
	/**
	 * Portrait framing per "species|aspects|yaw", measured once: the model is drawn into an own framebuffer and its
	 * opaque pixels are read back. Frame = {centre x, centre y, side} of the square that shows the upper part of the
	 * model (the head for nearly every Pokemon), relative to the anchor and in units of the drawing size. So all heads
	 * sit the same, whatever Cobblemon's per-model portrait settings say. null value = could not be measured.
	 */
	private static final Map<String, Optional<float[]>> FRAMES = new HashMap<>();
	private static final Map<String, Object[]> PENDING = new LinkedHashMap<>();
	private static final int FB = 256;
	private static final float MS = 64;    // drawing size while measuring
	private static net.minecraft.client.gl.SimpleFramebuffer fb;

	/** Measures the portraits asked for since the last frame. Called before a screen draws anything (no scissor active). */
	public static void measurePending() {
		if (PENDING.isEmpty() || !init()) return;
		List<Map.Entry<String, Object[]>> todo = new ArrayList<>(PENDING.entrySet());
		PENDING.clear();
		int n = 0;
		for (Map.Entry<String, Object[]> e : todo) {
			if (n++ >= 12) { PENDING.put(e.getKey(), e.getValue()); continue; }   // spread a long list over frames
			Object[] v = e.getValue();
			pose("measure", v.length > 4 ? (String) v[4] : "");
			try {
				FRAMES.put(e.getKey(), Optional.ofNullable(measure((String) v[0], (Set<String>) v[1], (Float) v[2], v.length > 3 ? (Float) v[3] : 13f)));
			} finally {
				pose("measure", "");
			}
		}
	}

	/** Models measured smaller because they stuck out of the measuring picture (test bench). */
	public static final Set<String> SHRUNK = new LinkedHashSet<>();

	/**
	 * Measures at MS; a model that touches the edge of the picture (big Pokemon: Wailord, Eternatus, long Delta
	 * Pokemon ...) was cut off there, so its box came out too small and it was drawn too big (cut off in the Pokedex
	 * and the big view). It is measured again at half the size until it fits; the numbers are relative to the size.
	 */
	private static float[] measure(String species, Set<String> extra, float yaw, float pitch) {
		float ms = MS;
		for (int k = 0; k < 4; k++) {
			float[] r = measureAt(species, extra, yaw, pitch, ms);
			if (r == null || r.length < 8 || r[7] == 0) return r == null ? null : Arrays.copyOf(r, 7);
			ms /= 2;
			SHRUNK.add(species + " " + yaw + "/" + pitch + " -> " + ms);
		}
		float[] r = measureAt(species, extra, yaw, pitch, ms);
		return r == null ? null : Arrays.copyOf(r, 7);
	}

	@SuppressWarnings("unchecked")
	private static float[] measureAt(String species, Set<String> extra, float yaw, float pitch, float MS) {
		net.minecraft.client.MinecraftClient mc = net.minecraft.client.MinecraftClient.getInstance();
		try {
			if (fb == null) {
				fb = new net.minecraft.client.gl.SimpleFramebuffer(FB, FB, true, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
				fb.setClearColor(0, 0, 0, 0);
			}
			com.mojang.blaze3d.systems.RenderSystem.disableScissor();
			fb.clear(net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
			fb.beginWrite(true);
			com.mojang.blaze3d.systems.RenderSystem.backupProjectionMatrix();
			com.mojang.blaze3d.systems.RenderSystem.setProjectionMatrix(new org.joml.Matrix4f().setOrtho(0, FB, FB, 0, 1000, 21000),
				com.mojang.blaze3d.systems.VertexSorter.BY_Z);
			DrawContext g = new DrawContext(mc, mc.getBufferBuilders().getEntityVertexConsumers());
			float ax = FB / 2f, ay = FB / 2f - MS;
			boolean drawn = draw(g, "measure", species, extra, (int) ax, (int) ay, MS, yaw, pitch);
			g.draw();
			java.nio.ByteBuffer px = org.lwjgl.BufferUtils.createByteBuffer(FB * FB * 4);
			org.lwjgl.opengl.GL11.glReadPixels(0, 0, FB, FB, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, px);
			com.mojang.blaze3d.systems.RenderSystem.restoreProjectionMatrix();
			mc.getFramebuffer().beginWrite(true);
			if (!drawn) return null;
			// opaque pixels (GL rows go bottom to top)
			int minX = FB, maxX = -1, minY = FB, maxY = -1;
			boolean[] solid = new boolean[FB * FB];
			for (int y = 0; y < FB; y++) for (int x = 0; x < FB; x++) {
				int a = px.get(((FB - 1 - y) * FB + x) * 4 + 3) & 0xFF;
				if (a > 8) { solid[y * FB + x] = true; minX = Math.min(minX, x); maxX = Math.max(maxX, x); minY = Math.min(minY, y); maxY = Math.max(maxY, y); }
			}
			if (maxX < 0) return null;
			int bw = maxX - minX + 1, bh = maxY - minY + 1;
			// the upper part: a square of 72 % of the smaller side, from the top, centred on what is in that band
			float side = Math.max(6, Math.min(bw, bh) * 0.72f);
			int bandEnd = Math.min(FB, minY + Math.round(side));
			long sum = 0; int cnt = 0;
			for (int y = minY; y < bandEnd; y++) for (int x = minX; x <= maxX; x++) if (solid[y * FB + x]) { sum += x; cnt++; }
			float cx = cnt == 0 ? (minX + maxX) / 2f : sum / (float) cnt;
			float cy = minY + side / 2f - side * 0.04f;   // a little air above the head
			boolean edge = minX <= 0 || minY <= 0 || maxX >= FB - 1 || maxY >= FB - 1;
			return new float[]{(cx - ax) / MS, (cy - ay) / MS, side / MS,
				(minX - ax) / MS, (minY - ay) / MS, (maxX + 1 - ax) / MS, (maxY + 1 - ay) / MS, edge ? 1 : 0};
		} catch (Throwable t) {
			try { com.mojang.blaze3d.systems.RenderSystem.restoreProjectionMatrix(); } catch (Throwable ignored) {}
			mc.getFramebuffer().beginWrite(true);
			PoxBattle.LOG.debug("PoxBattle: portrait of {} not measured ({})", species, t.toString());
			return null;
		}
	}

	/** The six directions a turnable model is measured from once: {yaw, pitch}. */
	private static final float[][] TURN_VIEWS = {{0, 0}, {90, 0}, {180, 0}, {0, 90}, {0, -90}, {90, 90}};

	/**
	 * Turnable view without any jumping. The model is measured once from six directions; from those the middle of its
	 * 3D box is known, and where that point lands for any turn follows exactly (a fixed point under rotation moves on
	 * a circle: x = ox + A cos(yaw) + B sin(yaw), y = oy + C cos(pitch) + D sin(yaw) sin(pitch) + E cos(yaw) sin(pitch)).
	 * The model is placed so that point is the middle of the box, so it turns in place; the size comes from the 3D
	 * diagonal, so it fits in every direction. Nothing is drawn until the measurements are there (the next frame).
	 * Returns false only when there is no model.
	 */
	public static boolean drawTurnable(DrawContext g, String key, String speciesName, Set<String> extra, int x, int y, int w, int h,
			float fill, float yaw, float pitch, float zoom) {
		if (speciesName == null || speciesName.isEmpty() || !init()) return false;
		float[][] f = new float[TURN_VIEWS.length][];
		boolean missing = false;
		// another pose (walking, sleeping ...) sits elsewhere: measured on its own
		String posed = POSE_NAME.getOrDefault(key, "");
		for (int i = 0; i < TURN_VIEWS.length; i++) {
			String fk = speciesName + "|" + new TreeSet<>(extra) + "|" + TURN_VIEWS[i][0] + "|p" + TURN_VIEWS[i][1] + (posed.isEmpty() ? "" : "|" + posed);
			Optional<float[]> o = FRAMES.get(fk);
			if (o == null) { PENDING.putIfAbsent(fk, new Object[]{speciesName, extra, TURN_VIEWS[i][0], TURN_VIEWS[i][1], posed}); missing = true; continue; }
			if (o.isEmpty() || o.get().length < 7) return false;
			f[i] = o.get();
		}
		if (missing) return true;
		float[] cxs = new float[6], cys = new float[6];
		for (int i = 0; i < 6; i++) { cxs[i] = (f[i][3] + f[i][5]) / 2f; cys[i] = (f[i][4] + f[i][6]) / 2f; }
		float ox = (cxs[0] + cxs[2]) / 2f, A = (cxs[0] - cxs[2]) / 2f, B = cxs[1] - ox;
		float oy = (cys[3] + cys[4]) / 2f, E = (cys[3] - cys[4]) / 2f, C = cys[0] - oy, D = cys[5] - oy;
		float ex = f[0][5] - f[0][3], ey = f[0][6] - f[0][4], ez = f[1][5] - f[1][3];
		float size = Math.min(w, h) * fill / (float) Math.max(0.05, Math.sqrt(ex * ex + ey * ey + ez * ez)) * zoom;
		double t = Math.toRadians(yaw), p = Math.toRadians(pitch);
		float mx = (float) (ox + A * Math.cos(t) + B * Math.sin(t));
		float my = (float) (oy + C * Math.cos(p) + D * Math.sin(t) * Math.sin(p) + E * Math.cos(t) * Math.sin(p));
		return draw(g, key, speciesName, extra, Math.round(x + w / 2f - mx * size), Math.round(y + h / 2f - my * size), size, yaw, pitch);
	}

	/**
	 * For the turnable big view: {size, anchor dx, anchor dy} so that the model, turned to (yaw, pitch), sits in the
	 * middle of a w x h box and fits it in every direction (size from the diagonal of the front view). The centre is
	 * measured per 15 degree step; null while the front view is still being measured.
	 */
	public static float[] fitTurned(String speciesName, Set<String> extra, int w, int h, float fill, float yaw, float pitch) {
		if (speciesName == null || speciesName.isEmpty() || !init()) return null;
		String front = speciesName + "|" + new TreeSet<>(extra) + "|" + 35f;
		Optional<float[]> f = FRAMES.get(front);
		if (f == null) { PENDING.putIfAbsent(front, new Object[]{speciesName, extra, 35f}); return null; }
		if (f.isEmpty() || f.get().length < 7) return null;
		float[] fr = f.get();
		float bw = fr[5] - fr[3], bh = fr[6] - fr[4];
		float size = Math.min(w, h) * fill / (float) Math.max(0.05, Math.sqrt(bw * bw + bh * bh));
		float qy = Math.round(((yaw % 360) + 360) % 360 / 15f) * 15f, qp = Math.round(pitch / 15f) * 15f;
		String key = speciesName + "|" + new TreeSet<>(extra) + "|" + qy + "|p" + qp;
		Optional<float[]> t = FRAMES.get(key);
		if (t == null) PENDING.putIfAbsent(key, new Object[]{speciesName, extra, qy, qp});
		float[] use = t != null && t.isPresent() && t.get().length >= 7 ? t.get() : fr;
		return new float[]{size, -(use[3] + use[5]) / 2f * size, -(use[4] + use[6]) / 2f * size};
	}

	/**
	 * {size, anchor dx, anchor dy} that fit the model (front view) into a w x h box centred at (0, 0), or null while it
	 * is being measured. The big view uses it and then turns the model as the player wants.
	 */
	public static float[] fit(String speciesName, Set<String> extra, int w, int h, float fill) {
		if (speciesName == null || speciesName.isEmpty() || !init()) return null;
		String fk = speciesName + "|" + new TreeSet<>(extra) + "|" + 35f;
		Optional<float[]> f = FRAMES.get(fk);
		if (f == null) { PENDING.putIfAbsent(fk, new Object[]{speciesName, extra, 35f}); return null; }
		if (f.isEmpty() || f.get().length < 7) return null;
		float[] fr = f.get();
		float bw = Math.max(0.05f, fr[5] - fr[3]), bh = Math.max(0.05f, fr[6] - fr[4]);
		float size = Math.min(w * fill / bw, h * fill / bh);
		return new float[]{size, -(fr[3] + fr[5]) / 2f * size, -(fr[4] + fr[6]) / 2f * size};
	}

	/**
	 * The whole model fitted into the box (x, y, w, h): as big as fits (fill = share of the box), centred. Uses the
	 * same measurement as the heads; until it is measured the model is drawn at a guessed size.
	 */
	public static boolean drawFit(DrawContext g, String key, String speciesName, Set<String> extra, int x, int y, int w, int h, float fill, float yaw) {
		if (speciesName == null || speciesName.isEmpty() || !init()) return false;
		String fk = speciesName + "|" + new TreeSet<>(extra) + "|" + yaw;
		Optional<float[]> f = FRAMES.get(fk);
		if (f == null) PENDING.putIfAbsent(fk, new Object[]{speciesName, extra, yaw});
		if (f == null) return true;   // measured before the next frame: nothing now rather than a jump
		if (f.isEmpty() || f.get().length < 7) {
			float size = Math.min(h * 0.38f, w * 0.30f) * fill;
			return draw(g, key, speciesName, extra, x + w / 2, y + (int) (h * 0.5f - size), size, yaw);
		}
		float[] fr = f.get();
		float bw = Math.max(0.05f, fr[5] - fr[3]), bh = Math.max(0.05f, fr[6] - fr[4]);
		float size = Math.min(w * fill / bw, h * fill / bh);
		float cx = (fr[3] + fr[5]) / 2f, cy = (fr[4] + fr[6]) / 2f;
		return draw(g, key, speciesName, extra, Math.round(x + w / 2f - cx * size), Math.round(y + h / 2f - cy * size), size, yaw);
	}

	/**
	 * Head of a Pokemon in a box at (x, y) of size x size px, standing still, framed the same way for every Pokemon
	 * (see FRAMES). reversed = looking to the other side (the opponent's). The first time a Pokemon is shown it is
	 * measured before the next frame; until then (or if measuring fails) Cobblemon's own party portrait is drawn.
	 */
	public static boolean portrait(DrawContext g, String key, String speciesName, Set<String> extra, int x, int y, int size, boolean reversed) {
		if (speciesName == null || speciesName.isEmpty() || !init()) return false;
		if (resolve(speciesName).isEmpty()) {
			// a form without its own model: the head of the base Pokemon
			Data.Species sp = Data.get().speciesById.get(Data.toId(speciesName));
			if (sp == null || sp.base() == null || sp.base().isEmpty() || Data.toId(sp.base()).equals(Data.toId(speciesName)) || resolve(sp.base()).isEmpty()) return false;
			speciesName = sp.base();
		}
		float yaw = reversed ? -35 : 35;
		String fk = speciesName + "|" + new TreeSet<>(extra) + "|" + yaw;
		Optional<float[]> f = FRAMES.get(fk);
		if (f == null) { PENDING.putIfAbsent(fk, new Object[]{speciesName, extra, yaw}); return true; }
		if (f.isEmpty()) return cobblemonPortrait(g, key, speciesName, extra, x, y, size, reversed);
		float[] fr = f.get();
		float drawSize = size / fr[2];
		int ax = Math.round(x + size / 2f - fr[0] * drawSize), ay = Math.round(y + size / 2f - fr[1] * drawSize);
		g.enableScissor(x, y, x + size, y + size);
		boolean ok = draw(g, "portrait:" + key, speciesName, extra, ax, ay, drawSize, yaw);
		g.draw();
		g.disableScissor();
		com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
		return ok;
	}

	/**
	 * Head of a Pokemon (Cobblemon's party portrait) in a box at (x, y) of size x size px, standing still.
	 * reversed = looking to the other side (the opponent's). Returns false when there is no model.
	 */
	private static boolean cobblemonPortrait(DrawContext g, String key, String speciesName, Set<String> extra, int x, int y, int size, boolean reversed) {
		if (speciesName == null || speciesName.isEmpty() || !init() || portrait == null || setAspects == null) return false;
		Optional<Resolved> r = resolve(speciesName);
		if (r.isEmpty()) return false;
		Set<String> asp = new HashSet<>(r.get().formAspects());
		asp.addAll(extra);
		Object state = STATES.computeIfAbsent("portrait:" + key + ":" + speciesName + "|" + new TreeSet<>(asp), k -> {
			try { return floating.newInstance(); } catch (Throwable t) { return null; }
		});
		if (state == null) return false;
		MatrixStack m = g.getMatrices();
		g.enableScissor(x, y, x + size, y + size);
		m.push();
		try {
			setAspects.invoke(state, asp);
			// Cobblemon's party portrait: a 21 px circle, drawn from (x + 9.5, y - 12) at scale 1
			float k = size / 21f;
			m.translate(x + size / 2f, y, 100);
			m.scale(k, k, k);
			m.translate(-1, -12, 0);
			portrait.invoke(null, resourceId.invoke(r.get().species()), m, 13f, 1f, reversed, state, 0f);
			return true;
		} catch (Throwable t) {
			return false;
		} finally {
			m.pop();
			g.draw();
			g.disableScissor();
			com.mojang.blaze3d.systems.RenderSystem.clear(org.lwjgl.opengl.GL11.GL_DEPTH_BUFFER_BIT, net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC);
		}
	}

	/** Why the last attempt to draw a Pokemon failed (for the test bench): species name -> reason. */
	public static final Map<String, String> FAILURES = new LinkedHashMap<>();

	/** Test bench: how a species resolves ("species=... form aspects=..." or why not). */
	public static String diagnose(String speciesName) {
		if (!init()) return "models not available";
		try {
			Data.Species sp = Data.get().speciesById.get(Data.toId(speciesName));
			String base = sp == null ? speciesName : sp.base() == null || sp.base().isEmpty() ? sp.name() : sp.base();
			Object species = byName.invoke(null, Data.toId(base));
			if (species == null) return "no Cobblemon species '" + Data.toId(base) + "' (dex " + (sp == null ? "?" : sp.num()) + ")";
			Object rid = resourceId.invoke(species);
			if (variations != null && !variations.containsKey(rid)) return "no model resolver for " + rid;
			Optional<Resolved> r = resolve(speciesName);
			List<String> forms = new ArrayList<>();
			for (Object f : (List<?>) this_forms(species)) forms.add(formOnlyId.invoke(f) + "=" + aspects.invoke(f));
			return "ok species " + rid + " form aspects " + (r.isPresent() ? r.get().formAspects() : "-") + " cobblemon forms " + forms
				+ " variant aspects " + variantAspects(species);
		} catch (Throwable t) {
			return "error " + t;
		}
	}

	private static Object this_forms(Object species) throws Exception { return forms.invoke(species); }

	/**
	 * Test bench: every Pokemon of the battle data whose look is not its own. One line each:
	 * "SAME name (as base)" = drawn exactly like its base Pokemon, "NONE name" = no model at all,
	 * followed by the aspects the game's looks of that Pokemon use, so a missing match can be seen.
	 */
	public static String benchLooks() {
		if (!init() || variations() == null) return "models not available";
		StringBuilder b = new StringBuilder();
		int n = 0;
		for (Data.Species sp : new TreeMap<>(Data.get().speciesById).values()) {
			String base = sp.base() == null || sp.base().isEmpty() ? sp.name() : sp.base();
			String line = "FORM\t" + sp.name() + "\t" + base + "\t" + sp.num();
			try {
				Optional<Resolved> r = resolve(sp.name());
				if (r.isEmpty()) line += "\t-\tno species";
				else {
					Set<String> asp = new HashSet<>(r.get().formAspects());
					complete(r.get().species(), asp, Set.of());
					line += "\t" + resourceId.invoke(r.get().species()) + "\t" + String.join(",", new TreeSet<>(asp));
				}
			} catch (Throwable t) { line += "\t-\terror " + t; }
			b.append('\n').append(line);
			n++;
		}
		return n + " Pokemon" + b;
	}


	/** Forget the pose states (new battle). */
	public static void reset() { STATES.clear(); LAST_DRAW.clear(); LIVE_STATE.clear(); }
}
