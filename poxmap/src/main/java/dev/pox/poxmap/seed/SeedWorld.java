package dev.pox.poxmap.seed;

import dev.pox.poxmap.PoxMap;
import net.minecraft.registry.CombinedDynamicRegistries;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryLoader;
import net.minecraft.registry.ServerDynamicRegistryType;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.TagGroupLoader;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.resource.LifecycledResourceManagerImpl;
import net.minecraft.resource.ResourcePackManager;
import net.minecraft.resource.ResourcePackProfile;
import net.minecraft.resource.ResourcePackSource;
import net.minecraft.resource.ResourceType;
import net.minecraft.resource.VanillaDataPackProvider;
import net.minecraft.structure.StructureSet;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.random.CheckedRandom;
import net.minecraft.util.math.random.ChunkRandom;
import net.minecraft.util.path.SymlinkFinder;
import net.minecraft.world.HeightLimitView;
import net.minecraft.world.Heightmap;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.source.BiomeSource;
import net.minecraft.world.dimension.DimensionOptions;
import net.minecraft.world.dimension.DimensionType;
import net.minecraft.world.gen.HeightContext;
import net.minecraft.world.gen.WorldPreset;
import net.minecraft.world.gen.WorldPresets;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import net.minecraft.world.gen.chunk.ChunkGeneratorSettings;
import net.minecraft.world.gen.chunk.NoiseChunkGenerator;
import net.minecraft.world.gen.chunk.placement.ConcentricRingsStructurePlacement;
import net.minecraft.world.gen.chunk.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacement;
import net.minecraft.world.gen.chunk.placement.StructurePlacementCalculator;
import net.minecraft.world.gen.heightprovider.HeightProvider;
import net.minecraft.world.gen.noise.NoiseConfig;
import net.minecraft.world.gen.structure.JigsawStructure;
import net.minecraft.world.gen.structure.Structure;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The world worked out from its seed, the way the game itself does it: Minecraft's own world generator with the
 * world generation data of the game and of every installed mod (their data packs, loaded like a new single player
 * world loads them). Biomes at any spot, the ground height, where structures start.
 * <p>
 * Built once per seed on a background thread (a few seconds); all queries are safe from several threads.
 */
public final class SeedWorld {
	public final long seed;
	final DynamicRegistryManager regs;
	private final Map<String, Dim> dims = new HashMap<>();
	/** Data packs used (for the settings: which mods took part). */
	public final List<String> packs = new ArrayList<>();

	/** One dimension: its generator with the seed. */
	public static final class Dim {
		public final String id;
		final ChunkGenerator gen;
		final BiomeSource source;
		final NoiseConfig noise;
		final HeightLimitView view;
		final StructurePlacementCalculator calc;
		final boolean surfaceHeights;
		private final List<RegistryEntry<StructureSet>> sets;

		Dim(String id, ChunkGenerator gen, NoiseConfig noise, HeightLimitView view, StructurePlacementCalculator calc, boolean surfaceHeights) {
			this.id = id;
			this.gen = gen;
			this.source = gen.getBiomeSource();
			this.noise = noise;
			this.view = view;
			this.calc = calc;
			this.surfaceHeights = surfaceHeights;
			this.sets = calc.getStructureSets();
		}

		public int minY() {
			return view.getBottomY();
		}
	}

	private SeedWorld(long seed, DynamicRegistryManager regs) {
		this.seed = seed;
		this.regs = regs;
	}

	public Dim dim(String id) {
		return dims.get(id);
	}

	// ------------------------------------------------------------------ loading

	/** Loads the world generation of the game and the installed mods for this seed (slow: background thread). */
	public static SeedWorld load(long seed) throws Exception {
		long t0 = System.nanoTime();
		Path empty = Files.createTempDirectory("poxmap-seed");
		ResourcePackManager pm = VanillaDataPackProvider.createManager(empty, new SymlinkFinder(p -> true));
		pm.scanPacks();
		List<String> enabled = new ArrayList<>();
		for (ResourcePackProfile p : pm.getProfiles()) {
			// experiments (feature packs) stay off, like on a normal server
			if (p.getSource() == ResourcePackSource.FEATURE) continue;
			enabled.add(p.getId());
		}
		pm.setEnabledProfiles(enabled);
		try (LifecycledResourceManagerImpl rm = new LifecycledResourceManagerImpl(ResourceType.SERVER_DATA, pm.createResourcePacks())) {
			CombinedDynamicRegistries<ServerDynamicRegistryType> comb = ServerDynamicRegistryType.createCombinedDynamicRegistries();
			DynamicRegistryManager.Immutable worldgen = RegistryLoader.loadFromResource(rm,
				comb.getPrecedingRegistryManagers(ServerDynamicRegistryType.WORLDGEN), RegistryLoader.DYNAMIC_REGISTRIES);
			comb = comb.with(ServerDynamicRegistryType.WORLDGEN, worldgen);
			bindBiomeTags(rm, worldgen.get(RegistryKeys.BIOME));
			DynamicRegistryManager.Immutable dimsReg = RegistryLoader.loadFromResource(rm,
				comb.getPrecedingRegistryManagers(ServerDynamicRegistryType.DIMENSIONS), RegistryLoader.DIMENSION_REGISTRIES);
			comb = comb.with(ServerDynamicRegistryType.DIMENSIONS, dimsReg);
			DynamicRegistryManager all = comb.getCombinedRegistryManager();
			SeedWorld w = new SeedWorld(seed, all);
			w.packs.addAll(enabled);
			// the dimensions: the normal world preset, replaced by what data packs bring
			Map<RegistryKey<DimensionOptions>, DimensionOptions> m = new HashMap<>();
			Registry<WorldPreset> presets = worldgen.get(RegistryKeys.WORLD_PRESET);
			WorldPreset normal = presets.get(WorldPresets.DEFAULT);
			if (normal != null) m.putAll(normal.createDimensionsRegistryHolder().dimensions());
			Registry<DimensionOptions> fromPacks = dimsReg.get(RegistryKeys.DIMENSION);
			for (var e : fromPacks.getEntrySet()) m.put(e.getKey(), e.getValue());
			var noiseParams = worldgen.getWrapperOrThrow(RegistryKeys.NOISE_PARAMETERS);
			var structureSets = worldgen.getWrapperOrThrow(RegistryKeys.STRUCTURE_SET);
			for (var e : m.entrySet()) {
				String id = e.getKey().getValue().toString();
				try {
					DimensionOptions opt = e.getValue();
					ChunkGenerator gen = opt.chunkGenerator();
					ChunkGeneratorSettings settings = gen instanceof NoiseChunkGenerator n ? n.getSettings().value()
						: ChunkGeneratorSettings.createMissingSettings();
					NoiseConfig nc = NoiseConfig.create(settings, noiseParams, seed);
					DimensionType dt = opt.dimensionTypeEntry().value();
					HeightLimitView view = HeightLimitView.create(dt.minY(), dt.height());
					StructurePlacementCalculator calc = gen.createStructurePlacementCalculator(structureSets, nc, seed);
					// the ground height decides at which height the biome is taken (not in worlds with a roof)
					boolean heights = gen instanceof NoiseChunkGenerator && !dt.hasCeiling();
					w.dims.put(id, new Dim(id, gen, nc, view, calc, heights));
				} catch (Throwable t) {
					PoxMap.LOG.warn("[PoxMap] seed: dimension " + id + " left out: " + t);
				}
			}
			PoxMap.LOG.info("[PoxMap] seed world ready in " + (System.nanoTime() - t0) / 1_000_000 + " ms: " + w.dims.keySet()
				+ ", " + enabled.size() + " data packs");
			return w;
		} finally {
			try (var s = Files.list(empty)) {
				s.forEach(p -> p.toFile().delete());
			} catch (Exception ignored) {
			}
			empty.toFile().delete();
		}
	}

	/** Biome tags (structures say in which biomes they may start through them). */
	private static void bindBiomeTags(LifecycledResourceManagerImpl rm, Registry<Biome> biomes) {
		TagGroupLoader<RegistryEntry<Biome>> loader = new TagGroupLoader<>(
			id -> biomes.getEntry(RegistryKey.of(RegistryKeys.BIOME, id)).map(r -> (RegistryEntry<Biome>) r), "tags/worldgen/biome");
		Map<Identifier, Collection<RegistryEntry<Biome>>> loaded = loader.load(rm);
		Map<TagKey<Biome>, List<RegistryEntry<Biome>>> tags = new HashMap<>();
		for (var e : loaded.entrySet()) tags.put(TagKey.of(RegistryKeys.BIOME, e.getKey()), List.copyOf(e.getValue()));
		biomes.populateTags(tags);
	}

	// ------------------------------------------------------------------ biomes and heights

	/** Ground height at a spot (the top of the generated land or sea, before anything is built). */
	public int ground(Dim d, int x, int z) {
		if (!d.surfaceHeights) return 64;
		try {
			return d.gen.getHeightOnGround(x, z, Heightmap.Type.WORLD_SURFACE_WG, d.view, d.noise);
		} catch (Throwable t) {
			return 64;
		}
	}

	/** Biome at a block position. */
	public RegistryEntry<Biome> biome(Dim d, int x, int y, int z) {
		return d.source.getBiome(x >> 2, y >> 2, z >> 2, d.noise.getMultiNoiseSampler());
	}

	public static String id(RegistryEntry<Biome> b) {
		return b.getKey().map(k -> k.getValue().toString()).orElse("?");
	}

	// ------------------------------------------------------------------ structures

	/** A structure that starts in a chunk. */
	public record Found(String structure, String set, int x, int y, int z, String biome) {}

	public List<RegistryEntry<StructureSet>> sets(Dim d) {
		return d.sets;
	}

	public static String setId(RegistryEntry<StructureSet> s) {
		return s.getKey().map(k -> k.getValue().toString()).orElse("?");
	}

	/** Spacing of a set in chunks (0 = not a grid: rings, or something a mod made). */
	public static int spacing(RegistryEntry<StructureSet> s) {
		return s.value().placement() instanceof RandomSpreadStructurePlacement r ? r.getSpacing() : 0;
	}

	/** Ring positions (strongholds), worked out once (a few seconds for the first call). */
	public List<ChunkPos> rings(Dim d, RegistryEntry<StructureSet> s) {
		if (!(s.value().placement() instanceof ConcentricRingsStructurePlacement c)) return List.of();
		d.calc.tryCalculate();
		List<ChunkPos> l = d.calc.getPlacementPositions(c);
		return l == null ? List.of() : l;
	}

	/** The structure (if any) of a set that starts in the region (rx, rz) of a grid placement. */
	public Found inRegion(Dim d, RegistryEntry<StructureSet> s, int rx, int rz) {
		if (!(s.value().placement() instanceof RandomSpreadStructurePlacement p)) return null;
		int sp = p.getSpacing();
		ChunkPos start = p.getStartChunk(d.calc.getStructureSeed(), rx * sp, rz * sp);
		return at(d, s, start);
	}

	/** What of a set starts in this chunk (null = nothing), the game's own way of choosing. */
	public Found at(Dim d, RegistryEntry<StructureSet> s, ChunkPos pos) {
		StructurePlacement placement = s.value().placement();
		try {
			if (!placement.shouldGenerate(d.calc, pos.x, pos.z)) return null;
		} catch (Throwable t) {
			return null;
		}
		List<StructureSet.WeightedEntry> list = new ArrayList<>(s.value().structures());
		if (list.isEmpty()) return null;
		long seedS = d.calc.getStructureSeed();
		if (list.size() == 1) return tryStart(d, s, list.get(0).structure(), pos, seedS);
		ChunkRandom r = new ChunkRandom(new CheckedRandom(0L));
		r.setCarverSeed(seedS, pos.x, pos.z);
		int total = 0;
		for (StructureSet.WeightedEntry e : list) total += e.weight();
		while (!list.isEmpty()) {
			int j = r.nextInt(total), k = 0;
			for (StructureSet.WeightedEntry e : list) {
				j -= e.weight();
				if (j < 0) break;
				k++;
			}
			StructureSet.WeightedEntry e = list.get(k);
			Found f = tryStart(d, s, e.structure(), pos, seedS);
			if (f != null) return f;
			list.remove(k);
			total -= e.weight();
		}
		return null;
	}

	private Found tryStart(Dim d, RegistryEntry<StructureSet> set, RegistryEntry<Structure> entry, ChunkPos pos, long seedS) {
		Structure st = entry.value();
		String sid = entry.getKey().map(k -> k.getValue().toString()).orElse("?");
		BlockPos p;
		if (st instanceof JigsawStructure j) {
			p = jigsawStart(d, j, pos, seedS);
		} else {
			try {
				Structure.Context ctx = new Structure.Context(regs, d.gen, d.source, d.noise, null, seedS, pos, d.view, st.getValidBiomes()::contains);
				Optional<Structure.StructurePosition> sp = st.getValidStructurePosition(ctx);
				if (sp.isEmpty()) return null;
				BlockPos bp = sp.get().position();
				return new Found(sid, setId(set), bp.getX(), bp.getY(), bp.getZ(), id(biome(d, bp.getX(), bp.getY(), bp.getZ())));
			} catch (Throwable t) {
				// something the structure needs that we do not have: decide by the biome in the middle of the chunk
				int x = pos.getCenterX(), z = pos.getCenterZ();
				p = new BlockPos(x, ground(d, x, z), z);
			}
		}
		if (p == null) return null;
		RegistryEntry<Biome> b = biome(d, p.getX(), p.getY(), p.getZ());
		if (!st.getValidBiomes().contains(b)) return null;
		return new Found(sid, setId(set), p.getX(), p.getY(), p.getZ(), id(b));
	}

	/** Where a jigsaw structure (village, outpost, ancient city ...) starts: the chunk's corner at its start height. */
	private BlockPos jigsawStart(Dim d, JigsawStructure j, ChunkPos pos, long seedS) {
		int x = pos.getStartX() + 8, z = pos.getStartZ() + 8;
		int y = 64;
		HeightProvider hp = Jig.startHeight(j);
		Optional<Heightmap.Type> project = Jig.projection(j);
		try {
			ChunkRandom r = new ChunkRandom(new CheckedRandom(0L));
			r.setCarverSeed(seedS, pos.x, pos.z);
			y = hp == null ? 0 : hp.get(r, new HeightContext(d.gen, d.view));
		} catch (Throwable ignored) {
		}
		if (project == null || project.isPresent()) {
			try {
				y += d.gen.getHeightOnGround(x, z, project == null ? Heightmap.Type.WORLD_SURFACE_WG : project.get(), d.view, d.noise);
			} catch (Throwable ignored) {
			}
		}
		return new BlockPos(x, y, z);
	}

	/** The jigsaw structure's start height and heightmap, read by their types (the names differ at run time). */
	private static final class Jig {
		private static java.lang.reflect.Field height, projection;
		private static boolean looked;

		private static synchronized void look() {
			if (looked) return;
			looked = true;
			for (java.lang.reflect.Field f : JigsawStructure.class.getDeclaredFields()) {
				if (java.lang.reflect.Modifier.isStatic(f.getModifiers())) continue;
				if (f.getType() == HeightProvider.class && height == null) {
					f.setAccessible(true);
					height = f;
				} else if (f.getType() == Optional.class && f.getGenericType().getTypeName().contains("Heightmap")) {
					f.setAccessible(true);
					projection = f;
				}
			}
		}

		static HeightProvider startHeight(JigsawStructure j) {
			look();
			try {
				return height == null ? null : (HeightProvider) height.get(j);
			} catch (Exception e) {
				return null;
			}
		}

		@SuppressWarnings("unchecked")
		static Optional<Heightmap.Type> projection(JigsawStructure j) {
			look();
			try {
				return projection == null ? null : (Optional<Heightmap.Type>) projection.get(j);
			} catch (Exception e) {
				return null;
			}
		}
	}
}
