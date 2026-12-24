package dev.pox.poxmon.export;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * A small Excel (.xlsx) writer of PoxMon's own (1.27.0): sheets with text and numbers, cell styles (font colour,
 * bold, fill, border, alignment), column widths, row heights, frozen header rows / columns, filter arrows, merged
 * cells and PNG pictures placed on cells. An .xlsx is a zip of XML files; this writes just the parts Excel, LibreOffice
 * and Google Sheets need. No library (the repo allows only Fabric API).
 */
final class Xlsx {

	// ------------------------------------------------------------------ styles

	/** A cell look. Colours are 0xRRGGBB (0 = none / default). align: 0 left, 1 centre, 2 right. */
	record St(int color, boolean isBold, int size, int fill, int border, int align, boolean wraps, int numFmt, boolean isItalic) {
		static St plain() {
			return new St(0, false, 0, 0, 0, 0, false, 0, false);
		}

		St color(int c) {
			return new St(c, isBold, size, fill, border, align, wraps, numFmt, isItalic);
		}

		St bold() {
			return new St(color, true, size, fill, border, align, wraps, numFmt, isItalic);
		}

		St size(int s) {
			return new St(color, isBold, s, fill, border, align, wraps, numFmt, isItalic);
		}

		St fill(int f) {
			return new St(color, isBold, size, f, border, align, wraps, numFmt, isItalic);
		}

		/** 0 none, 1 thin grey box, 2 thick line below (headers, colour = border colour). */
		St border(int b) {
			return new St(color, isBold, size, fill, b, align, wraps, numFmt, isItalic);
		}

		St center() {
			return new St(color, isBold, size, fill, border, 1, wraps, numFmt, isItalic);
		}

		St right() {
			return new St(color, isBold, size, fill, border, 2, wraps, numFmt, isItalic);
		}

		St wrap() {
			return new St(color, isBold, size, fill, border, align, true, numFmt, isItalic);
		}

		/** 0 general, 2 "0.00", 164 "0.0". */
		St num(int f) {
			return new St(color, isBold, size, fill, border, align, wraps, f, isItalic);
		}

		St italic() {
			return new St(color, isBold, size, fill, border, align, wraps, numFmt, true);
		}
	}

	private final Map<St, Integer> styles = new LinkedHashMap<>();
	/** Colour of the thick header line and the thin cell borders. */
	int lineColor = 0x3B82F6, gridColor = 0xD0D4DA;

	/** Index 0: Excel's own default look (no alignment); every look of ours gets its own index from 1 on. */
	private static final St DEFAULT = new St(-1, false, 0, 0, 0, 0, false, 0, false);

	Xlsx() {
		style(DEFAULT);
	}

	int style(St s) {
		return styles.computeIfAbsent(s, k -> styles.size());
	}

	// ------------------------------------------------------------------ pictures

	private final Map<byte[], Integer> images = new IdentityHashMap<>();
	private final List<byte[]> imageList = new ArrayList<>();

	/** Adds a PNG once (the same byte array again gives the same picture). */
	int image(byte[] png) {
		return images.computeIfAbsent(png, k -> {
			imageList.add(k);
			return imageList.size() - 1;
		});
	}

	record Pic(int row, int col, int image, int wPx, int hPx, int dxPx, int dyPx) {}

	// ------------------------------------------------------------------ sheets

	record Cell(Object value, int style) {}

	final class Sheet {
		final String name;
		int tab;
		boolean grid = true;
		int freezeRows, freezeCols;
		String filter;
		final TreeMap<Integer, TreeMap<Integer, Cell>> rows = new TreeMap<>();
		final TreeMap<Integer, Double> widths = new TreeMap<>(), heights = new TreeMap<>();
		final List<String> merges = new ArrayList<>();
		final List<Pic> pics = new ArrayList<>();

		Sheet(String name) {
			this.name = name;
		}

		/** Text, a number (Integer / Long / Float / Double) or null (empty but styled). */
		void set(int row, int col, Object value, int style) {
			rows.computeIfAbsent(row, k -> new TreeMap<>()).put(col, new Cell(value, style));
		}

		void width(int col, double chars) {
			widths.put(col, chars);
		}

		void height(int row, double points) {
			heights.put(row, points);
		}

		void merge(int r0, int c0, int r1, int c1) {
			merges.add(ref(r0, c0) + ":" + ref(r1, c1));
		}

		void pic(int row, int col, int image, int wPx, int hPx, int dxPx, int dyPx) {
			pics.add(new Pic(row, col, image, wPx, hPx, dxPx, dyPx));
		}

		int lastRow() {
			return rows.isEmpty() ? 0 : rows.lastKey();
		}

		int lastCol() {
			int m = 0;
			for (TreeMap<Integer, Cell> r : rows.values()) if (!r.isEmpty()) m = Math.max(m, r.lastKey());
			return m;
		}
	}

	private final List<Sheet> sheets = new ArrayList<>();
	private final Set<String> names = new java.util.HashSet<>();

	/** A new sheet; the name is cleaned for Excel (31 characters, no []:*?/\, unique). */
	Sheet sheet(String name) {
		String n = name.replaceAll("[\\[\\]:*?/\\\\]", " ").replace('\'', ' ').trim();
		if (n.isEmpty()) n = "Sheet";
		if (n.length() > 31) n = n.substring(0, 31).trim();
		String base = n;
		for (int i = 2; names.contains(n.toLowerCase(Locale.ROOT)); i++) {
			String suf = " (" + i + ")";
			n = (base.length() + suf.length() > 31 ? base.substring(0, 31 - suf.length()) : base) + suf;
		}
		names.add(n.toLowerCase(Locale.ROOT));
		Sheet s = new Sheet(n);
		sheets.add(s);
		return s;
	}

	// ------------------------------------------------------------------ writing

	static String col(int c) {
		StringBuilder b = new StringBuilder();
		c++;
		while (c > 0) {
			int m = (c - 1) % 26;
			b.insert(0, (char) ('A' + m));
			c = (c - 1) / 26;
		}
		return b.toString();
	}

	static String ref(int row, int col) {
		return col(col) + (row + 1);
	}

	/** XML text: escaped, characters XML does not allow removed, Minecraft colour codes dropped. */
	static String esc(String s) {
		StringBuilder b = new StringBuilder(s.length() + 8);
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			if (ch == '\u00a7' && i + 1 < s.length()) {
				i++;
				continue;
			}
			switch (ch) {
				case '&' -> b.append("&amp;");
				case '<' -> b.append("&lt;");
				case '>' -> b.append("&gt;");
				case '"' -> b.append("&quot;");
				default -> {
					if (Character.isHighSurrogate(ch)) {
						if (i + 1 < s.length() && Character.isLowSurrogate(s.charAt(i + 1))) {
							b.append(ch).append(s.charAt(++i));
						}
					} else if (Character.isLowSurrogate(ch)) {
						// lone half of a pair: left out
					} else if (ch == '\t' || ch == '\n' || ch == '\r' || ch >= 0x20 && ch != 0xFFFE && ch != 0xFFFF) b.append(ch);
				}
			}
		}
		return b.toString();
	}

	private static String argb(int rgb) {
		return String.format(Locale.ROOT, "FF%06X", rgb & 0xFFFFFF);
	}

	void write(Path out) throws IOException {
		Files.createDirectories(out.getParent());
		Path tmp = out.resolveSibling(out.getFileName() + ".part");
		try (OutputStream os = Files.newOutputStream(tmp); ZipOutputStream z = new ZipOutputStream(os, StandardCharsets.UTF_8)) {
			// shared strings, collected while the sheets are written
			Map<String, Integer> sst = new HashMap<>();
			List<String> sstList = new ArrayList<>();
			int[] sstCount = {0};
			List<String> sheetXml = new ArrayList<>();
			for (Sheet s : sheets) sheetXml.add(sheetXml(s, sheets.indexOf(s), sst, sstList, sstCount));

			put(z, "[Content_Types].xml", contentTypes());
			put(z, "_rels/.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
				+ "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
				+ "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>"
				+ "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>"
				+ "<Relationship Id=\"rId3\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties\" Target=\"docProps/app.xml\"/>"
				+ "</Relationships>");
			String now = java.time.Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString();
			put(z, "docProps/core.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
				+ "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" xmlns:dc=\"http://purl.org/dc/elements/1.1/\""
				+ " xmlns:dcterms=\"http://purl.org/dc/terms/\" xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\">"
				+ "<dc:title>PoxMon PC export</dc:title><dc:creator>PoxMon</dc:creator>"
				+ "<dcterms:created xsi:type=\"dcterms:W3CDTF\">" + now + "</dcterms:created>"
				+ "<dcterms:modified xsi:type=\"dcterms:W3CDTF\">" + now + "</dcterms:modified></cp:coreProperties>");
			put(z, "docProps/app.xml", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
				+ "<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/extended-properties\"><Application>PoxMon</Application></Properties>");
			put(z, "xl/workbook.xml", workbook());
			put(z, "xl/_rels/workbook.xml.rels", workbookRels());
			put(z, "xl/styles.xml", stylesXml());
			StringBuilder ss = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<sst xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" count=\"")
				.append(sstCount[0]).append("\" uniqueCount=\"").append(sstList.size()).append("\">");
			for (String s : sstList) ss.append("<si><t xml:space=\"preserve\">").append(esc(s)).append("</t></si>");
			put(z, "xl/sharedStrings.xml", ss.append("</sst>").toString());
			int drawing = 0;
			for (int i = 0; i < sheets.size(); i++) {
				Sheet s = sheets.get(i);
				put(z, "xl/worksheets/sheet" + (i + 1) + ".xml", sheetXml.get(i));
				if (s.pics.isEmpty()) continue;
				drawing++;
				put(z, "xl/worksheets/_rels/sheet" + (i + 1) + ".xml.rels", "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
					+ "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
					+ "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing\" Target=\"../drawings/drawing" + drawing + ".xml\"/>"
					+ "</Relationships>");
				drawingParts(z, s, drawing);
			}
			for (int i = 0; i < imageList.size(); i++) {
				z.putNextEntry(new ZipEntry("xl/media/image" + (i + 1) + ".png"));
				z.write(imageList.get(i));
				z.closeEntry();
			}
		}
		Files.move(tmp, out, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
	}

	private static void put(ZipOutputStream z, String name, String xml) throws IOException {
		z.putNextEntry(new ZipEntry(name));
		z.write(xml.getBytes(StandardCharsets.UTF_8));
		z.closeEntry();
	}

	private String contentTypes() {
		StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
			+ "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
			+ "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>"
			+ "<Default Extension=\"xml\" ContentType=\"application/xml\"/>"
			+ "<Default Extension=\"png\" ContentType=\"image/png\"/>"
			+ "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
			+ "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>"
			+ "<Override PartName=\"/xl/sharedStrings.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml\"/>"
			+ "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>"
			+ "<Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/>");
		int d = 0;
		for (int i = 0; i < sheets.size(); i++) {
			b.append("<Override PartName=\"/xl/worksheets/sheet").append(i + 1)
				.append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>");
			if (!sheets.get(i).pics.isEmpty()) b.append("<Override PartName=\"/xl/drawings/drawing").append(++d)
				.append(".xml\" ContentType=\"application/vnd.openxmlformats-officedocument.drawing+xml\"/>");
		}
		return b.append("</Types>").toString();
	}

	private String workbook() {
		StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
			+ "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
			+ "<bookViews><workbookView activeTab=\"0\"/></bookViews><sheets>");
		for (int i = 0; i < sheets.size(); i++)
			b.append("<sheet name=\"").append(esc(sheets.get(i).name)).append("\" sheetId=\"").append(i + 1).append("\" r:id=\"rId").append(i + 1).append("\"/>");
		b.append("</sheets>");
		StringBuilder dn = new StringBuilder();
		for (int i = 0; i < sheets.size(); i++) {
			Sheet s = sheets.get(i);
			if (s.filter == null) continue;
			String[] p = s.filter.split(":");
			dn.append("<definedName name=\"_xlnm._FilterDatabase\" localSheetId=\"").append(i).append("\" hidden=\"1\">'")
				.append(esc(s.name.replace("'", "''"))).append("'!").append(abs(p[0])).append(':').append(abs(p[1])).append("</definedName>");
		}
		if (dn.length() > 0) b.append("<definedNames>").append(dn).append("</definedNames>");
		return b.append("</workbook>").toString();
	}

	private static String abs(String ref) {
		int i = 0;
		while (i < ref.length() && Character.isLetter(ref.charAt(i))) i++;
		return "$" + ref.substring(0, i) + "$" + ref.substring(i);
	}

	private String workbookRels() {
		StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
			+ "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
		for (int i = 0; i < sheets.size(); i++)
			b.append("<Relationship Id=\"rId").append(i + 1).append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet")
				.append(i + 1).append(".xml\"/>");
		int n = sheets.size();
		b.append("<Relationship Id=\"rId").append(n + 1).append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>");
		b.append("<Relationship Id=\"rId").append(n + 2).append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings\" Target=\"sharedStrings.xml\"/>");
		return b.append("</Relationships>").toString();
	}

	private String stylesXml() {
		// fonts, fills and borders each kept once
		Map<String, Integer> fonts = new LinkedHashMap<>(), fills = new LinkedHashMap<>(), borders = new LinkedHashMap<>();
		fonts.put("<font><sz val=\"11\"/><color rgb=\"FF1F2227\"/><name val=\"Calibri\"/><family val=\"2\"/></font>", 0);
		fills.put("<fill><patternFill patternType=\"none\"/></fill>", 0);
		fills.put("<fill><patternFill patternType=\"gray125\"/></fill>", 1);
		borders.put("<border><left/><right/><top/><bottom/><diagonal/></border>", 0);
		StringBuilder xfs = new StringBuilder();
		for (St s : styles.keySet()) {
			if (s == DEFAULT) {
				xfs.append("<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>");
				continue;
			}
			String font = "<font>" + (s.isBold ? "<b/>" : "") + (s.isItalic ? "<i/>" : "") + "<sz val=\"" + (s.size > 0 ? s.size : 11) + "\"/><color rgb=\""
				+ (s.color != 0 ? argb(s.color) : "FF1F2227") + "\"/><name val=\"Calibri\"/><family val=\"2\"/></font>";
			int fo = fonts.computeIfAbsent(font, k -> fonts.size());
			int fi = 0;
			if (s.fill != 0) {
				String fill = "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"" + argb(s.fill) + "\"/><bgColor indexed=\"64\"/></patternFill></fill>";
				fi = fills.computeIfAbsent(fill, k -> fills.size());
			}
			int bo = 0;
			if (s.border == 1) {
				String c = "<color rgb=\"" + argb(gridColor) + "\"/>";
				String bd = "<border><left style=\"thin\">" + c + "</left><right style=\"thin\">" + c + "</right><top style=\"thin\">" + c
					+ "</top><bottom style=\"thin\">" + c + "</bottom><diagonal/></border>";
				bo = borders.computeIfAbsent(bd, k -> borders.size());
			} else if (s.border == 2) {
				String bd = "<border><left/><right/><top/><bottom style=\"medium\"><color rgb=\"" + argb(lineColor) + "\"/></bottom><diagonal/></border>";
				bo = borders.computeIfAbsent(bd, k -> borders.size());
			}
			xfs.append("<xf numFmtId=\"").append(s.numFmt).append("\" fontId=\"").append(fo).append("\" fillId=\"").append(fi).append("\" borderId=\"").append(bo)
				.append("\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\"")
				.append(s.numFmt != 0 ? " applyNumberFormat=\"1\"" : "").append("><alignment vertical=\"center\"")
				.append(s.align == 1 ? " horizontal=\"center\"" : s.align == 2 ? " horizontal=\"right\"" : "")
				.append(s.wraps ? " wrapText=\"1\"" : "").append("/></xf>");
		}
		StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
			+ "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
			+ "<numFmts count=\"1\"><numFmt numFmtId=\"164\" formatCode=\"0.0\"/></numFmts>");
		b.append("<fonts count=\"").append(fonts.size()).append("\">");
		fonts.keySet().forEach(b::append);
		b.append("</fonts><fills count=\"").append(fills.size()).append("\">");
		fills.keySet().forEach(b::append);
		b.append("</fills><borders count=\"").append(borders.size()).append("\">");
		borders.keySet().forEach(b::append);
		b.append("</borders><cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>");
		b.append("<cellXfs count=\"").append(styles.size()).append("\">").append(xfs).append("</cellXfs>");
		b.append("<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>");
		return b.toString();
	}

	private String sheetXml(Sheet s, int index, Map<String, Integer> sst, List<String> sstList, int[] sstCount) {
		StringBuilder b = new StringBuilder(64 * 1024);
		b.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
			+ " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">");
		if (s.tab != 0) b.append("<sheetPr><tabColor rgb=\"").append(argb(s.tab)).append("\"/></sheetPr>");
		b.append("<dimension ref=\"A1:").append(ref(Math.max(0, s.lastRow()), Math.max(0, s.lastCol()))).append("\"/>");
		b.append("<sheetViews><sheetView workbookViewId=\"0\"").append(index == 0 ? " tabSelected=\"1\"" : "").append(s.grid ? "" : " showGridLines=\"0\"").append(">");
		if (s.freezeRows > 0 || s.freezeCols > 0) {
			String pane = s.freezeRows > 0 && s.freezeCols > 0 ? "bottomRight" : s.freezeRows > 0 ? "bottomLeft" : "topRight";
			b.append("<pane");
			if (s.freezeCols > 0) b.append(" xSplit=\"").append(s.freezeCols).append('"');
			if (s.freezeRows > 0) b.append(" ySplit=\"").append(s.freezeRows).append('"');
			b.append(" topLeftCell=\"").append(ref(s.freezeRows, s.freezeCols)).append("\" activePane=\"").append(pane).append("\" state=\"frozen\"/>");
			b.append("<selection pane=\"").append(pane).append("\"/>");
		}
		b.append("</sheetView></sheetViews><sheetFormatPr defaultRowHeight=\"15\"/>");
		if (!s.widths.isEmpty()) {
			b.append("<cols>");
			for (var e : s.widths.entrySet())
				b.append("<col min=\"").append(e.getKey() + 1).append("\" max=\"").append(e.getKey() + 1).append("\" width=\"")
					.append(String.format(Locale.ROOT, "%.2f", e.getValue())).append("\" customWidth=\"1\"/>");
			b.append("</cols>");
		}
		b.append("<sheetData>");
		Set<Integer> rowNums = new LinkedHashSet<>(new java.util.TreeSet<>(s.rows.keySet()));
		rowNums.addAll(s.heights.keySet());
		for (int r : new java.util.TreeSet<>(rowNums)) {
			b.append("<row r=\"").append(r + 1).append('"');
			Double ht = s.heights.get(r);
			if (ht != null) b.append(" ht=\"").append(String.format(Locale.ROOT, "%.2f", ht)).append("\" customHeight=\"1\"");
			b.append('>');
			TreeMap<Integer, Cell> cells = s.rows.get(r);
			if (cells != null) for (var e : cells.entrySet()) {
				Cell c = e.getValue();
				b.append("<c r=\"").append(ref(r, e.getKey())).append('"');
				if (c.style != 0) b.append(" s=\"").append(c.style).append('"');
				Object v = c.value;
				if (v == null || v instanceof String str && str.isEmpty()) {
					b.append("/>");
				} else if (v instanceof Number n) {
					double d = n.doubleValue();
					if (Double.isNaN(d) || Double.isInfinite(d)) b.append("/>");
					else if (n instanceof Integer || n instanceof Long || d == Math.rint(d) && Math.abs(d) < 1e15)
						b.append("><v>").append((long) d).append("</v></c>");
					else b.append("><v>").append(String.format(Locale.ROOT, "%.4f", d)).append("</v></c>");
				} else {
					String str = String.valueOf(v);
					if (str.length() > 32000) str = str.substring(0, 32000);
					String key = str;
					Integer id = sst.get(key);
					if (id == null) {
						id = sstList.size();
						sst.put(key, id);
						sstList.add(key);
					}
					sstCount[0]++;
					b.append(" t=\"s\"><v>").append(id).append("</v></c>");
				}
			}
			b.append("</row>");
		}
		b.append("</sheetData>");
		if (s.filter != null) b.append("<autoFilter ref=\"").append(s.filter).append("\"/>");
		if (!s.merges.isEmpty()) {
			b.append("<mergeCells count=\"").append(s.merges.size()).append("\">");
			for (String m : s.merges) b.append("<mergeCell ref=\"").append(m).append("\"/>");
			b.append("</mergeCells>");
		}
		b.append("<pageMargins left=\"0.5\" right=\"0.5\" top=\"0.6\" bottom=\"0.6\" header=\"0.3\" footer=\"0.3\"/>");
		if (!s.pics.isEmpty()) b.append("<drawing r:id=\"rId1\"/>");
		return b.append("</worksheet>").toString();
	}

	/** The drawing of one sheet: every picture placed on its cell (top-left corner + offset, fixed size). */
	private void drawingParts(ZipOutputStream z, Sheet s, int n) throws IOException {
		Map<Integer, Integer> rel = new LinkedHashMap<>(); // image -> rId number
		StringBuilder b = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
			+ "<xdr:wsDr xmlns:xdr=\"http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing\""
			+ " xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\""
			+ " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">");
		int id = 1;
		final long EMU = 9525; // per pixel
		for (Pic p : s.pics) {
			int r = rel.computeIfAbsent(p.image, k -> rel.size() + 1);
			id++;
			b.append("<xdr:oneCellAnchor><xdr:from><xdr:col>").append(p.col).append("</xdr:col><xdr:colOff>").append(p.dxPx * EMU)
				.append("</xdr:colOff><xdr:row>").append(p.row).append("</xdr:row><xdr:rowOff>").append(p.dyPx * EMU).append("</xdr:rowOff></xdr:from>")
				.append("<xdr:ext cx=\"").append(p.wPx * EMU).append("\" cy=\"").append(p.hPx * EMU).append("\"/>")
				.append("<xdr:pic><xdr:nvPicPr><xdr:cNvPr id=\"").append(id).append("\" name=\"Picture ").append(id - 1).append("\"/>")
				.append("<xdr:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></xdr:cNvPicPr></xdr:nvPicPr>")
				.append("<xdr:blipFill><a:blip r:embed=\"rId").append(r).append("\"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill>")
				.append("<xdr:spPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"").append(p.wPx * EMU).append("\" cy=\"").append(p.hPx * EMU)
				.append("\"/></a:xfrm><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></xdr:spPr></xdr:pic><xdr:clientData/></xdr:oneCellAnchor>");
		}
		put(z, "xl/drawings/drawing" + n + ".xml", b.append("</xdr:wsDr>").toString());
		StringBuilder rels = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
			+ "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">");
		for (var e : rel.entrySet())
			rels.append("<Relationship Id=\"rId").append(e.getValue()).append("\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/image")
				.append(e.getKey() + 1).append(".png\"/>");
		put(z, "xl/drawings/_rels/drawing" + n + ".xml.rels", rels.append("</Relationships>").toString());
	}
}
