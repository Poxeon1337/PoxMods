package dev.pox.poxbattle.data;

import java.util.*;
import java.util.concurrent.CompletableFuture;

/** Builds teams and sets from the Delta ranked usage (most common moves, item, ability and spread). */
public final class TeamGen {
	private TeamGen() {}

	/** The most common set of a Pokemon, or null when its usage is not loaded. variant 0 = most common choices. */
	public static TeamSet set(String species, int variant, Rules rules, Data d) {
		Ranked.Usage u = d.ranked.of(species);
		Data.Species sp = d.speciesById.get(Data.toId(species));
		if (sp == null) return null;
		TeamSet s = new TeamSet();
		s.species = sp.name();
		if (u == null) {
			// no Delta ranked usage: Smogon's first set (normal Pokemon), else PoxBattle's own build (Delta Pokemon)
			TeamSet k = d.ranked.usageOf(sp.name()) > 0 ? null : known(sp, null, rules, d);
			return k != null ? k : withDefaults(s, sp);
		}
		List<Ranked.Share> moves = new ArrayList<>(u.moves);
		// ranked usage can be older than the game: a move the Pokemon can no longer learn is left out, the next most used one moves up
		moves.removeIf(m -> rules.bannedMoves.contains(Data.toId(m.name())) || !d.moveById.containsKey(Data.toId(m.name())) || !d.canLearn(sp.name(), m.name()));
		for (int i = 0; i < moves.size() && s.moves.size() < 4; i++) {
			if (variant > 0 && i == 3 - (variant % 2) && moves.size() > 4 + variant) { s.moves.add(moves.get(4 + variant - 1).name()); continue; }
			s.moves.add(moves.get(i).name());
		}
		// items that do nothing in battle (evolution items such as "Upgrade", which the ranked page lists for some
		// Pokemon - probably another item shown under that name) are left out
		Set<String> battleItems = new HashSet<>();
		for (Data.Named it : d.items) if (!it.desc().startsWith("Evolves")) battleItems.add(it.id());
		s.item = pick(u.items, variant, battleItems);
		// Loaded Dice is for moves that hit several times: without one left in the set, the next most used item
		if (Data.toId(s.item).equals("loadeddice") && s.moves.stream().noneMatch(m -> {
			Data.Move mv = d.moveById.get(Data.toId(m));
			return mv != null && mv.desc().matches("(?i).*hits (2-5|\\d+|two|twice|three)\\b.*");
		})) {
			battleItems.remove("loadeddice");
			s.item = pick(u.items, variant, battleItems);
			if (Data.toId(s.item).equals("loadeddice")) s.item = "";
		}
		s.ability = pick(u.abilities, 0, d.abilityById.keySet());
		if (rules.bannedAbilities.contains(Data.toId(s.ability))) s.ability = "";
		if (s.ability.isEmpty()) s.ability = sp.abilities().getOrDefault("0", "");
		// the ranked pages write abilities run together ("Waterabsorb"): the data's own name
		Data.Named an = d.abilityById.get(Data.toId(s.ability));
		if (an != null) s.ability = an.name();
		if (!u.spreads.isEmpty()) {
			Ranked.Spread sp0 = u.spreads.get(Math.min(variant, u.spreads.size() - 1));
			s.nature = sp0.nature();
			System.arraycopy(sp0.evs(), 0, s.evs, 0, 6);
		}
		if (s.moves.isEmpty()) return withDefaults(s, sp);
		return s;
	}

	/** Moves ranked players still show for this Pokemon (2 % of its sets or more) that it can no longer learn. */
	public static List<String> lostMoves(String species, Data d) {
		Ranked.Usage u = d.ranked.peek(species);
		List<String> out = new ArrayList<>();
		if (u != null) for (Ranked.Share m : u.moves)
			if (m.pct() >= 2 && d.moveById.containsKey(Data.toId(m.name())) && !d.canLearn(species, m.name())) out.add(d.moveById.get(Data.toId(m.name())).name());
		return out;
	}

	private static String pick(List<Ranked.Share> list, int variant, Set<String> known) {
		List<Ranked.Share> ok = list.stream().filter(x -> known.contains(Data.toId(x.name()))).toList();
		if (ok.isEmpty()) return list.isEmpty() ? "" : list.get(0).name();
		return ok.get(Math.min(variant, ok.size() - 1)).name();
	}

	private static TeamSet withDefaults(TeamSet s, Data.Species sp) {
		s.ability = sp.abilities().getOrDefault("0", "");
		boolean special = sp.stats().getOrDefault("spa", 0) > sp.stats().getOrDefault("atk", 0);
		s.nature = special ? "Modest" : "Adamant";
		s.evs[special ? 3 : 1] = 252;
		s.evs[5] = 252;
		s.evs[0] = 4;
		return s;
	}

	/**
	 * A team of 6 from the ranked usage: a start Pokemon from the top n, then partners that often play with the team.
	 * Respects the rules (bans, one per Pokemon). Pokemon whose usage page is not loaded yet are skipped when
	 * needUsage is set, so the result can have fewer than 6 while the pages are still loading.
	 */
	public static List<TeamSet> team(long seed, int topN, Rules rules, Data d, boolean needUsage) {
		Random rnd = new Random(seed);
		List<Ranked.Share> idx = d.ranked.index;
		List<String> pool = new ArrayList<>();
		for (int i = 0; i < Math.min(topN, idx.size()); i++) {
			Data.Species sp = d.speciesById.get(Data.toId(idx.get(i).name()));
			if (sp != null && !(rules.tierBans && d.tiers.banned(sp))) pool.add(sp.name());
		}
		if (pool.isEmpty()) return new ArrayList<>();
		List<TeamSet> team = new ArrayList<>();
		Set<String> bases = new HashSet<>();
		int guard = 0;
		while (team.isEmpty() && guard++ < 40) addTo(team, bases, pool.get(rnd.nextInt(Math.min(pool.size(), Math.max(6, topN / 3)))), rnd, rules, d, needUsage);
		guard = 0;
		while (!team.isEmpty() && team.size() < 6 && guard++ < 300) {
			String next = null;
			Ranked.Usage u = d.ranked.of(team.get(rnd.nextInt(team.size())).species);
			if (u != null && !u.teammates.isEmpty() && rnd.nextDouble() < 0.6) {
				Ranked.Share mate = u.teammates.get(rnd.nextInt(Math.min(12, u.teammates.size())));
				if (pool.stream().anyMatch(p -> Data.toId(p).equals(Data.toId(mate.name())))) next = mate.name();
			}
			if (next == null) next = pool.get(rnd.nextInt(pool.size()));
			addTo(team, bases, next, rnd, rules, d, needUsage);
		}
		return team;
	}

	private static void addTo(List<TeamSet> team, Set<String> bases, String species, Random rnd, Rules rules, Data d, boolean needUsage) {
		Data.Species sp = d.speciesById.get(Data.toId(species));
		if (sp == null || bases.contains(Data.toId(sp.base()))) return;
		if (needUsage && d.ranked.of(sp.name()) == null) return;
		TeamSet s = set(sp.name(), rnd.nextInt(3) == 0 ? 1 : 0, rules, d);
		if (s == null) return;
		bases.add(Data.toId(sp.base()));
		team.add(s);
	}

	/** How strong the Pokemon of a team without ranked usage are (base stat total) per difficulty. */
	private static int[] bstRange(Trainers.Level lv) {
		if (lv == null) return new int[]{470, 720};
		return switch (lv) {
			case EASY -> new int[]{380, 500};
			case MEDIUM -> new int[]{450, 560};
			case HARD -> new int[]{500, 620};
			case EXPERT, MASTER -> new int[]{530, 720};
		};
	}

	/**
	 * Builds a team. With ranked usage (not for the Delta-forms opponent) it comes from the usage; without it (site
	 * down, offline without a saved copy) from all Pokemon of a strength that fits the difficulty, with moves from
	 * their learnsets, a fitting item, nature and spread. The same seed gives the same team.
	 * Completes with null while the ranked pages are still loading and patient is set (ask again a bit later).
	 */
	public static CompletableFuture<List<TeamSet>> build(long seed, Trainers.Kind kind, int topN, Trainers.Level lv, Rules rules, Data d, boolean patient) {
		if (!d.loaded()) return CompletableFuture.completedFuture(null);
		boolean useRanked = kind != Trainers.Kind.DELTA && !d.ranked.index.isEmpty();
		List<TeamSet> start = new ArrayList<>();
		if (useRanked) {
			d.ranked.prefetch(Math.max(60, topN));
			start = team(seed, topN, rules, d, true);
			if (start.size() >= 6) return CompletableFuture.completedFuture(start);
			if (patient) return CompletableFuture.completedFuture(null);
		}
		final List<TeamSet> have = start;
		Random rnd = new Random(seed ^ 0x5DEECE66DL);
		int[] range = bstRange(lv);
		List<Data.Species> pool = new ArrayList<>();
		for (Data.Species sp : d.species) {
			String f = sp.forme() == null ? "" : sp.forme();
			if (sp.battleOnly() != null || sp.req() != null || f.contains("Mega") || f.contains("Gmax") || f.contains("Primal") || f.contains("Totem")) continue;
			if (rules.tierBans && d.tiers.banned(sp)) continue;
			int bst = sp.stats().values().stream().mapToInt(Integer::intValue).sum();
			if (kind == Trainers.Kind.DELTA) {
				if (!isSpecialForm(sp) || bst < Math.min(range[0], 420)) continue;
			} else if (bst < range[0] || bst > range[1]) continue;
			pool.add(sp);
		}
		pool.sort(Comparator.comparing(Data.Species::id));   // same order every time, so the seed decides alone
		return dev.pox.poxbattle.engine.Engine.get().onWorker(e -> {
			List<TeamSet> out = new ArrayList<>(have);
			Set<String> bases = new HashSet<>();
			for (TeamSet s : out) { Data.Species sp = d.speciesById.get(Data.toId(s.species)); if (sp != null) bases.add(Data.toId(sp.base())); }
			List<Data.Species> left = new ArrayList<>(pool);
			while (out.size() < 6 && !left.isEmpty()) {
				Data.Species sp = left.remove(rnd.nextInt(left.size()));
				if (bases.contains(Data.toId(sp.base()))) continue;
				List<String> learn = new ArrayList<>();
				try {
					com.google.gson.JsonParser.parseString(e.now("learnset", sp.id())).getAsJsonArray().forEach(x -> learn.add(x.getAsString()));
				} catch (Exception ignored) {}
				TeamSet s = d.ranked.of(sp.name()) != null ? set(sp.name(), rnd.nextInt(3) == 0 ? 1 : 0, rules, d) : null;
				if (s == null || s.moves.isEmpty()) s = known(sp, rnd, rules, d);
				if (s == null || s.moves.isEmpty()) s = offlineSet(sp, learn, rnd, rules, d);
				if (s == null) continue;
				bases.add(Data.toId(sp.base()));
				out.add(s);
			}
			return out;
		});
	}

	/**
	 * A set for a Pokemon without Delta ranked usage: one of Smogon's sets (normal Pokemon; rnd null = the first),
	 * else PoxBattle's own build (Delta's own Pokemon, {@link OwnSets}), else null.
	 */
	public static TeamSet known(Data.Species sp, Random rnd, Rules rules, Data d) {
		TeamSet s = smogonSet(sp, rnd, rules, d);
		return s != null ? s : OwnSets.usable(sp, rules, d);
	}

	/** One of the Smogon sets of a Pokemon that the rules allow (from its first formats), or null. */
	static TeamSet smogonSet(Data.Species sp, Random rnd, Rules rules, Data d) {
		List<Smogon.Entry> all = d.smogon.of(sp.name());
		List<Smogon.Entry> ok = new ArrayList<>();
		for (Smogon.Entry e : all) {
			if (!rules.brokenBy(e.set(), d).isEmpty()) continue;
			if (!e.set().item.isEmpty() && !d.itemById.containsKey(Data.toId(e.set().item))) continue;
			boolean movesKnown = true;
			for (String m : e.set().moves) if (!d.moveById.containsKey(Data.toId(m)) || !d.canLearn(sp.name(), m)) movesKnown = false;
			if (movesKnown) ok.add(e);
			if (ok.size() >= 4) break;
		}
		if (ok.isEmpty()) return null;
		TeamSet t = ok.get(rnd == null ? 0 : rnd.nextInt(ok.size())).set().copy();
		t.species = sp.name();
		return t;
	}

	private static final List<String> SUPPORT = List.of("swordsdance", "nastyplot", "dragondance", "calmmind", "bulkup",
		"quiverdance", "recover", "roost", "slackoff", "softboiled", "willowisp", "thunderwave", "toxic", "stealthrock",
		"spikes", "protect", "substitute", "leechseed", "irondefense", "agility", "trickroom", "taunt");

	/** A sensible set without usage data: strong moves of different types, maybe one support move, item and spread. */
	static TeamSet offlineSet(Data.Species sp, Collection<String> learnable, Random rnd, Rules rules, Data d) {
		List<String> learn = new ArrayList<>();
		for (String m : learnable) if (!rules.bannedMoves.contains(m)) learn.add(m);
		List<String> attacks = movesByPower(sp, learn, d, rnd);
		if (attacks.isEmpty()) return null;
		TeamSet s = new TeamSet();
		s.species = sp.name();
		List<String> support = new ArrayList<>();
		for (String m : SUPPORT) if (learn.contains(m) && d.moveById.containsKey(m)) support.add(m);
		if (!support.isEmpty() && attacks.size() >= 3 && rnd.nextDouble() < 0.6) attacks.set(attacks.size() - 1, d.moveById.get(support.get(rnd.nextInt(support.size()))).name());
		s.moves.addAll(attacks);
		Map<String, Integer> st = sp.stats();
		boolean special = st.getOrDefault("spa", 0) > st.getOrDefault("atk", 0);
		boolean fast = st.getOrDefault("spe", 0) >= 85;
		boolean bulky = st.getOrDefault("hp", 0) + st.getOrDefault("def", 0) + st.getOrDefault("spd", 0) >= 300 && !fast;
		s.nature = special ? (fast ? "Timid" : "Modest") : (fast ? "Jolly" : "Adamant");
		s.evs[special ? 3 : 1] = 252;
		if (bulky) { s.evs[0] = 252; s.evs[special ? 4 : 2] = 4; }
		else { s.evs[5] = 252; s.evs[0] = 4; }
		List<String> abilities = new ArrayList<>();
		for (String a : sp.abilities().values()) if (!rules.bannedAbilities.contains(Data.toId(a)) && !a.isEmpty()) abilities.add(a);
		s.ability = abilities.isEmpty() ? "" : abilities.get(rnd.nextInt(abilities.size()));
		boolean hasSupport = s.moves.stream().anyMatch(m -> SUPPORT.contains(Data.toId(m)));
		List<String> items = new ArrayList<>(List.of("Leftovers", "Life Orb", "Focus Sash", "Heavy-Duty Boots"));
		if (!hasSupport) items.addAll(List.of(special ? "Choice Specs" : "Choice Band", "Choice Scarf", "Assault Vest"));
		if (bulky) items.addAll(List.of("Leftovers", "Rocky Helmet", "Sitrus Berry"));
		items.removeIf(i -> !d.itemById.containsKey(Data.toId(i)));
		s.item = items.isEmpty() ? "" : items.get(rnd.nextInt(items.size()));
		return s;
	}

	/** A random team for the team builder (from the ranked usage when it is there). */
	public static CompletableFuture<List<TeamSet>> random(Rules rules, Data d) {
		return build(new Random().nextLong(), Trainers.Kind.RANDOM, 120, Trainers.Level.HARD, rules, d, false);
	}

	private static final Set<String> AWKWARD = Set.of("futuresight", "doomdesire", "meteorbeam", "solarbeam", "solarblade",
		"skyattack", "razorwind", "skullbash", "freezeshock", "iceburn", "focuspunch", "selfdestruct", "explosion", "mistyexplosion",
		"mindblown", "steelbeam", "belch", "lastresort", "dreameater", "synchronoise", "steelroller", "fling", "naturalgift",
		"hyperbeam", "gigaimpact", "frenzyplant", "blastburn", "hydrocannon", "rockwrecker", "roaroftime", "prismaticlaser",
		"eternabeam", "shadowforce", "phantomforce", "bounce", "fly", "dig", "dive", "geomancy", "outrage", "thrash", "petaldance",
		"terablast", "uproar", "secretpower", "strength", "megakick", "takedown", "submission", "doubleedge");

	public static boolean isSpecialForm(Data.Species sp) {
		String f = sp.forme() == null ? "" : sp.forme();
		return f.contains("Delta") || f.contains("Ultra") || f.contains("ATOM") || f.contains("Omega") || f.contains("Gamma");
	}

	/** Moves from usage for a set without a full ranked page: damaging moves of its types with the best power. */
	public static List<String> movesByPower(Data.Species sp, Collection<String> learnable, Data d) {
		return movesByPower(sp, learnable, d, null);
	}

	/** As above; with rnd the best moves are shuffled a little, so two teams with the same Pokemon differ. */
	public static List<String> movesByPower(Data.Species sp, Collection<String> learnable, Data d, Random rnd) {
		List<Data.Move> ms = new ArrayList<>();
		for (String id : learnable) { Data.Move m = d.moveById.get(id); if (m != null && m.bp() > 0) ms.add(m); }
		String cat = sp.stats().getOrDefault("spa", 0) > sp.stats().getOrDefault("atk", 0) ? "Special" : "Physical";
		java.util.function.ToDoubleFunction<Data.Move> score = m -> m.bp() * (sp.types().contains(m.type()) ? 1.5 : 1.0) * (m.cat().equals(cat) ? 1.6 : 1.0)
			* (m.acc() instanceof Number n ? Math.min(100, n.doubleValue()) / 100.0 : 1.0);
		Map<Data.Move, Double> sc = new HashMap<>();
		for (Data.Move m : ms) sc.put(m, score.applyAsDouble(m) * (rnd == null ? 1 : 0.75 + rnd.nextDouble() * 0.5));
		ms.sort((a, b) -> Double.compare(sc.get(b), sc.get(a)));
		List<String> out = new ArrayList<>();
		Set<String> types = new HashSet<>();
		for (Data.Move m : ms) {
			if (out.size() >= 4) break;
			// one move per type; no Z / Max moves, no recharge / charge / self-KO / delayed moves
			if (m.bp() >= 150 || AWKWARD.contains(m.id()) || !types.add(m.type())) continue;
			out.add(m.name());
		}
		return out;
	}
}
