package dev.poxshapes;

import com.google.gson.JsonObject;

/** Global settings (not per world). */
public final class Settings {
    private Settings() {}

    // Look
    public static float cubeSize = 0.5f;
    public static float originSize = 0.4f;
    public static int originColor = 0xEF4444;
    public static float originAlpha = 0.6f;
    public static boolean depthTest = true;
    public static boolean shading = true;
    public static boolean hidePlaced = true;
    public static boolean replaceableEmpty = true;
    public static int renderDistance = 128;
    public static boolean showAll = true;
    /** When in the frame the cubes are drawn: 0 before translucent, 1 after entities, 2 last. */
    public static int renderStage = 0;

    // Wrong-block check
    public static boolean checkWrong = false;
    public static int checkRange = 1;          // 1..3 blocks around the shape
    public static int checkSide = 0;           // 0 both, 1 outside, 2 inside
    public static boolean wrongThroughWalls = true;    // red boxes visible through walls
    public static boolean wrongSound = true;

    // Layer mode: 0 off, 1 follow player, 2 fixed
    public static int layerMode = 0;
    public static int fixedLayer = 64;
    public static int layersBelow = 0;
    public static int layersAbove = 0;
    public static boolean ghostLayer = true;   // layer below
    public static boolean ghostAbove = true;   // layer above
    public static boolean layerCatchUp = true; // missed blocks below come back once something touches them

    // HUD
    public static boolean hud = true;
    public static boolean hudOffset = true;   // player offset from the origin
    public static boolean guideBeam = false;  // beam at a missing block
    public static int guideMode = 0;          // 0 where I look, 1 nearest
    public static boolean autoNextLayer = false; // fixed layer moves on when the layer is done
    public static float autoLayerDelay = 0.3f;   // seconds before moving on
    public static boolean blueprintColors = true; // blueprint cubes in the colour of their block
    public static boolean blueprintMini = true;   // blueprint cubes as small textured blocks
    public static float miniAlpha = 1f;           // opacity of the mini blocks
    public static boolean blueprintExact = true;  // only the right block hides a blueprint cube
    public static boolean markMismatch = true;    // wrong block type on a blueprint position: red box
    public static boolean capturePlants = false;  // include flowers, grass, water when capturing
    public static boolean layerStripes = false; // every other layer a bit darker
    public static boolean hudSession = true;  // blocks placed this session + time left
    public static boolean hudMaterials = true; // blocks still needed per type (blueprints, trees)
    public static boolean hudMaterialsLayer = false; // ... only for the shown layers
    public static int hudMaterialsRows = 6;
    public static int colorMode = 0;          // 0 single colour, 1 height gradient
    public static int gradientTop = 0x22C55E; // colour at the top for the gradient
    public static boolean markOverlap = true;
    public static int cubeStyle = 3;            // 0 see-through, 1 see-through + edges, 2 edges only, 3 solid + edges
    public static final String[] CUBE_STYLES = {"See-through", "See-through + edges", "Edges only", "Solid + edges"};
    /** Solid cubes: front blocks cover the ones behind, like real blocks. */
    public static boolean solid() { return cubeStyle == 3; }   // blocks that two shapes share are drawn white
    public static boolean showAxes = false;   // centre lines of the selected shape
    public static int cutMode = 0;            // see CUT_MODES
    public static int cutOffset = 0;          // cut position relative to the origin
    public static int hudCorner = 0; // 0 TR, 1 TL, 2 BR, 3 BL, 4 custom
    public static float hudFx = 1f, hudFy = 0f; // custom position as fraction of the free space
    public static float hudScale = 1f;

    // Sound & motion
    public static boolean sounds = true;
    public static boolean hoverSounds = true;
    public static boolean completionSounds = true;
    public static boolean doneBanner = true;
    public static String favTypes = "";           // shape gallery: favourite types (ids)
    public static boolean welcomed;               // the welcome window was shown once
    public static boolean hinted;                 // the chat said once which key opens the menu
    public static boolean radialMoved;            // the quick menu left a key it shared with another mod (done once)
    public static boolean liveSeen;               // the live editor explained its controls once
    public static boolean liveAllTools;           // live editor: every tool in the bar, not only the first ones
    public static boolean liveNames = true;       // live editor: names next to the icons
    public static int addMode;                    // "New shape" opens: 0 gallery with pictures, 1 search field
    public static final String[] ADD_MODES = {"Gallery with pictures", "Search field"};
    public static int buildPage;                  // Build page: 0 choose how to build (tiles), 1 build hub
    public static final String[] BUILD_PAGES = {"Choose how to build", "Build hub"};
    public static int hudStyle;                   // block counter: 0 task card (what comes next), 1 full list
    public static final String[] HUD_STYLES = {"Task card", "Full list"};
    public static String recentTypes = "";        // shape picker: last chosen types (ids)      // "LAYER DONE" banner + sparkles
    public static int guideSize = 48;             // blocks per step of the build guide
    public static int mirrorRadial = 4;           // radial symmetry: copies around the centre
    public static float volume = 0.6f;
    public static boolean animations = true;   // menu / HUD motion
    public static boolean cubeAnim = true;     // cubes appearing / disappearing
    public static boolean animPlace = false;   // ... when a block is placed into a cube (off: can cause motion sickness)
    public static boolean animRemove = true;   // ... when a block is broken
    public static boolean animLayer = true;    // ... when the shown layer changes
    public static int animStyle = 1;           // see ANIM_STYLES
    public static float animSpeed = 1f;        // 0.25 .. 3

    // Building help
    public static int focusMode = 0;           // 0 off, 1 block in hand, 2 chosen block
    public static String focusBlock = "";
    public static boolean focusHide = false;   // hide the other blocks instead of dimming them
    public static boolean markOrientation = true; // right block turned the wrong way: orange box
    public static boolean placeHints = true;   // HUD: how to place the block you look at
    public static boolean scaffoldHints = true; // yellow helper block suggestions under hanging parts
    public static boolean hideInner = false;   // blocks inside the build wait until a neighbour is placed
    public static boolean mirrorOn = false;    // mirror helper
    public static int mirrorAxis = 0;          // 0 east-west (plane X), 1 north-south (plane Z), 2 both
    public static double mirrorX = 0.5, mirrorZ = 0.5;

    public static boolean showExtras = true;   // blueprint entities (item frames, armor stands ...) as purple markers
    public static int lapseCamera = 0, lapseOrder = 0;     // time-lapse: camera ride, which blocks come first
    public static float lapseSeconds = 20, lapseRounds = 1, lapseFar = 1;
    public static boolean lapseLoop;
    public static boolean liveSnap = true;          // live editor: parts snap together at their ends
    public static boolean captureDetails = true;    // blueprints from the world take sign texts, item frames, armour stands, paintings ... along
    public static boolean fillSigns = true;         // a sign the plan has a text for: the text is filled in when it is written on
    public static boolean placeDetails = true;      // Creative: the same things come with the real blocks

    public static boolean showNotes = true;    // notes and kept measurements in the world
    public static int snapGrid = 16;           // grid size for "snap to grid"
    public static boolean snapMoves = false;   // move buttons jump by the grid size

    public static boolean chatCodes = true;    // notice shape / zone codes friends post in chat
    public static boolean showZones = true;    // zones as coloured frames
    public static boolean zoneHud = true;      // name of the zone you stand in, in the HUD

    // Overlays & performance
    public static boolean gridChunks = false;  // chunk borders on the ground around you
    public static boolean gridRegion = false;  // region file borders (512 blocks)
    public static boolean gridMap = false;     // map item borders (128 blocks, zoom 0)
    public static int gridRange = 48;          // how far the ground grids reach
    public static boolean lightOverlay = false; // blocks where mobs can spawn (block light 0)
    public static int lightRange = 16;
    public static boolean lightAll = false;     // every floor block with its level, not only spawn spots
    public static boolean lightNumbers = true;  // numbers on visible blocks nearby
    public static boolean lightHere = true;     // light level where you stand
    public static boolean perfMode = false;    // performance mode: fewer blocks, slower scans, no effects

    // Materials
    public static boolean refillGuides = true; // ... only blocks a guide near you needs
    public static boolean autoRefill = true;   // refill the hand when a stack of blocks runs out
    public static boolean refillEarly = true;  // swap the next stack in before the hand runs empty
    public static boolean refillGuard = true;  // no double slab (snow layer, candle ...) right after a refill
    public static boolean chestMemory = true;  // remember what is in opened chests
    public static boolean chestHighlight = true; // outline chests with missing materials

    // Live 3D editor
    public static float liveSpeed = 10f;       // flight speed, blocks per second
    public static float liveFast = 3f;         // Ctrl multiplier
    public static float liveLook = 1f;         // look sensitivity (1 = normal)
    public static boolean liveInvertY = false;
    public static boolean liveHideHud = true;
    public static int liveReach = 160;         // how far the mouse picks blocks
    public static boolean liveOutline = true;  // white outline of the block under the mouse
    public static boolean livePreview = true;  // preview of what a click would place
    public static boolean liveMcSens = true;   // use Minecraft's own mouse sensitivity (and invert) in the live editor
    public static boolean liveCreative = true; // creative-like controls: the mouse looks around, aim with the crosshair, Alt = cursor
    public static int liveBrush = 1;           // brush size (square on the clicked face)
    public static int liveBrushMode = 0;       // Surface.MODES: square, surface (same block), surface (any block)
    public static boolean liveHoldPaint = false; // hold a mouse button to paint lines / areas

    // ------------------------------------------------------------------ real blocks (Creative)
    /** Shapes, blueprints and the live editor may set real blocks while you are in Creative. */
    public static boolean realBlocks = true;
    public static final String[] PLACE_MODES = {"Replace what is in the way", "Clear the space first", "Only where it is free"};
    public static int placeMode;
    /** The guide goes away once its blocks stand (undo brings it back). */
    public static boolean placeTakeGuide = true;
    /** Water flows, sand falls, torches without a wall drop. */
    public static boolean placeReact;
    /** Fences, walls, panes and stairs next to new blocks join up. */
    public static boolean placeJoin = true;
    /** Seconds a build takes to grow from the bottom up, 0 = at once. */
    public static float placeGrow;
    /** Servers: commands per second (operators; everybody else about one). */
    public static int placeRate = 40;
    /** Servers: chests, barrels ... are not overwritten, undo could not bring back what is in them. */
    public static boolean placeKeepChests = true;
    /** Live editor: blocks can be placed in the air, so many blocks away. */
    public static boolean liveAir;
    public static int liveAirDist = 6;
    /** Live editor, Place tool: 0 in front, 1 the same block again (extrude), 2 instead of the clicked block. */
    public static final String[] BRUSH_DOES = {"In front of it", "Extrude: same block again", "Instead of the block"};
    public static int brushDoes;
    public static int surfaceSize = 5;         // "Surface guide" key in the normal game: area size
    public static int surfaceMode = 1;         // Surface.MODES
    public static int liveSlot = 0;            // selected slot of the live editor hotbar
    public static String liveHotbar = "minecraft:stone;minecraft:cobblestone;minecraft:stone_bricks;minecraft:oak_planks;minecraft:oak_log;minecraft:glass;minecraft:white_concrete;minecraft:bricks;minecraft:dirt";

    // Interface
    public static boolean tooltips = true;     // explanations when hovering a control
    public static boolean confirmDanger = true; // ask before deleting

    public static final String[] LAYER_MODES = {"Off", "Follow player", "Fixed layer"};
    public static final String[] RENDER_STAGES = {"Before water (default)", "After entities", "Last (on top)"};
    public static final String[] CHECK_SIDES = {"Both sides", "Outside only", "Inside only"};
    public static final String[] CHECK_RANGES = {"1 block", "2 blocks", "3 blocks"};
    public static final String[] COLOR_MODES = {"Single colour", "Height gradient"};
    public static final String[] CUT_MODES = {"Off", "Hide north half", "Hide south half", "Hide west half", "Hide east half", "Hide above", "Hide below"};
    public static final String[] GUIDE_MODES = {"Where I look", "Nearest"};
    public static final String[] ANIM_STYLES = {"Fade", "Shrink", "Pop", "Slide", "Spin"};
    public static final String[] FOCUS_MODES = {"Off", "Block in hand", "Chosen block", "Blocks I carry"};
    public static final String[] MIRROR_AXES = {"East-west (X)", "North-south (Z)", "Both", "Radial (around the centre)"};
    public static final String[] HUD_CORNERS = {"Top right", "Top left", "Bottom right", "Bottom left", "Custom"};

    /** Render distance, shorter in performance mode. */
    public static int dist() { return perfMode ? Math.min(renderDistance, 64) : renderDistance; }
    /** Mini blocks for blueprints (off in performance mode). */
    public static boolean mini() { return blueprintMini && !perfMode; }
    /** Cube animations (off in performance mode). */
    public static boolean anim() { return cubeAnim && !perfMode; }

    public static JsonObject toJson() {
        JsonObject o = new JsonObject();
        o.addProperty("cubeSize", cubeSize);
        o.addProperty("originSize", originSize);
        o.addProperty("originColor", originColor);
        o.addProperty("originAlpha", originAlpha);
        o.addProperty("depthTest", depthTest);
        o.addProperty("shading", shading);
        o.addProperty("hidePlaced", hidePlaced);
        o.addProperty("replaceableEmpty", replaceableEmpty);
        o.addProperty("renderDistance", renderDistance);
        o.addProperty("showAll", showAll);
        o.addProperty("renderStage", renderStage);
        o.addProperty("checkWrong", checkWrong);
        o.addProperty("checkRange", checkRange);
        o.addProperty("checkSide", checkSide);
        o.addProperty("wrongThroughWalls", wrongThroughWalls);
        o.addProperty("wrongSound", wrongSound);
        o.addProperty("layerMode", layerMode);
        o.addProperty("fixedLayer", fixedLayer);
        o.addProperty("layersBelow", layersBelow);
        o.addProperty("layersAbove", layersAbove);
        o.addProperty("ghostLayer", ghostLayer);
        o.addProperty("ghostAbove", ghostAbove);
        o.addProperty("layerCatchUp", layerCatchUp);
        o.addProperty("hud", hud);
        o.addProperty("hudOffset", hudOffset);
        o.addProperty("hudSession", hudSession);
        o.addProperty("hudMaterials", hudMaterials);
        o.addProperty("hudMaterialsLayer", hudMaterialsLayer);
        o.addProperty("hudMaterialsRows", hudMaterialsRows);
        o.addProperty("colorMode", colorMode);
        o.addProperty("gradientTop", gradientTop);
        o.addProperty("showAxes", showAxes);
        o.addProperty("cutMode", cutMode);
        o.addProperty("cutOffset", cutOffset);
        o.addProperty("guideBeam", guideBeam);
        o.addProperty("guideMode", guideMode);
        o.addProperty("autoNextLayer", autoNextLayer);
        o.addProperty("autoLayerDelay", autoLayerDelay);
        o.addProperty("blueprintColors", blueprintColors);
        o.addProperty("blueprintMini", blueprintMini);
        o.addProperty("miniAlpha", miniAlpha);
        o.addProperty("blueprintExact", blueprintExact);
        o.addProperty("markMismatch", markMismatch);
        o.addProperty("capturePlants", capturePlants);
        o.addProperty("layerStripes", layerStripes);
        o.addProperty("hudCorner", hudCorner);
        o.addProperty("hudFx", hudFx);
        o.addProperty("hudFy", hudFy);
        o.addProperty("hudScale", hudScale);
        o.addProperty("sounds", sounds);
        o.addProperty("hoverSounds", hoverSounds);
        o.addProperty("completionSounds", completionSounds);
        o.addProperty("doneBanner", doneBanner);
        o.addProperty("recentTypes", recentTypes);
        o.addProperty("favTypes", favTypes);
        o.addProperty("welcomed", welcomed);
        o.addProperty("hinted", hinted);
        o.addProperty("radialMoved", radialMoved);
        o.addProperty("liveSeen", liveSeen);
        o.addProperty("liveAllTools", liveAllTools);
        o.addProperty("liveNames", liveNames);
        o.addProperty("addMode", addMode);
        o.addProperty("buildPage", buildPage);
        o.addProperty("hudStyle", hudStyle);
        o.addProperty("guideSize", guideSize);
        o.addProperty("mirrorRadial", mirrorRadial);
        o.addProperty("volume", volume);
        o.addProperty("animations", animations);
        o.addProperty("cubeAnim", cubeAnim);
        o.addProperty("animPlace", animPlace);
        o.addProperty("animRemove", animRemove);
        o.addProperty("animLayer", animLayer);
        o.addProperty("animStyle", animStyle);
        o.addProperty("animSpeed", animSpeed);
        o.addProperty("focusMode", focusMode);
        o.addProperty("focusBlock", focusBlock);
        o.addProperty("focusHide", focusHide);
        o.addProperty("markOrientation", markOrientation);
        o.addProperty("placeHints", placeHints);
        o.addProperty("scaffoldHints", scaffoldHints);
        o.addProperty("hideInner", hideInner);
        o.addProperty("mirrorOn", mirrorOn);
        o.addProperty("mirrorAxis", mirrorAxis);
        o.addProperty("mirrorX", mirrorX);
        o.addProperty("mirrorZ", mirrorZ);
        o.addProperty("showExtras", showExtras);
        o.addProperty("lapseCamera", lapseCamera);
        o.addProperty("lapseOrder", lapseOrder);
        o.addProperty("lapseSeconds", lapseSeconds);
        o.addProperty("lapseRounds", lapseRounds);
        o.addProperty("lapseFar", lapseFar);
        o.addProperty("lapseLoop", lapseLoop);
        o.addProperty("liveSnap", liveSnap);
        o.addProperty("captureDetails", captureDetails);
        o.addProperty("fillSigns", fillSigns);
        o.addProperty("placeDetails", placeDetails);
        o.addProperty("showNotes", showNotes);
        o.addProperty("chatCodes", chatCodes);
        o.addProperty("showZones", showZones);
        o.addProperty("zoneHud", zoneHud);
        o.addProperty("gridChunks", gridChunks);
        o.addProperty("gridRegion", gridRegion);
        o.addProperty("gridMap", gridMap);
        o.addProperty("gridRange", gridRange);
        o.addProperty("lightOverlay", lightOverlay);
        o.addProperty("lightRange", lightRange);
        o.addProperty("lightAll", lightAll);
        o.addProperty("lightNumbers", lightNumbers);
        o.addProperty("lightHere", lightHere);
        o.addProperty("perfMode", perfMode);
        o.addProperty("snapGrid", snapGrid);
        o.addProperty("snapMoves", snapMoves);
        o.addProperty("autoRefill", autoRefill);
        o.addProperty("refillGuides", refillGuides);
        o.addProperty("refillEarly", refillEarly);
        o.addProperty("refillGuard", refillGuard);
        o.addProperty("chestMemory", chestMemory);
        o.addProperty("chestHighlight", chestHighlight);
        o.addProperty("liveSpeed", liveSpeed);
        o.addProperty("liveFast", liveFast);
        o.addProperty("liveLook", liveLook);
        o.addProperty("liveInvertY", liveInvertY);
        o.addProperty("liveHideHud", liveHideHud);
        o.addProperty("liveReach", liveReach);
        o.addProperty("liveOutline", liveOutline);
        o.addProperty("livePreview", livePreview);
        o.addProperty("liveCreative", liveCreative);
        o.addProperty("markOverlap", markOverlap);
        o.addProperty("cubeLook", cubeStyle);
        o.addProperty("liveMcSens", liveMcSens);
        o.addProperty("liveBrush", liveBrush);
        o.addProperty("liveBrushMode", liveBrushMode);
        o.addProperty("liveHoldPaint", liveHoldPaint);
        o.addProperty("realBlocks", realBlocks);
        o.addProperty("placeMode", placeMode);
        o.addProperty("placeTakeGuide", placeTakeGuide);
        o.addProperty("placeReact", placeReact);
        o.addProperty("placeJoin", placeJoin);
        o.addProperty("placeGrow", placeGrow);
        o.addProperty("placeRate", placeRate);
        o.addProperty("placeKeepChests", placeKeepChests);
        o.addProperty("liveAir", liveAir);
        o.addProperty("liveAirDist", liveAirDist);
        o.addProperty("brushDoes", brushDoes);
        o.addProperty("surfaceSize", surfaceSize);
        o.addProperty("surfaceMode", surfaceMode);
        o.addProperty("liveSlot", liveSlot);
        o.addProperty("liveHotbar", liveHotbar);
        o.addProperty("tooltips", tooltips);
        o.addProperty("confirmDanger", confirmDanger);
        return o;
    }

    public static void fromJson(JsonObject o) {
        cubeSize = clamp(f(o, "cubeSize", cubeSize), 0.1f, 1f);
        originSize = clamp(f(o, "originSize", originSize), 0.1f, 1f);
        originColor = i(o, "originColor", originColor);
        originAlpha = clamp(f(o, "originAlpha", originAlpha), 0.05f, 1f);
        depthTest = b(o, "depthTest", depthTest);
        shading = b(o, "shading", shading);
        hidePlaced = b(o, "hidePlaced", hidePlaced);
        replaceableEmpty = b(o, "replaceableEmpty", replaceableEmpty);
        renderDistance = Math.max(16, Math.min(512, i(o, "renderDistance", renderDistance)));
        showAll = b(o, "showAll", showAll);
        renderStage = Math.max(0, Math.min(2, i(o, "renderStage", renderStage)));
        checkWrong = b(o, "checkWrong", checkWrong);
        checkRange = Math.max(1, Math.min(3, i(o, "checkRange", checkRange)));
        checkSide = Math.max(0, Math.min(2, i(o, "checkSide", checkSide)));
        wrongThroughWalls = b(o, "wrongThroughWalls", wrongThroughWalls);
        wrongSound = b(o, "wrongSound", wrongSound);
        layerMode = Math.max(0, Math.min(2, i(o, "layerMode", layerMode)));
        fixedLayer = i(o, "fixedLayer", fixedLayer);
        layersBelow = Math.max(0, Math.min(64, i(o, "layersBelow", layersBelow)));
        layersAbove = Math.max(0, Math.min(64, i(o, "layersAbove", layersAbove)));
        ghostLayer = b(o, "ghostLayer", ghostLayer);
        ghostAbove = b(o, "ghostAbove", ghostAbove);
        layerCatchUp = b(o, "layerCatchUp", layerCatchUp);
        hud = b(o, "hud", hud);
        hudOffset = b(o, "hudOffset", hudOffset);
        hudSession = b(o, "hudSession", hudSession);
        hudMaterials = b(o, "hudMaterials", hudMaterials);
        hudMaterialsLayer = b(o, "hudMaterialsLayer", hudMaterialsLayer);
        hudMaterialsRows = Math.max(1, Math.min(20, i(o, "hudMaterialsRows", hudMaterialsRows)));
        colorMode = Math.max(0, Math.min(1, i(o, "colorMode", colorMode)));
        gradientTop = i(o, "gradientTop", gradientTop) & 0xFFFFFF;
        showAxes = b(o, "showAxes", showAxes);
        cutMode = Math.max(0, Math.min(6, i(o, "cutMode", cutMode)));
        cutOffset = Math.max(-512, Math.min(512, i(o, "cutOffset", cutOffset)));
        guideBeam = b(o, "guideBeam", guideBeam);
        guideMode = Math.max(0, Math.min(1, i(o, "guideMode", guideMode)));
        autoNextLayer = b(o, "autoNextLayer", autoNextLayer);
        autoLayerDelay = clamp(f(o, "autoLayerDelay", autoLayerDelay), 0f, 3f);
        blueprintColors = b(o, "blueprintColors", blueprintColors);
        blueprintMini = b(o, "blueprintMini", blueprintMini);
        miniAlpha = clamp(f(o, "miniAlpha", miniAlpha), 0.1f, 1f);
        blueprintExact = b(o, "blueprintExact", blueprintExact);
        markMismatch = b(o, "markMismatch", markMismatch);
        capturePlants = b(o, "capturePlants", capturePlants);
        layerStripes = b(o, "layerStripes", layerStripes);
        hudCorner = Math.max(0, Math.min(4, i(o, "hudCorner", hudCorner)));
        hudFx = clamp(f(o, "hudFx", hudFx), 0f, 1f);
        hudFy = clamp(f(o, "hudFy", hudFy), 0f, 1f);
        hudScale = clamp(f(o, "hudScale", hudScale), 0.5f, 2f);
        sounds = b(o, "sounds", sounds);
        hoverSounds = b(o, "hoverSounds", hoverSounds);
        completionSounds = b(o, "completionSounds", completionSounds);
        doneBanner = b(o, "doneBanner", doneBanner);
        recentTypes = o.has("recentTypes") ? o.get("recentTypes").getAsString() : recentTypes;
        favTypes = o.has("favTypes") ? o.get("favTypes").getAsString() : favTypes;
        welcomed = b(o, "welcomed", welcomed);
        hinted = b(o, "hinted", welcomed);
        radialMoved = b(o, "radialMoved", radialMoved);
        liveSeen = b(o, "liveSeen", welcomed);
        liveAllTools = b(o, "liveAllTools", liveAllTools);
        liveNames = b(o, "liveNames", liveNames);
        addMode = Math.max(0, Math.min(1, i(o, "addMode", addMode)));
        buildPage = Math.max(0, Math.min(1, i(o, "buildPage", buildPage)));
        hudStyle = Math.max(0, Math.min(1, i(o, "hudStyle", hudStyle)));
        guideSize = Math.max(8, Math.min(512, i(o, "guideSize", guideSize)));
        mirrorRadial = Math.max(2, Math.min(12, i(o, "mirrorRadial", mirrorRadial)));
        volume = clamp(f(o, "volume", volume), 0f, 1f);
        animations = b(o, "animations", animations);
        cubeAnim = b(o, "cubeAnim", cubeAnim);
        animPlace = b(o, "animPlace", animPlace);
        animRemove = b(o, "animRemove", animRemove);
        animLayer = b(o, "animLayer", animLayer);
        animStyle = Math.max(0, Math.min(ANIM_STYLES.length - 1, i(o, "animStyle", animStyle)));
        animSpeed = clamp(f(o, "animSpeed", animSpeed), 0.25f, 3f);
        focusMode = Math.max(0, Math.min(3, i(o, "focusMode", focusMode)));
        focusBlock = str(o, "focusBlock", focusBlock);
        focusHide = b(o, "focusHide", focusHide);
        markOrientation = b(o, "markOrientation", markOrientation);
        placeHints = b(o, "placeHints", placeHints);
        scaffoldHints = b(o, "scaffoldHints", scaffoldHints);
        hideInner = b(o, "hideInner", hideInner);
        mirrorOn = b(o, "mirrorOn", mirrorOn);
        mirrorAxis = Math.max(0, Math.min(3, i(o, "mirrorAxis", mirrorAxis)));
        mirrorX = d(o, "mirrorX", mirrorX);
        mirrorZ = d(o, "mirrorZ", mirrorZ);
        showExtras = b(o, "showExtras", showExtras);
        lapseCamera = Math.max(0, Math.min(5, i(o, "lapseCamera", lapseCamera)));
        lapseOrder = Math.max(0, Math.min(4, i(o, "lapseOrder", lapseOrder)));
        lapseSeconds = clamp(f(o, "lapseSeconds", lapseSeconds), 3f, 120f);
        lapseRounds = clamp(f(o, "lapseRounds", lapseRounds), -4f, 4f);
        lapseFar = clamp(f(o, "lapseFar", lapseFar), 0.4f, 3f);
        lapseLoop = b(o, "lapseLoop", lapseLoop);
        liveSnap = b(o, "liveSnap", liveSnap);
        captureDetails = b(o, "captureDetails", captureDetails);
        fillSigns = b(o, "fillSigns", fillSigns);
        placeDetails = b(o, "placeDetails", placeDetails);
        showNotes = b(o, "showNotes", showNotes);
        chatCodes = b(o, "chatCodes", chatCodes);
        showZones = b(o, "showZones", showZones);
        zoneHud = b(o, "zoneHud", zoneHud);
        gridChunks = b(o, "gridChunks", gridChunks);
        gridRegion = b(o, "gridRegion", gridRegion);
        gridMap = b(o, "gridMap", gridMap);
        gridRange = Math.max(8, Math.min(128, i(o, "gridRange", gridRange)));
        lightOverlay = b(o, "lightOverlay", lightOverlay);
        lightRange = Math.max(4, Math.min(32, i(o, "lightRange", lightRange)));
        lightAll = b(o, "lightAll", lightAll);
        lightNumbers = b(o, "lightNumbers", lightNumbers);
        lightHere = b(o, "lightHere", lightHere);
        perfMode = b(o, "perfMode", perfMode);
        snapGrid = Math.max(1, Math.min(256, i(o, "snapGrid", snapGrid)));
        snapMoves = b(o, "snapMoves", snapMoves);
        refillGuides = b(o, "refillGuides", o.has("autoRefill") ? false : refillGuides);     // as it was for everyone who had the mod before
        autoRefill = b(o, "autoRefill", autoRefill);
        refillEarly = b(o, "refillEarly", refillEarly);
        refillGuard = b(o, "refillGuard", refillGuard);
        chestMemory = b(o, "chestMemory", chestMemory);
        chestHighlight = b(o, "chestHighlight", chestHighlight);
        liveSpeed = clamp(f(o, "liveSpeed", liveSpeed), 2f, 60f);
        liveFast = clamp(f(o, "liveFast", liveFast), 1f, 8f);
        liveLook = clamp(f(o, "liveLook", liveLook), 0.25f, 3f);
        liveInvertY = b(o, "liveInvertY", liveInvertY);
        liveHideHud = b(o, "liveHideHud", liveHideHud);
        liveReach = Math.max(16, Math.min(256, i(o, "liveReach", liveReach)));
        liveOutline = b(o, "liveOutline", liveOutline);
        livePreview = b(o, "livePreview", livePreview);
        liveCreative = b(o, "liveCreative", liveCreative);
        markOverlap = b(o, "markOverlap", markOverlap);
        cubeStyle = Math.max(0, Math.min(3, i(o, "cubeLook", cubeStyle)));
        liveMcSens = b(o, "liveMcSens", liveMcSens);
        liveBrush = Math.max(1, Math.min(Surface.MAX_SIZE, i(o, "liveBrush", liveBrush)));
        liveBrushMode = Math.max(0, Math.min(3, i(o, "liveBrushMode", liveBrushMode)));
        liveHoldPaint = b(o, "liveHoldPaint", liveHoldPaint);
        realBlocks = b(o, "realBlocks", realBlocks);
        placeMode = Math.max(0, Math.min(PLACE_MODES.length - 1, i(o, "placeMode", placeMode)));
        placeTakeGuide = b(o, "placeTakeGuide", placeTakeGuide);
        placeReact = b(o, "placeReact", placeReact);
        placeJoin = b(o, "placeJoin", placeJoin);
        placeGrow = clamp(f(o, "placeGrow", placeGrow), 0f, 120f);
        placeRate = Math.max(1, Math.min(200, i(o, "placeRate", placeRate)));
        placeKeepChests = b(o, "placeKeepChests", placeKeepChests);
        liveAir = b(o, "liveAir", liveAir);
        liveAirDist = Math.max(2, Math.min(64, i(o, "liveAirDist", liveAirDist)));
        brushDoes = Math.max(0, Math.min(BRUSH_DOES.length - 1, i(o, "brushDoes", brushDoes)));
        surfaceSize = Math.max(1, Math.min(Surface.MAX_SIZE, i(o, "surfaceSize", surfaceSize)));
        surfaceMode = Math.max(0, Math.min(3, i(o, "surfaceMode", surfaceMode)));
        liveSlot = Math.max(0, Math.min(8, i(o, "liveSlot", liveSlot)));
        liveHotbar = str(o, "liveHotbar", liveHotbar);
        tooltips = b(o, "tooltips", tooltips);
        confirmDanger = b(o, "confirmDanger", confirmDanger);
    }

    /** The values the mod ships with (taken before the config is loaded). */
    private static final JsonObject DEFAULTS = toJson();

    /** Puts the given settings back to their defaults (all settings if no key is given). */
    public static void reset(String... keys) {
        if (keys.length == 0) {
            // not settings: what you chose before and that you saw the welcome window
            boolean w = welcomed, h = hinted, m = radialMoved, l = liveSeen;
            String fav = favTypes, rec = recentTypes;
            fromJson(DEFAULTS);
            welcomed = w; hinted = h; radialMoved = m; liveSeen = l; favTypes = fav; recentTypes = rec;
            return;
        }
        JsonObject cur = toJson();
        for (String k : keys) if (DEFAULTS.has(k)) cur.add(k, DEFAULTS.get(k));
        fromJson(cur);
    }

    /** True if all given settings still have their default value. */
    public static boolean isDefault(String... keys) {
        JsonObject cur = toJson();
        for (String k : keys) if (DEFAULTS.has(k) && !DEFAULTS.get(k).equals(cur.get(k))) return false;
        return true;
    }

    static float clamp(float v, float lo, float hi) { return Math.max(lo, Math.min(hi, v)); }
    static float f(JsonObject o, String k, float d) { try { return o.has(k) ? o.get(k).getAsFloat() : d; } catch (Exception e) { return d; } }
    static int i(JsonObject o, String k, int d) { try { return o.has(k) ? o.get(k).getAsInt() : d; } catch (Exception e) { return d; } }
    static double d(JsonObject o, String k, double d) { try { return o.has(k) ? o.get(k).getAsDouble() : d; } catch (Exception e) { return d; } }
    static String str(JsonObject o, String k, String d) { try { return o.has(k) ? o.get(k).getAsString() : d; } catch (Exception e) { return d; } }
    static boolean b(JsonObject o, String k, boolean d) { try { return o.has(k) ? o.get(k).getAsBoolean() : d; } catch (Exception e) { return d; } }
}
