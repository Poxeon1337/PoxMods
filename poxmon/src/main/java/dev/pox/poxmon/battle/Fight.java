package dev.pox.poxmon.battle;

import dev.pox.poxmon.cobble.Cobble;
import dev.pox.poxmon.cobble.Dex;
import dev.pox.poxmon.cobble.Mon;
import dev.pox.poxmon.cobble.R;
import dev.pox.poxmon.cobble.SpeciesData;
import net.minecraft.client.MinecraftClient;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What the client knows about the current battle, read from Cobblemon's ClientBattle: your active Pokemon (all of its
 * data, it is yours) and the opponent's active Pokemon (species, form, level, HP, status, stat stages).
 */
public final class Fight {
	public Mon me;
	public int[] myStats = new int[6];
	public int[] myStages = new int[8];
	public String myStatus = "";
	public double myHp = 1;
	/** The UUID of your active Pokemon in this battle (also when it is not in your party, e.g. a raid's copy). */
	public UUID myBattleId;

	public String foeName = "";
	public String foeSpecies = "";
	/** The species id without "cobblemon:" (as the boss lists store it). */
	public String foeId = "";
	/** The opponent's Tera type when the client knows it (empty otherwise). */
	public String foeTera = "";
	/** The opponent's battle id and its form as the battle engine names it ("lopunnydelta"). */
	public java.util.UUID foeUuid;
	public String foeShowdown = "";
	public int foeLevel = 1;
	public final List<String> foeTypes = new ArrayList<>();
	public int[] foeBase = new int[6];
	public int[] foeStages = new int[8];
	public String foeStatus = "";
	public double foeHp = 1;
	public boolean wild;
	public SpeciesData.Info foeInfo;

	/** Stage index: 0 Atk, 1 Def, 2 SpA, 3 SpD, 4 Spe, 5 Acc, 6 Eva. */
	static final String[] STAGE_NAMES = {"Atk", "Def", "SpA", "SpD", "Spe", "Acc", "Eva"};

	public static Fight read() {
		Object battle = Cobble.battle();
		if (battle == null) return null;
		UUID me = MinecraftClient.getInstance().player == null ? null : MinecraftClient.getInstance().player.getUuid();
		Object mySide = null, foeSide = null;
		for (String g : new String[] {"getSide1", "getSide2"}) {
			Object side = R.call(battle, g);
			boolean mine = false;
			Object actors = R.call(side, "getActors");
			if (actors instanceof List<?> l) for (Object a : l) if (me != null && me.equals(R.call(a, "getUuid"))) mine = true;
			if (mine) mySide = side;
			else foeSide = side;
		}
		if (mySide == null || foeSide == null) return null;
		Fight f = new Fight();
		f.wild = R.b(R.call(battle, "isPvW"));
		Object myActive = firstActive(mySide, me);
		Object foeActive = firstActive(foeSide, null);
		if (myActive != null) f.readMine(myActive, mySide, me);
		if (foeActive != null) f.readFoe(foeActive);
		return f;
	}

	private static Object firstActive(Object side, UUID actorUuid) {
		Object actors = R.call(side, "getActors");
		if (!(actors instanceof List<?> l)) return null;
		for (Object a : l) {
			if (actorUuid != null && !actorUuid.equals(R.call(a, "getUuid"))) continue;
			Object act = R.call(a, "getActivePokemon");
			if (act instanceof List<?> al) for (Object x : al) {
				Object bp = R.call(x, "getBattlePokemon");
				if (bp != null) return bp;
			}
		}
		return null;
	}

	private void readMine(Object bp, Object side, UUID me) {
		UUID id = (UUID) R.call(bp, "getUuid");
		myBattleId = id;
		Object actors = R.call(side, "getActors");
		if (actors instanceof List<?> l) for (Object a : l) {
			if (!me.equals(R.call(a, "getUuid"))) continue;
			Object mons = R.call(a, "getPokemon");
			if (mons instanceof List<?> ml) for (Object p : ml) if (id != null && id.equals(R.call(p, "getUuid"))) this.me = Mon.of(p);
		}
		if (this.me == null) {
			for (Mon m : Cobble.party()) if (m.uuid != null && m.uuid.equals(id)) this.me = m;
		}
		readStages(bp, myStages);
		BattleLog.stages(false, bp, R.str(R.call(bp, "getDisplayName")), myStages);
		myStatus = status(bp);
		myHp = hpFraction(bp);
		if (this.me != null) {
			int[] base = baseStats(this.me.raw == null ? null : R.call(this.me.raw, "getForm"));
			int[] nat = Dex.nature(this.me.effectiveNature());
			for (int i = 0; i < 6; i++)
				myStats[i] = Calc.stat(i, base[i], this.me.ivs[i], this.me.evs[i], this.me.level, i == nat[0] ? 1.1 : i == nat[1] ? 0.9 : 1);
		}
	}

	private void readFoe(Object bp) {
		foeName = R.str(R.call(bp, "getDisplayName"));
		foeUuid = (java.util.UUID) R.call(bp, "getUuid");
		Object species = R.call(bp, "getSpecies");
		foeSpecies = R.str(R.call(species, "getResourceIdentifier"));
		foeInfo = SpeciesData.get(foeSpecies);
		foeId = foeSpecies.contains(":") ? foeSpecies.substring(foeSpecies.indexOf(':') + 1) : foeSpecies;
		foeLevel = R.i(R.call(bp, "getLevel"), 1);
		Object props = R.call(bp, "getProperties");
		foeTera = R.str(R.call(props, "getTeraType"));
		if (foeTera.isEmpty() && R.call(props, "getAspects") instanceof java.util.Collection<?> asp)
			for (Object a : asp) if (String.valueOf(a).toLowerCase(java.util.Locale.ROOT).contains("stellar")) foeTera = "stellar";
		Object aspects = R.call(props, "getAspects");
		Object form = aspects instanceof Set<?> s ? R.call(species, "getForm", s) : null;
		if (form == null) form = R.call(species, "getStandardForm");
		Object types = R.call(form != null ? form : species, "getTypes");
		if (types instanceof Iterable<?> it) for (Object t : it) foeTypes.add(R.str(R.call(t, "getName")));
		foeBase = baseStats(form != null ? form : species);
		foeShowdown = R.str(R.call(form != null ? form : species, "showdownId"));
		readStages(bp, foeStages);
		BattleLog.stages(true, bp, foeName, foeStages);
		foeStatus = status(bp);
		foeHp = hpFraction(bp);
	}

	private static int[] baseStats(Object formOrSpecies) {
		int[] out = new int[6];
		Object map = R.call(formOrSpecies, "getBaseStats");
		Object[] keys = Mon.statKeys();
		if (map instanceof Map<?, ?> m) for (int i = 0; i < 6; i++) out[i] = R.i(m.get(keys[i]), 0);
		return out;
	}

	private static void readStages(Object bp, int[] out) {
		Object map = R.call(bp, "getStatChanges");
		if (!(map instanceof Map<?, ?> m)) return;
		Object[] keys = Mon.statKeys();
		// Atk, Def, SpA, SpD, Spe
		for (int i = 0; i < 5; i++) out[i] = R.i(m.get(keys[i + 1]), 0);
		String c = "com.cobblemon.mod.common.api.pokemon.stats.Stats";
		out[5] = R.i(m.get(R.staticField(c, "ACCURACY")), 0);
		out[6] = R.i(m.get(R.staticField(c, "EVASION")), 0);
	}

	private static String status(Object bp) {
		Object st = R.call(bp, "getStatus");
		if (st == null) return "";
		String n = R.str(R.call(st, "getName"));
		int c = n.indexOf(':');
		return c >= 0 ? n.substring(c + 1) : n;
	}

	private static double hpFraction(Object bp) {
		float hp = R.f(R.call(bp, "getHpValue"), 1);
		float max = R.f(R.call(bp, "getMaxHp"), 1);
		boolean flat = R.b(R.call(bp, "isHpFlat"));
		if (flat) return max <= 0 ? 1 : hp / max;
		return hp;
	}

	/** The same opponent seen from another of your Pokemon (switch preview): no stat changes, no status. */
	public Fight as(Mon m) {
		Fight f = new Fight();
		f.me = m;
		f.foeName = foeName;
		f.foeSpecies = foeSpecies;
		f.foeId = foeId;
		f.foeTera = foeTera;
		f.foeLevel = foeLevel;
		f.foeTypes.addAll(foeTypes);
		f.foeBase = foeBase;
		f.foeStages = foeStages;
		f.foeStatus = foeStatus;
		f.foeHp = foeHp;
		f.wild = wild;
		f.foeInfo = foeInfo;
		f.foeUuid = foeUuid;
		f.foeShowdown = foeShowdown;
		int[] base = baseStats(m.raw == null ? null : R.call(m.raw, "getForm"));
		int[] nat = Dex.nature(m.effectiveNature());
		for (int i = 0; i < 6; i++) f.myStats[i] = Calc.stat(i, base[i], m.ivs[i], m.evs[i], m.level, i == nat[0] ? 1.1 : i == nat[1] ? 0.9 : 1);
		return f;
	}

	public String[] foeTypeArray() {
		return foeTypes.toArray(new String[0]);
	}

	/** Foe stat range for stat index (0 HP .. 5 Spe), stages applied for 1-5. */
	public int[] foeRange(int stat) {
		int[] r = Calc.statRange(stat, foeBase[stat], foeLevel, wild);
		if (stat == 0) return r;
		double s = Calc.stage(foeStages[stat - 1]);
		return new int[] {(int) (r[0] * s), (int) (r[1] * s)};
	}

	public int myStat(int stat) {
		if (stat == 0) return myStats[0];
		return (int) (myStats[stat] * Calc.stage(myStages[stat - 1]) * (stat == 5 && myStatus.contains("paraly") ? 0.5 : 1));
	}
}
