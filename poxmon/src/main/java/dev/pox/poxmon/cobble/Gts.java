package dev.pox.poxmon.cobble;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The server's Global Trade System (owner 2026-12-15): its client mod keeps the newest GTS state (listings of one page,
 * view, page, filters, sort, query) and, while selling, the PC candidates; actions go back as one packet (buy, take back,
 * list, page, view, filters, sort, query, refresh, close). All by reflection; PoxMon's GTS window only shows that state
 * and sends those actions. The bench fills {@link #fake} instead.
 */
public final class Gts {
	private Gts() {}

	static final String PKG = "com.symstudios.deltaclient.";
	static final String HOOKS = PKG + "gui.gts.GtsClientHooks", SCREEN = PKG + "gui.gts.GtsScreen", PACKET = PKG + "network.gts.GtsActionPacket";
	static final String SELL_FLOW = PKG + "gui.gts.GtsSellPcFlow";

	public static final int CLOSE = 0, REFRESH = 1, PAGE = 2, SET_QUERY = 3, SET_FILTERS = 4, SET_SORT = 5, SET_VIEW = 6, BUY = 7,
		REMOVE = 8, OPEN_SELL = 9, LIST = 10, PC_BOX = 11, RELIST = 12, OFFER = 13, ACCEPT = 14, DECLINE = 15, RETRACT = 16;
	public static final int VIEW_BROWSE = 0, VIEW_MINE = 1, VIEW_SOLD = 2, VIEW_BOUGHT = 3, VIEW_EXPIRED = 4, VIEW_SENT = 5, VIEW_RECEIVED = 6;

	/**
	 * Filter ids and names, as the server's own GTS window has them (same order). A negative id hides those listings
	 * ("Not Shiny"); the server's window cycles a filter on, hidden, off.
	 */
	public static final int[] FILTER_IDS = {1, 13, 7, 16, 8, 12, 14, 15, 2, 3, 4, 5, 6, 9, 10, 11};
	public static final String[] FILTER_NAMES = {"Shiny", "Radiant", "Has Skin", "Alpha", "Hidden Ability", "Non-Neutered", "Has Mark",
		"Open to offers", "Mythical", "Legendary", "Paradox", "Fusion", "Ultra Beast", "Male", "Female", "Genderless"};
	public static final String[] SORTS = {"Ending Soon", "Most Recent", "Highest Price", "Lowest Price", "Alphabetical",
		"Reverse Alphabetical", "Biggest", "Smallest"};
	public static final long MIN_PRICE = 500;

	/**
	 * marks: the names of the Pokemon's marks (Cobblemon's, e.g. "Lunchtime Mark"); traits: its special values as the
	 * server's GTS shows them ("Friendship 255 / 255", "Tera charges 2 / 3", "Arc Sword: Applied"). Both since 1.32.0.
	 */
	public record Poke(String speciesId, String name, List<String> aspects, String gender, int level, String type1, String type2,
		String tera, String ball, String heldItem, String ability, boolean hidden, String nature, double size, boolean neutered,
		List<Integer> ivs, List<Integer> evs, List<Integer> stats, int natUp, int natDown, List<String> moves, List<String> labels,
		String skin, List<String> marks, List<Trait> traits) {
		public Poke(String speciesId, String name, List<String> aspects, String gender, int level, String type1, String type2,
			String tera, String ball, String heldItem, String ability, boolean hidden, String nature, double size, boolean neutered,
			List<Integer> ivs, List<Integer> evs, List<Integer> stats, int natUp, int natDown, List<String> moves, List<String> labels,
			String skin) {
			this(speciesId, name, aspects, gender, level, type1, type2, tera, ball, heldItem, ability, hidden, nature, size, neutered, ivs,
				evs, stats, natUp, natDown, moves, labels, skin, List.of(), List.of());
		}

		public boolean shiny() {
			for (String a : aspects) if (a.equalsIgnoreCase("shiny")) return true;
			return false;
		}

		/** Radiant like the server's own window: the "radiant" aspect (or the radiant skin). */
		public boolean radiant() {
			for (String a : aspects) if (a.equalsIgnoreCase("radiant")) return true;
			return skin != null && skin.equalsIgnoreCase("radiant");
		}

		public int ivTotal() {
			int s = 0;
			for (int v : ivs) s += v;
			return s;
		}

		public int evTotal() {
			int s = 0;
			for (int v : evs) s += v;
			return s;
		}
	}

	public record Listing(UUID id, Poke mon, long price, long createdAt, long expiresAt, Long purchasedAt, String seller, String buyer,
		String status, boolean allowOffers, boolean own, int offerCount, UUID offerId, long offerPrice, String offerPlayer, List<Bid> bids,
		Map<String, String> creditSkins) {
		public Listing(UUID id, Poke mon, long price, long createdAt, long expiresAt, Long purchasedAt, String seller, String buyer, String status) {
			this(id, mon, price, createdAt, expiresAt, purchasedAt, seller, buyer, status, false, false, 0, null, 0, "", List.of(), Map.of());
		}

		/** The highest offer: from the list of all offers when the server sends it, else the one offer it names. */
		public long topOffer() {
			return bids.isEmpty() ? offerPrice : bids.get(0).amount();
		}
	}

	/** One offer on a listing (the server's client 2026-12-17 sends all of them; sorted highest first here). */
	public record Bid(UUID bidder, String name, long amount) {}

	/**
	 * activeCount / expiredCount / listingLimit: the counts on the server's "My listings" tabs (-1 when its client has
	 * none); offerTarget: the own listing whose offers the "offers" view shows (the server's "Review offers").
	 */
	public record State(UUID session, long revision, boolean active, boolean processing, int view, int page, int pages,
		boolean hasPrev, boolean hasNext, List<Integer> filters, int sort, String query, List<Listing> listings, String message,
		boolean messageOk, int activeCount, int expiredCount, int listingLimit, UUID offerTarget) {
		public State(UUID session, long revision, boolean active, boolean processing, int view, int page, int pages, boolean hasPrev,
			boolean hasNext, List<Integer> filters, int sort, String query, List<Listing> listings, String message, boolean messageOk) {
			this(session, revision, active, processing, view, page, pages, hasPrev, hasNext, filters, sort, query, listings, message, messageOk,
				-1, -1, -1, null);
		}
	}

	/**
	 * A special value of a Pokemon (1.32.0, owner 2026-12-30: the server's GTS shows them in its "Other" tab): label,
	 * shown value, spent (used up: drawn dim) and, when it has a range, a meter from min to max (rgb: its colour, 0 = none).
	 */
	public record Trait(String label, String value, boolean spent, int meter, int min, int max, int rgb) {
		public boolean hasMeter() {
			return max > min;
		}
	}

	public record PcMon(UUID id, int box, int slot, Poke mon) {}

	public record PcState(UUID session, long revision, int boxCount, int box, List<PcMon> candidates, String message) {}

	/** Bench: a state to show instead of the server's, and every action PoxMon would send. */
	public static State fake;
	public static PcState fakePc;
	public static long fakeBalance;
	public static final List<String> SENT = new ArrayList<>();

	private static Object hooks() {
		return R.staticField(HOOKS, "INSTANCE");
	}

	/** True when the server's GTS can be used (or the bench fakes it). */
	public static boolean available() {
		return fake != null || hooks() != null;
	}

	public static boolean isGtsScreen(Object screen) {
		return R.isInstance(screen, SCREEN);
	}

	/** True when the server's sell flow is using Cobblemon's PC right now (PoxMon's PC must stay away). */
	public static boolean sellFlowActive(Object pcScreen) {
		try {
			for (Method m : Class.forName(SELL_FLOW).getMethods())
				if (m.getName().equals("isActive") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isInstance(pcScreen))
					return (Boolean) m.invoke(null, pcScreen);
		} catch (Throwable ignored) {
		}
		return false;
	}

	/** Makes the server's own GTS screen leave quietly (no "close" to the server) when PoxMon's takes its place. */
	public static Object handOver(Object gtsScreen) {
		try {
			Field f = gtsScreen.getClass().getDeclaredField("internalTransition");
			f.setAccessible(true);
			f.setBoolean(gtsScreen, true);
		} catch (Throwable t) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon GTS: hand-over flag not set: {}", t.toString());
		}
		Object own = R.field(gtsScreen, "state");
		if (own != null) kept = own;
		Object latest = R.call(hooks(), "getLatestState$DeltaClient");
		dev.pox.poxmon.PoxMon.LOG.info("PoxMon GTS: took over the server's window (its state: {}; newest: {}; closed: {})",
			own == null ? "none" : describe(own), latest == null ? "none" : describe(latest), lastClosed());
		return R.call(gtsScreen, "getRootParent$DeltaClient");
	}

	/** The state the server's own screen held when PoxMon took over (used while the newest one is missing). */
	static Object kept;
	private static String lastLog = "";

	/**
	 * The last state read and the server's object it came from (1.32.2, owner 2026-12-31: "when I go into the GTS my FPS
	 * drop a lot"): the window asks for the state some 50 times a frame, and every time all listings were read anew by
	 * reflection (with 1.32.0 also their special values and marks). The server's client sends a new object with every
	 * state, so the same object means the same state.
	 */
	private static Object readRaw;
	private static State readDone;
	private static boolean readKept;
	/**
	 * Test bench only: read every time; let the special values fail (as they did in the owner's game, 2026-12-31: an
	 * exception for every listing at every read).
	 */
	public static boolean benchNoCache, benchThrow;

	public static State state() {
		if (fake != null) return fake;
		Object s = R.call(hooks(), "getLatestState$DeltaClient");
		if (s != null) kept = s;
		Object use = s != null ? s : kept;
		if (use != null && use == readRaw && (s == null) == readKept && !benchNoCache) return readDone;
		String now = s != null ? "latest " + describe(s) : kept != null ? "kept " + describe(kept) + " (newest missing, closed=" + lastClosed() + ")" : "none";
		if (!now.equals(lastLog)) {
			lastLog = now;
			dev.pox.poxmon.PoxMon.LOG.info("PoxMon GTS: state {}", now);
		}
		readRaw = use;
		readKept = s == null;
		readDone = use == null ? null : readState(use);
		return readDone;
	}

	static String describe(Object s) {
		return "session=" + R.call(s, "getSessionId") + " rev=" + R.call(s, "getRevision") + " active=" + R.call(s, "getActive")
			+ " view=" + R.call(s, "getView") + " listings=" + (R.call(s, "getListings") instanceof java.util.Collection<?> c ? c.size() : -1);
	}

	static Object lastClosed() {
		try {
			Field f = Class.forName(HOOKS).getDeclaredField("lastUserClosedSessionId");
			f.setAccessible(true);
			return f.get(null);
		} catch (Throwable t) {
			return "?";
		}
	}

	/** Forgets the kept state (the window closed). */
	public static void forget() {
		kept = null;
	}

	private static Object pcRaw, pcStRaw;
	private static PcState pcDone;

	public static PcState pcState() {
		if (fake != null) return fakePc;
		Object s = R.call(hooks(), "getLatestPcState$DeltaClient");
		if (s == null) return null;
		Object st = R.call(hooks(), "getLatestState$DeltaClient");
		if (s == pcRaw && st == pcStRaw && !benchNoCache) return pcDone; // 1.32.2: same objects, same PC list
		pcRaw = s;
		pcStRaw = st;
		pcDone = readPc(s, st);
		return pcDone;
	}

	private static PcState readPc(Object s, Object st) {
		if (st != null && !java.util.Objects.equals(R.call(st, "getSessionId"), R.call(s, "getSessionId"))) return null; // an older session
		List<PcMon> list = new ArrayList<>();
		for (Object o : iter(R.call(s, "getCandidates")))
			list.add(new PcMon((UUID) R.call(o, "getPokemonId"), R.i(R.call(o, "getBox"), 0), R.i(R.call(o, "getSlot"), 0),
				readMon(R.call(o, "getPokemon"))));
		return new PcState((UUID) R.call(s, "getSessionId"), lng(R.call(s, "getRevision")), R.i(R.call(s, "getBoxCount"), 1),
			R.i(R.call(s, "getBox"), 0), list, R.str(R.call(s, "getMessage")));
	}

	/** The player's Pokedollars (the server's currency list), -1 when unknown. */
	public static long balance() {
		if (fake != null) return fakeBalance;
		Object st = R.call(hooks(), "getLatestState$DeltaClient");
		if (st != null) {
			Object b = R.call(st, "getBalance");
			if (b instanceof Number n && n.longValue() >= 0) return n.longValue();
		}
		Object repo = R.staticField(PKG + "currency.CurrencyRepository", "INSTANCE");
		Object id = R.staticField(PKG + "currency.CurrencyRepository", "POKEDOLLAR_ID");
		if (repo == null || id == null) return -1;
		Object b = R.call(repo, "getBalances");
		if (b instanceof java.util.Map<?, ?> m) {
			Object v = m.get(id);
			return v instanceof Number n ? n.longValue() : -1;
		}
		return -1;
	}

	/** Sends one action with the state's session / revision (or the PC state's for selling). */
	public static boolean send(State st, int action, int page, int view, String query, List<Integer> filters, int sort, UUID listing,
		UUID pokemon, long price, PcState pc) {
		return send(st, action, page, view, query, filters, sort, listing, pokemon, price, pc, null);
	}

	/** An action about one listing (buy, take back, relist, offer, accept, decline, retract), like the server's own window sends it. */
	public static boolean deal(State st, int action, Listing l, long price) {
		return st != null && send(st, action, st.page(), st.view(), st.query(), st.filters(), st.sort(), l.id(), null, price, null, l.offerId());
	}

	public static boolean send(State st, int action, int page, int view, String query, List<Integer> filters, int sort, UUID listing,
		UUID pokemon, long price, PcState pc, UUID offer) {
		if (st == null) return false;
		UUID session = pc != null ? pc.session() : st.session();
		long rev = pc != null ? pc.revision() : st.revision();
		String line = action + " page=" + page + " view=" + view + " q=" + query + " f=" + filters + " sort=" + sort
			+ (listing != null ? " listing" : "") + (pokemon != null ? " mon" : "") + (price > 0 ? " price=" + price : "") + (offer != null ? " offer" : "");
		SENT.add(line);
		if (fake != null) return true;
		dev.pox.poxmon.PoxMon.LOG.info("PoxMon GTS: send {} (session {} rev {})", line, session, rev);
		String q = query == null ? "" : query;
		List<Integer> f = filters == null ? List.of() : filters;
		// the server's newer client (2026-12-15) added "allow offers" and an offer id; older ones have 11 fields
		Object p = makeAny(session, rev, action, page, view, q, f, sort, listing, pokemon, price, Boolean.FALSE, offer);
		if (p == null) p = makeAny(session, rev, action, page, view, q, f, sort, listing, pokemon, price);
		if (p == null) {
			diag();
			return false;
		}
		return R.b(R.call(hooks(), "send$DeltaClient", p));
	}

	/** Any constructor of the action packet whose parameters take these values (also non-public ones). */
	public static Object makeAny(Object... args) {
		try {
			for (java.lang.reflect.Constructor<?> c : Class.forName(PACKET).getDeclaredConstructors()) {
				if (c.getParameterCount() != args.length) continue;
				Class<?>[] t = c.getParameterTypes();
				boolean ok = true;
				for (int i = 0; i < t.length && ok; i++) ok = args[i] == null ? !t[i].isPrimitive() : box(t[i]).isInstance(args[i]);
				if (!ok) continue;
				c.setAccessible(true);
				return c.newInstance(args);
			}
		} catch (Throwable t) {
			dev.pox.poxmon.PoxMon.LOG.warn("PoxMon GTS: action packet: {}", t.toString());
		}
		return null;
	}

	static Class<?> box(Class<?> c) {
		if (!c.isPrimitive()) return c;
		if (c == int.class) return Integer.class;
		if (c == long.class) return Long.class;
		if (c == boolean.class) return Boolean.class;
		if (c == double.class) return Double.class;
		if (c == float.class) return Float.class;
		return c;
	}

	private static boolean diagDone;

	/** Writes what the server's client mod really has at run time (once), when PoxMon cannot find a part of it. */
	public static void diag() {
		if (diagDone) return;
		diagDone = true;
		for (String n : new String[] {PACKET, SCREEN, HOOKS}) {
			try {
				Class<?> c = Class.forName(n);
				StringBuilder b = new StringBuilder();
				b.append("loader=").append(c.getClassLoader()).append(" from=");
				try {
					b.append(c.getProtectionDomain().getCodeSource().getLocation());
				} catch (Throwable t) {
					b.append('?');
				}
				b.append("\n  ctors:");
				for (var k : c.getDeclaredConstructors()) b.append("\n    ").append(k);
				b.append("\n  fields:");
				for (var f : c.getDeclaredFields()) b.append(' ').append(f.getName());
				b.append("\n  methods:");
				for (var m : c.getDeclaredMethods()) b.append(' ').append(m.getName());
				dev.pox.poxmon.PoxMon.LOG.info("PoxMon GTS diag {}: {}", n, b);
			} catch (Throwable t) {
				dev.pox.poxmon.PoxMon.LOG.info("PoxMon GTS diag {}: {}", n, t.toString());
			}
		}
	}

	/** Shortcut: an action that keeps page, view, query, filters and sort as they are. */
	public static boolean send(State st, int action) {
		return st != null && send(st, action, st.page(), st.view(), st.query(), st.filters(), st.sort(), null, null, 0, null);
	}

	/** Closes the session on the server (Esc in PoxMon's window). */
	public static void close(State st) {
		kept = null;
		if (st == null) return;
		dev.pox.poxmon.PoxMon.LOG.info("PoxMon GTS: closed by the player (session {})", st.session());
		SENT.add("close");
		if (fake != null) return;
		try {
			Object h = hooks();
			Method m = h.getClass().getMethod("sendClose$DeltaClient", UUID.class, long.class);
			m.invoke(h, st.session(), st.revision());
		} catch (Throwable t) {
			R.warn("GtsClientHooks.sendClose " + t);
		}
	}

	// ------------------------------------------------------------------ reading

	static State readState(Object s) {
		List<Listing> list = new ArrayList<>();
		for (Object l : iter(R.call(s, "getListings"))) list.add(readListing(l));
		List<Integer> f = new ArrayList<>();
		for (Object o : iter(R.call(s, "getSelectedFilters"))) if (o instanceof Integer k) f.add(k);
		return new State((UUID) R.call(s, "getSessionId"), lng(R.call(s, "getRevision")), R.b(R.call(s, "getActive")),
			R.b(R.call(s, "getProcessing")), R.i(R.call(s, "getView"), 0), R.i(R.call(s, "getPage"), 0), R.i(R.call(s, "getTotalPages"), 1),
			R.b(R.call(s, "getHasPrevious")), R.b(R.call(s, "getHasNext")), f, R.i(R.call(s, "getSort"), 0), R.str(R.call(s, "getQuery")),
			list, R.str(R.call(s, "getMessage")), R.b(R.call(s, "getMessageSuccess")),
			has(s, "getActiveCount") ? R.i(R.call(s, "getActiveCount"), -1) : -1, has(s, "getExpiredCount") ? R.i(R.call(s, "getExpiredCount"), -1) : -1,
			has(s, "getListingLimit") ? R.i(R.call(s, "getListingLimit"), -1) : -1,
			has(s, "getOfferTarget") && R.call(s, "getOfferTarget") instanceof UUID u ? u : null);
	}

	static Listing readListing(Object l) {
		boolean newer = has(l, "getOfferId");
		Object pa = R.call(l, "getPurchasedAt");
		return new Listing((UUID) R.call(l, "getId"), readMon(R.call(l, "getPokemon")), lng(R.call(l, "getPrice")),
			lng(R.call(l, "getCreatedAt")), lng(R.call(l, "getExpiresAt")), pa instanceof Number n ? n.longValue() : null,
			R.str(R.call(l, "getSellerName")), R.str(R.call(l, "getBuyerName")), R.str(R.call(l, "getStatus")),
			newer && R.b(R.call(l, "getAllowOffers")), newer && R.b(R.call(l, "getOwnListing")), newer ? R.i(R.call(l, "getOfferCount"), 0) : 0,
			newer ? (UUID) R.call(l, "getOfferId") : null, newer ? lng(R.call(l, "getOfferPrice")) : 0, newer ? R.str(R.call(l, "getOfferPlayer")) : "",
			bids(l), skins(l));
	}

	static List<Bid> bids(Object l) {
		if (!has(l, "getPublicOffers")) return List.of();
		List<Bid> out = new ArrayList<>();
		for (Object b : iter(R.call(l, "getPublicOffers")))
			out.add(new Bid((UUID) R.call(b, "getBidder"), R.str(R.call(b, "getName")), lng(R.call(b, "getAmount"))));
		out.sort((a, b) -> Long.compare(b.amount(), a.amount()));
		return List.copyOf(out);
	}

	/** Credit skins stored on the Pokemon: aspect -> name (the equipped one is among the Pokemon's aspects). */
	static Map<String, String> skins(Object l) {
		if (!has(l, "getCreditSkins")) return Map.of();
		Map<String, String> out = new java.util.LinkedHashMap<>();
		if (R.call(l, "getCreditSkins") instanceof Map<?, ?> m)
			for (var e : m.entrySet()) if (e.getKey() != null) out.put(String.valueOf(e.getKey()), e.getValue() == null ? "" : String.valueOf(e.getValue()));
		return out;
	}

	static Poke readMon(Object p) {
		if (p == null) return null;
		Object sum = R.call(p, "getSummary");
		return new Poke(R.str(R.call(p, "getSpeciesId")), R.str(R.call(p, "getName")), strs(R.call(p, "getAspects")),
			R.str(R.call(p, "getGender")), R.i(R.call(p, "getLevel"), 1), R.str(R.call(p, "getPrimaryType")), R.str(R.call(p, "getSecondaryType")),
			R.str(R.call(p, "getTeraType")), R.str(R.call(p, "getCaughtBall")), R.str(R.call(p, "getHeldItem")), R.str(R.call(p, "getAbility")),
			R.b(R.call(p, "getHiddenAbility")), R.str(R.call(p, "getNature")), dbl(R.call(p, "getSize")), R.b(R.call(p, "getNeutered")),
			ints(R.call(p, "getIvs")), sum == null ? List.of() : ints(R.call(sum, "getEvs")), sum == null ? List.of() : ints(R.call(sum, "getFinalStats")),
			sum == null ? -1 : R.i(R.call(sum, "getNatureIncreasedIndex"), -1), sum == null ? -1 : R.i(R.call(sum, "getNatureDecreasedIndex"), -1),
			strs(R.call(p, "getMoves")), strs(R.call(p, "getLabels")), R.str(R.call(p, "getSkin")),
			has(p, "getMarks") ? markNames(iter(R.call(p, "getMarks"))) : List.of(), traits(p, sum));
	}

	// ------------------------------------------------------------------ special values and marks (1.32.0)

	private static java.lang.reflect.Method traitsFn;
	private static boolean traitsLooked;

	/**
	 * The special values of a GTS Pokemon: worked out by the server's own client (its function behind the "Other" tab,
	 * so names and rules stay the same as there); if that is missing, its raw "other stats" with their own names.
	 */
	static List<Trait> traits(Object p, Object sum) {
		List<Trait> out = new ArrayList<>();
		try {
			if (!traitsLooked) {
				traitsLooked = true;
				Class<?> k = Class.forName(PKG + "gui.gts.GtsListingTraitsKt", false, p.getClass().getClassLoader());
				for (java.lang.reflect.Method m : k.getMethods())
					if (m.getName().equals("listingTraits$default") && m.getParameterCount() == 4) traitsFn = m;
			}
			// (it reads summary.otherStats: only with one)
			if (benchThrow) throw new java.lang.reflect.InvocationTargetException(new NullPointerException("bench"));
			if (traitsFn != null && sum != null) {
				for (Object t : iter(traitsFn.invoke(null, p, null, 2, null))) {
					Object meter = R.call(t, "getMeter");
					out.add(new Trait(R.str(R.call(t, "getLabel")), R.str(R.call(t, "getValue")), R.b(R.call(t, "getSpent")),
						meter == null ? 0 : R.i(R.call(meter, "getValue"), 0), meter == null ? 0 : R.i(R.call(meter, "getMin"), 0),
						meter == null ? 0 : R.i(R.call(meter, "getMax"), 0), meter == null ? 0 : R.i(R.call(meter, "getRgb"), 0)));
				}
				return out;
			}
		} catch (Throwable t) {
			// (1.32.2: the owner's log showed this failing; with the state kept it no longer happens every frame)
			Throwable c = t instanceof java.lang.reflect.InvocationTargetException && t.getCause() != null ? t.getCause() : t;
			StackTraceElement[] st = c.getStackTrace();
			R.warn("GTS special values " + c + (st.length > 0 ? " at " + st[0] : ""));
			out.clear();
		}
		if (sum == null || !has(sum, "getOtherStats")) return out;
		for (Object o : iter(R.call(sum, "getOtherStats"))) {
			String key = R.str(R.call(o, "getKey")), tk = R.str(R.call(o, "getTranslationKey"));
			String label = !tk.isEmpty() && net.minecraft.client.resource.language.I18n.hasTranslation(tk)
				? net.minecraft.text.Text.translatable(tk).getString() : nice(key);
			int v = R.i(R.call(o, "getValue"), 0), min = R.i(R.call(o, "getMin"), 0), max = R.i(R.call(o, "getMax"), 0);
			out.add(new Trait(label, max > min ? v + " / " + max : String.valueOf(v), false, v, min, max, R.i(R.call(o, "getRgb"), 0)));
		}
		return out;
	}

	private static java.lang.reflect.Method markLookup;

	/** Names of Cobblemon marks (from their ids or the mark objects), e.g. "Lunchtime Mark". */
	public static List<String> markNames(Iterable<?> marks) {
		List<String> out = new ArrayList<>();
		for (Object o : marks) {
			if (o == null) continue;
			Object mark = o;
			if (o instanceof String id) {
				net.minecraft.util.Identifier ident = net.minecraft.util.Identifier.tryParse(id);
				mark = null;
				try {
					if (markLookup == null) markLookup = Class.forName("com.cobblemon.mod.common.api.mark.Marks")
						.getMethod("getByIdentifier", net.minecraft.util.Identifier.class);
					if (ident != null) mark = markLookup.invoke(null, ident);
				} catch (Throwable t) {
					// no such mark here: the id below
				}
				if (mark == null) {
					out.add(nice(id.substring(id.indexOf(':') + 1).replaceFirst("^mark_", "") + " mark"));
					continue;
				}
			}
			out.add(markName(mark));
		}
		return out;
	}

	/** A mark's shown name (Cobblemon has the name as a key and as a text; either is fine). */
	public static String markName(Object mark) {
		for (java.lang.reflect.Method m : mark.getClass().getMethods()) {
			if (!m.getName().equals("getName") || m.getParameterCount() != 0) continue;
			try {
				Object v = m.invoke(mark);
				if (v instanceof net.minecraft.text.Text t) return t.getString();
				if (v instanceof String k && !k.isEmpty()) return net.minecraft.text.Text.translatable(k).getString();
			} catch (Throwable t) {
				// try the other one
			}
		}
		Object id = R.call(mark, "getIdentifier");
		return id == null ? "Mark" : nice(String.valueOf(id).replaceFirst("^.*:", "").replaceFirst("^mark_", "") + " mark");
	}

	/** "tera_charges" -> "Tera charges". */
	static String nice(String key) {
		String s = key.replace('_', ' ').replace('-', ' ').trim();
		return s.isEmpty() ? "-" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
	}

	/** True when the server's client has this getter (newer clients have offers). */
	static boolean has(Object o, String getter) {
		try {
			o.getClass().getMethod(getter);
			return true;
		} catch (Throwable t) {
			return false;
		}
	}

	static Iterable<?> iter(Object o) {
		return o instanceof Iterable<?> it ? it : List.of();
	}

	static List<String> strs(Object o) {
		List<String> out = new ArrayList<>();
		for (Object x : iter(o)) if (x != null) out.add(String.valueOf(x));
		return out;
	}

	static List<Integer> ints(Object o) {
		List<Integer> out = new ArrayList<>();
		for (Object x : iter(o)) out.add(x instanceof Number n ? n.intValue() : 0);
		return out;
	}

	static long lng(Object o) {
		return o instanceof Number n ? n.longValue() : 0L;
	}

	static double dbl(Object o) {
		return o instanceof Number n ? n.doubleValue() : 1.0;
	}

	// ------------------------------------------------------------------ text

	/** "₽4,000,000" style (the server's Pokedollar sign). */
	public static String money(long v) {
		return "₽" + String.format(java.util.Locale.ROOT, "%,d", v);
	}

	/** "₽4M", "₽2.5M", "₽150k" for small cards. */
	public static String shortMoney(long v) {
		if (v >= 1_000_000) return "\u20bd" + trimZero(v / 1_000_000.0) + "M";
		if (v >= 1_000) return "\u20bd" + trimZero(v / 1_000.0) + "k";
		return "\u20bd" + v;
	}

	static String trimZero(double d) {
		String s = String.format(java.util.Locale.ROOT, "%.1f", d);
		return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
	}

	/** "1h 17m", "2d 4h", "45s" until (or since) a time in ms. */
	public static String span(long ms) {
		ms = Math.max(0, ms);
		long s = ms / 1000, m = s / 60, h = m / 60, d = h / 24;
		if (d > 0) return d + "d " + (h % 24) + "h";
		if (h > 0) return h + "h " + (m % 60) + "m";
		if (m > 0) return m + "m";
		return s + "s";
	}

	/** Parses "150k", "2.5m", "1,000,000" (the server's own rules: k = thousand, m = million); -1 when not a price. */
	public static long parsePrice(String s) {
		if (s == null) return -1;
		String t = s.trim().replace(",", "").replace("_", "").toLowerCase(java.util.Locale.ROOT);
		if (t.isEmpty() || !t.matches("^[0-9.]*[km]?$")) return -1;
		double mul = 1;
		if (t.endsWith("k")) mul = 1_000;
		if (t.endsWith("m")) mul = 1_000_000;
		if (mul > 1) t = t.substring(0, t.length() - 1);
		try {
			return Math.round(Double.parseDouble(t) * mul);
		} catch (NumberFormatException e) {
			return -1;
		}
	}
}
