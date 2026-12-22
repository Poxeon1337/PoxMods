package dev.pox.poxmon.cobble;

import java.util.List;
import java.util.UUID;

/**
 * The PC and party of one open PC, and the moves PoxMon's own PC screen can do. Every move is sent with Cobblemon's
 * own packets (the same ones its PC screen sends); the server checks and answers, and the client storage changes
 * only when the server says so. While one move is on its way no other is sent (so fast clicking never sends moves
 * built on an old state); the lock ends when the client sees the result or after {@link #TIMEOUT_MS}.
 */
public final class PcStore {
	public static final long TIMEOUT_MS = 1500;
	private static final String PKG = "com.cobblemon.mod.common.net.messages.server.storage.";
	private static final String PC_POS = "com.cobblemon.mod.common.api.storage.pc.PCPosition";
	private static final String PARTY_POS = "com.cobblemon.mod.common.api.storage.party.PartyPosition";

	public final Object pc, party;

	/** A place: box >= 0 for the PC, box = PARTY for the party. */
	public record Pos(int box, int slot) {
		public boolean party() {
			return box == PARTY;
		}
	}

	public static final int PARTY = -1;

	private UUID waitFor;
	private Pos waitAt;
	private boolean waitGone;
	private long waitSince;
	/** Moves sent and moves the server confirmed (for the bench). */
	public int sent, confirmed, timedOut;

	public PcStore(Object pc, Object party) {
		this.pc = pc;
		this.party = party;
	}

	public int boxes() {
		return R.call(pc, "getBoxes") instanceof List<?> l ? l.size() : 0;
	}

	public String boxName(int box) {
		if (R.call(pc, "getBoxes") instanceof List<?> l && box >= 0 && box < l.size()) {
			String n = R.str(R.call(l.get(box), "getName"));
			if (!n.isEmpty()) return n;
		}
		return "Box " + (box + 1);
	}

	/** The name the player gave box {@code box}, or "" while it has its plain "Box n". */
	public String customBoxName(int box) {
		if (R.call(pc, "getBoxes") instanceof List<?> l && box >= 0 && box < l.size()) return R.str(R.call(l.get(box), "getName"));
		return "";
	}

	/** Cobblemon's servers take box names up to this long (longer ones are refused). */
	public static final int BOX_NAME_MAX = 19;

	/**
	 * Renames a box with Cobblemon's own packet (the one its PC's name field sends) and shows the new name at once, as
	 * Cobblemon does; the server answers with the name it kept. An empty name gives the box its plain "Box n" back.
	 */
	public boolean renameBox(int box, String name) {
		if (box < 0 || box >= boxes() || name == null) return false;
		String n = name.strip();
		if (n.length() > BOX_NAME_MAX) n = n.substring(0, BOX_NAME_MAX);
		Object id = R.call(pc, "getUuid");
		Object packet = id == null ? null : R.make(PKG + "pc.RequestRenamePCBoxPacket", id, box, n);
		if (packet == null) return false;
		R.call(packet, "sendToServer");
		if (R.call(pc, "getBoxes") instanceof List<?> l)
			R.call(l.get(box), "setName", n.isEmpty() ? null : net.minecraft.text.Text.literal(n).styled(s -> s.withBold(true)));
		return true;
	}

	public int boxSize(int box) {
		if (R.call(pc, "getBoxes") instanceof List<?> l && box >= 0 && box < l.size() && R.call(l.get(box), "getSlots") instanceof List<?> s)
			return s.size();
		return 30;
	}

	/** The Cobblemon Pokemon object at a place, or null. */
	public Object at(Pos p) {
		if (p == null) return null;
		if (p.party()) {
			if (R.call(party, "getSlots") instanceof List<?> l && p.slot >= 0 && p.slot < l.size()) return l.get(p.slot);
			return null;
		}
		if (R.call(pc, "getBoxes") instanceof List<?> l && p.box >= 0 && p.box < l.size()
			&& R.call(l.get(p.box), "getSlots") instanceof List<?> s && p.slot >= 0 && p.slot < s.size()) return s.get(p.slot);
		return null;
	}

	public int partySize() {
		return R.call(party, "getSlots") instanceof List<?> l ? l.size() : 6;
	}

	public int partyCount() {
		int n = 0;
		if (R.call(party, "getSlots") instanceof List<?> l) for (Object o : l) if (o != null) n++;
		return n;
	}

	public static UUID uuid(Object mon) {
		return mon == null ? null : (UUID) R.call(mon, "getUuid");
	}

	// ------------------------------------------------------------------ lock

	/** True while a sent move has not come back yet. */
	public boolean busy() {
		if (waitFor == null) return false;
		Object now = at(waitAt);
		boolean done = waitGone ? now == null || !waitFor.equals(uuid(now)) : now != null && waitFor.equals(uuid(now));
		if (done) {
			confirmed++;
			waitFor = null;
			return false;
		}
		if (System.currentTimeMillis() - waitSince > TIMEOUT_MS) {
			timedOut++;
			waitFor = null;
			return false;
		}
		return true;
	}

	private boolean send(Object packet, UUID expect, Pos at, boolean gone) {
		if (packet == null) return false;
		R.call(packet, "sendToServer");
		sent++;
		waitGone = gone;
		waitFor = expect;
		waitAt = at;
		waitSince = System.currentTimeMillis();
		return true;
	}

	private static Object pos(Pos p) {
		return p.party() ? R.make(PARTY_POS, p.slot) : R.make(PC_POS, p.box, p.slot);
	}

	/** True when the server keeps at least one Pokemon in the party. */
	public boolean keepsOneInParty() {
		Object s = R.staticField("com.cobblemon.mod.common.client.settings.ServerSettings", "INSTANCE");
		return R.b(R.call(s, "getPreventCompletePartyDeposit"));
	}

	/** Why the last party Pokemon may not go into the PC, or null when it may. */
	public String blockReason(Pos from, Pos to) {
		if (from.party() && !to.party() && at(to) == null && partyCount() <= 1) {
			Object s = R.staticField("com.cobblemon.mod.common.client.settings.ServerSettings", "INSTANCE");
			if (R.b(R.call(s, "getPreventCompletePartyDeposit"))) return "The server keeps at least one Pokemon in the party";
		}
		return null;
	}

	/**
	 * Moves the Pokemon at {@code from} to {@code to}: into an empty place, or swaps with the one there. Returns false
	 * when nothing was sent (busy, nothing there, same place, not allowed).
	 */
	public boolean move(Pos from, Pos to) {
		if (from == null || to == null || from.equals(to) || busy()) return false;
		Object a = at(from), b = at(to);
		if (a == null || blockReason(from, to) != null) return false;
		UUID ua = uuid(a), ub = uuid(b);
		if (ua == null || b != null && ub == null) return false;
		return send(packet(from, to, ua, ub), ua, to, false);
	}

	/**
	 * Sends a move without waiting for the last one (1.24.1: sorting with several moves on the way). ua is the Pokemon
	 * at {@code from}, ub the one at {@code to} (null: empty) as the caller expects them after its earlier moves; the
	 * server checks both ids, so a move built on a wrong guess is refused, never done to another Pokemon.
	 */
	public boolean sendMove(Pos from, Pos to, UUID ua, UUID ub) {
		if (from == null || to == null || from.equals(to) || ua == null) return false;
		Object packet = packet(from, to, ua, ub);
		if (packet == null) return false;
		R.call(packet, "sendToServer");
		sent++;
		return true;
	}

	private static Object packet(Pos from, Pos to, UUID ua, UUID ub) {
		Object pa = pos(from), pb = pos(to);
		Object packet;
		if (ub == null) {
			if (!from.party() && !to.party()) packet = R.make(PKG + "pc.MovePCPokemonPacket", ua, pa, pb);
			else if (!from.party()) packet = R.make(PKG + "pc.MovePCPokemonToPartyPacket", ua, pa, pb);
			else if (!to.party()) packet = R.make(PKG + "pc.MovePartyPokemonToPCPacket", ua, pa, pb);
			else packet = R.make(PKG + "party.MovePartyPokemonPacket", ua, pa, pb);
		} else {
			if (!from.party() && !to.party()) packet = R.make(PKG + "pc.SwapPCPokemonPacket", ub, pb, ua, pa);
			else if (from.party() && to.party()) packet = R.make(PKG + "party.SwapPartyPokemonPacket", ub, pb, ua, pa);
			else if (from.party()) packet = R.make(PKG + "SwapPCPartyPokemonPacket", ua, pa, ub, pb);
			else packet = R.make(PKG + "SwapPCPartyPokemonPacket", ub, pb, ua, pa);
		}
		return packet;
	}

	/** First empty party place, or null. */
	public Pos freeParty() {
		if (R.call(party, "getSlots") instanceof List<?> l) for (int i = 0; i < l.size(); i++) if (l.get(i) == null) return new Pos(PARTY, i);
		return null;
	}

	/** First empty place in a box, or null. */
	public Pos freeIn(int box) {
		int n = boxSize(box);
		for (int i = 0; i < n; i++) {
			Pos p = new Pos(box, i);
			if (at(p) == null) return p;
		}
		return null;
	}

	/** How many Pokemon the last {@link #where()} saw in two places (the client half way through the server's answer). */
	public int whereDoubles;

	/** Where every Pokemon is right now (PC and party), read in one pass (1.21.0: sorting and team swaps check it often). */
	public java.util.Map<UUID, Pos> where() {
		java.util.Map<UUID, Pos> m = new java.util.HashMap<>();
		int places = 0;
		if (R.call(pc, "getBoxes") instanceof List<?> boxes) for (int b = 0; b < boxes.size(); b++) {
			if (!(R.call(boxes.get(b), "getSlots") instanceof List<?> s)) continue;
			for (int i = 0; i < s.size(); i++) {
				UUID u = uuid(s.get(i));
				if (u != null) {
					m.put(u, new Pos(b, i));
					places++;
				}
			}
		}
		if (R.call(party, "getSlots") instanceof List<?> l) for (int i = 0; i < l.size(); i++) {
			UUID u = uuid(l.get(i));
			if (u != null) {
				m.put(u, new Pos(PARTY, i));
				places++;
			}
		}
		whereDoubles = places - m.size();
		return m;
	}

	/** Party members may be released only while another stays (Cobblemon's own rule). */
	public boolean canRelease(Pos p) {
		return at(p) != null && (!p.party() || partyCount() > 1);
	}

	public boolean release(Pos p) {
		if (busy() || !canRelease(p)) return false;
		Object a = at(p);
		UUID ua = uuid(a);
		Object packet = p.party() ? R.make(PKG + "party.ReleasePartyPokemonPacket", ua, pos(p))
			: R.make(PKG + "pc.ReleasePCPokemonPacket", ua, pos(p));
		return send(packet, ua, p, true);
	}
}
