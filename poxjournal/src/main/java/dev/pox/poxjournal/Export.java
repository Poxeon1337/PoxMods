package dev.pox.poxjournal;

import dev.pox.poxjournal.book.Pages;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The whole journal written out for keeping: config/poxjournal/export/&lt;world&gt;/journal.html (the book's fonts,
 * old paper, pictures, the sketches as drawings) and journal.pdf (A5 pages, plain fonts, the pictures).
 */
public final class Export {
	private Export() {}

	public static Path folder(String key) {
		return FabricLoader.getInstance().getConfigDir().resolve("poxjournal").resolve("export").resolve(key);
	}

	/** Writes both files; returns the folder (null when there is nothing to write). */
	public static Path run() throws Exception {
		if (!Store.loaded()) return null;
		Store.Data d = Store.data();
		Path dir = folder(Store.key());
		Files.createDirectories(dir.resolve("pictures"));
		Files.createDirectories(dir.resolve("fonts"));
		List<LocalDate> days = Store.days();
		Collections.reverse(days); // oldest first
		File shots = new File(MinecraftClient.getInstance().runDirectory, "screenshots");
		// pictures next to the files
		for (Entry e : d.entries) {
			if (e.file == null || e.file.contains("/") || e.file.contains("\\") || e.file.contains("..")) continue;
			File f = new File(shots, e.file);
			if (f.isFile()) Files.copy(f.toPath(), dir.resolve("pictures").resolve(e.file), StandardCopyOption.REPLACE_EXISTING);
		}
		for (String font : new String[] {"fell.ttf", "fell_italic.ttf", "fell_sc.ttf", "hand.ttf"}) {
			try (InputStream in = Export.class.getResourceAsStream("/assets/poxjournal/font/" + font)) {
				if (in != null) Files.copy(in, dir.resolve("fonts").resolve(font), StandardCopyOption.REPLACE_EXISTING);
			}
		}
		Files.writeString(dir.resolve("journal.html"), html(d, days), StandardCharsets.UTF_8);
		Files.write(dir.resolve("journal.pdf"), pdf(d, days, shots));
		return dir;
	}

	private static String title(Store.Data d) {
		return d.name == null || d.name.isEmpty() ? "this world" : d.name;
	}

	static String dayHead(LocalDate day) {
		return day.getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + ", " + day.getDayOfMonth() + " "
			+ day.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + day.getYear();
	}

	private static List<Entry> entries(LocalDate day) {
		List<Entry> es = new ArrayList<>(Store.of(day));
		es.sort((x, z) -> x.pinned != z.pinned ? (x.pinned ? -1 : 1) : Long.compare(x.time, z.time));
		return es;
	}

	// ------------------------------------------------------------------ HTML

	private static String esc(String s) {
		if (s == null) return "";
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("\n", "<br>");
	}

	private static final Map<Kind, String> SIGN = Map.of(Kind.DEATH, "✝", Kind.FIND, "◆", Kind.PLACE, "✦", Kind.POKEMON, "◉",
		Kind.BUILD, "⌂", Kind.PICTURE, "▣", Kind.ADVANCEMENT, "★", Kind.NOTE, "✎");

	private static String html(Store.Data d, List<LocalDate> days) {
		StringBuilder b = new StringBuilder();
		String owner = MinecraftClient.getInstance().getSession().getUsername();
		b.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\"><title>Journal of ").append(esc(title(d))).append("</title><style>\n");
		b.append("@font-face{font-family:Fell;src:url(fonts/fell.ttf)}@font-face{font-family:FellI;src:url(fonts/fell_italic.ttf)}")
			.append("@font-face{font-family:FellSC;src:url(fonts/fell_sc.ttf)}@font-face{font-family:Hand;src:url(fonts/hand.ttf)}\n")
			.append("body{margin:0;background:#3a2414;font-family:Fell,Georgia,serif;color:#3b2716}")
			.append(".page{max-width:760px;margin:24px auto;padding:42px 56px;background:#e8d3a2;background-image:radial-gradient(circle at 30% 20%,#efdcae,#d9bd85 90%);")
			.append("box-shadow:0 6px 30px #000a;border-radius:4px}h1{font-family:FellSC,serif;font-size:42px;text-align:center;margin:0}")
			.append(".sub{font-family:FellI,serif;color:#7a5f42;text-align:center}.day{margin-top:34px;border-bottom:1px solid #7a5f4255;padding-bottom:4px}")
			.append(".day h2{font-family:FellSC,serif;margin:0;font-weight:normal}.day .name{font-family:Hand,cursive;color:#2f3f6b;font-size:26px}")
			.append(".facts{font-family:FellI,serif;color:#7a5f42;font-size:14px}.e{display:flex;gap:10px;margin:6px 0}.t{width:44px;color:#7a5f42;font-size:13px;padding-top:3px}")
			.append(".s{width:16px}.note{font-family:Hand,cursive;color:#2f3f6b;font-size:19px}.det{font-family:FellI,serif;color:#7a5f42;font-size:13px}")
			.append(".lost{font-family:FellI,serif;color:#7a1f1a;font-size:13px}img{max-width:420px;border:6px solid #f8f0dc;box-shadow:0 2px 8px #0005;transform:rotate(-1deg);margin:6px 0}")
			.append(".chapter{text-align:center;margin:48px 0 10px;font-family:FellSC,serif;font-size:28px}.chapter i{display:block;font-family:Hand,cursive;color:#2f3f6b;font-size:24px}")
			.append("svg{display:block;margin:8px 0;max-width:100%}</style></head><body><div class=\"page\">\n");
		b.append("<p class=\"sub\">This journal belongs to</p><p style=\"text-align:center;font-family:Hand,cursive;color:#2f3f6b;font-size:30px;margin:0\">")
			.append(esc(owner)).append("</p><h1>Journal</h1><p class=\"sub\">~ of ~</p><h1 style=\"font-size:30px\">").append(esc(title(d))).append("</h1>");
		b.append("<p class=\"sub\">").append(d.entries.size()).append(" entries</p>\n");
		String lastWeek = null;
		int chapter = 0;
		for (LocalDate day : days) {
			String wk = Pages.weekKey(day);
			if (!wk.equals(lastWeek)) {
				chapter++;
				b.append("<div class=\"chapter\">Chapter ").append(chapter);
				String nm = d.chapters.get(wk);
				if (nm != null && !nm.isEmpty()) b.append("<i>").append(esc(nm)).append("</i>");
				b.append("</div>\n");
				lastWeek = wk;
			}
			if (d.torn.contains(day.toString())) {
				b.append("<div class=\"day\"><h2>").append(esc(dayHead(day))).append("</h2><p class=\"facts\">(torn out)</p></div>\n");
				continue;
			}
			Store.Day info = Store.dayOrNull(day);
			b.append("<div class=\"day\">");
			if (info != null && !info.name.isEmpty()) b.append("<div class=\"name\">").append(esc(info.name)).append("</div>");
			b.append("<h2>").append(esc(dayHead(day))).append("</h2>");
			String facts = info == null ? "" : Pages.dayFacts(info);
			int played = Store.played(day);
			if (played >= 60) facts = played / 3600 + " h " + played / 60 % 60 + " min played" + (facts.isEmpty() ? "" : " · " + facts);
			if (!facts.isEmpty()) b.append("<div class=\"facts\">").append(esc(facts)).append("</div>");
			b.append("</div>\n");
			for (Entry e : entries(day)) {
				b.append("<div class=\"e\"><div class=\"t\">").append(e.local().format(DateTimeFormatter.ofPattern("HH:mm"))).append("</div>");
				b.append("<div class=\"s\" style=\"color:#").append(String.format("%06X", Pages.ink(e.kind()) & 0xFFFFFF)).append("\">")
					.append(SIGN.getOrDefault(e.kind(), "·")).append("</div><div>");
				boolean own = e.kind() == Kind.NOTE && e.manual;
				b.append(own ? "<span class=\"note\">" : "<span>").append(esc(e.title)).append("</span>");
				if (e.pinned) b.append(" 📌");
				if (!e.detail.isEmpty() && !own) b.append("<div class=\"det\">").append(esc(e.detail)).append("</div>");
				if (e.hasPos()) b.append("<div class=\"det\">").append(esc(Names.dimension(e.dim) + " · " + e.x + " / " + e.y + " / " + e.z)).append("</div>");
				if (!e.lost.isEmpty()) b.append("<div class=\"lost\">Lost: ").append(esc(String.join(", ", e.lost))).append("</div>");
				if (!e.note.isEmpty()) b.append("<div class=\"note\">").append(esc(e.note)).append("</div>");
				if (!e.tags.isEmpty()) b.append("<div class=\"det\">#").append(esc(String.join(" #", e.tags))).append("</div>");
				if (e.file != null && e.kind() == Kind.PICTURE) b.append("<img src=\"pictures/").append(esc(e.file)).append("\" alt=\"\">");
				b.append("</div></div>\n");
			}
			// the sketches of this day's pages, as drawings
			for (Map.Entry<String, List<Store.Stroke>> sk : d.drawings.entrySet()) {
				if (!sk.getKey().startsWith("day:" + day + "#") || sk.getValue().isEmpty()) continue;
				b.append("<svg viewBox=\"0 0 200 283\" width=\"300\" style=\"background:#00000008\">");
				for (Store.Stroke st : sk.getValue()) {
					String col = switch (st.tool) {
						case "ink" -> "#3b2716";
						case "blue" -> "#2f3f6b";
						case "red" -> "#7a1f1a";
						default -> "#5e5850";
					};
					b.append("<polyline fill=\"none\" stroke=\"").append(col).append("\" stroke-width=\"").append(st.width).append("\" stroke-linecap=\"round\" points=\"");
					for (int i = 0; i + 1 < st.pts.size(); i += 2) b.append(st.pts.get(i)).append(',').append(st.pts.get(i + 1)).append(' ');
					b.append("\"/>");
				}
				b.append("</svg>\n");
			}
		}
		b.append("</div></body></html>\n");
		return b.toString();
	}


	// ------------------------------------------------------------------ PDF (written by hand: A5, standard fonts, JPEG pictures)

	private static final float PW = 420, PH = 595, M = 44;

	/** One PDF page being written: its drawing commands and the pictures it uses. */
	private static final class PdfPage {
		final StringBuilder ops = new StringBuilder();
		final List<Integer> images = new ArrayList<>();
	}

	private static final class Pdf {
		final List<PdfPage> pages = new ArrayList<>();
		final List<byte[]> jpgs = new ArrayList<>();
		final List<int[]> sizes = new ArrayList<>();
		PdfPage page;
		float y;

		void newPage() {
			page = new PdfPage();
			pages.add(page);
			// old paper
			page.ops.append("0.91 0.83 0.64 rg 0 0 ").append(PW).append(' ').append(PH).append(" re f\n");
			y = PH - M;
		}

		void need(float h) {
			if (page == null || y - h < M) newPage();
		}

		/** font: F1 Times, F2 Times italic, F3 Times bold. */
		void text(String s, String font, float size, float x, float r, float g, float b) {
			page.ops.append(String.format(Locale.ROOT, "BT %.3f %.3f %.3f rg /%s %.1f Tf %.1f %.1f Td (%s) Tj ET\n", r, g, b, font, size, x, y, pdfText(s)));
		}

		void line(String s, String font, float size, float indent, float[] rgb) {
			for (String l : wrap(s, size, PW - 2 * M - indent)) {
				need(size + 3);
				y -= size + 3;
				text(l, font, size, M + indent, rgb[0], rgb[1], rgb[2]);
			}
		}

		void image(byte[] jpg, int w, int h) {
			float maxW = PW - 2 * M - 20, dw = Math.min(maxW, w), dh = dw * h / w;
			if (dh > 220) {
				dh = 220;
				dw = dh * w / h;
			}
			need(dh + 14);
			y -= dh + 8;
			int idx = jpgs.size();
			jpgs.add(jpg);
			sizes.add(new int[] {w, h});
			page.images.add(idx);
			// a white photo border, then the picture
			page.ops.append(String.format(Locale.ROOT, "0.97 0.94 0.86 rg %.1f %.1f %.1f %.1f re f\n", M + 20 - 4, y - 4, dw + 8, dh + 8));
			page.ops.append(String.format(Locale.ROOT, "q %.1f 0 0 %.1f %.1f %.1f cm /Im%d Do Q\n", dw, dh, M + 20, y, idx));
			y -= 6;
		}
	}

	/** Rough widths of Times (enough to break lines). */
	private static List<String> wrap(String s, float size, float w) {
		List<String> out = new ArrayList<>();
		for (String para : s.split("\n")) {
			StringBuilder line = new StringBuilder();
			for (String word : para.split(" ")) {
				String t = line.isEmpty() ? word : line + " " + word;
				if (t.length() * size * 0.47f > w && !line.isEmpty()) {
					out.add(line.toString());
					line = new StringBuilder(word);
				} else line = new StringBuilder(t);
			}
			out.add(line.toString());
		}
		return out;
	}

	/** Text for a PDF string in WinAnsi (Latin-1 plus quotes, dashes, the bullet); other letters become "?". */
	private static String pdfText(String s) {
		StringBuilder b = new StringBuilder();
		for (char c : s.toCharArray()) {
			int code = switch (c) {
				case '“' -> 0x93;
				case '”' -> 0x94;
				case '‘' -> 0x91;
				case '’' -> 0x92;
				case '–' -> 0x96;
				case '—' -> 0x97;
				case '…' -> 0x85;
				case '•' -> 0x95;
				default -> c < 256 ? c : '?';
			};
			if (code == '(' || code == ')' || code == '\\') b.append('\\').append((char) code);
			else if (code < 32) b.append(' ');
			else if (code > 126) b.append(String.format("\\%03o", code));
			else b.append((char) code);
		}
		return b.toString();
	}

	private static byte[] jpeg(File f) {
		try {
			BufferedImage src = ImageIO.read(f);
			if (src == null) return null;
			int w = Math.min(900, src.getWidth()), h = src.getHeight() * w / src.getWidth();
			BufferedImage dst = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
			Graphics2D gr = dst.createGraphics();
			gr.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			gr.drawImage(src, 0, 0, w, h, null);
			gr.dispose();
			ByteArrayOutputStream out = new ByteArrayOutputStream();
			ImageIO.write(dst, "jpg", out);
			return out.toByteArray();
		} catch (Exception e) {
			return null;
		}
	}

	private static byte[] pdf(Store.Data d, List<LocalDate> days, File shots) throws Exception {
		Pdf p = new Pdf();
		float[] ink = {0.23f, 0.15f, 0.09f}, faded = {0.48f, 0.37f, 0.26f}, blue = {0.18f, 0.25f, 0.42f}, red = {0.48f, 0.12f, 0.1f};
		p.newPage();
		p.y = PH * 0.62f;
		p.text("This journal belongs to " + MinecraftClient.getInstance().getSession().getUsername(), "F2", 12, M, faded[0], faded[1], faded[2]);
		p.y -= 46;
		p.text("Journal of " + title(d), "F3", 26, M, ink[0], ink[1], ink[2]);
		p.y -= 22;
		p.text(d.entries.size() + " entries", "F2", 12, M, faded[0], faded[1], faded[2]);
		String lastWeek = null;
		int chapter = 0;
		for (LocalDate day : days) {
			String wk = Pages.weekKey(day);
			if (!wk.equals(lastWeek)) {
				chapter++;
				lastWeek = wk;
				p.newPage();
				String nm = d.chapters.getOrDefault(wk, "");
				p.line("Chapter " + chapter + (nm.isEmpty() ? "" : ": " + nm), "F3", 18, 0, ink);
				p.y -= 6;
			}
			// the day's name, date and first lines stay together
			p.need(80);
			p.y -= 10;
			Store.Day info = Store.dayOrNull(day);
			if (info != null && !info.name.isEmpty()) p.line(info.name, "F2", 15, 0, blue);
			p.line(dayHead(day), "F3", 14, 0, ink);
			if (d.torn.contains(day.toString())) {
				p.line("(torn out)", "F2", 10, 0, faded);
				continue;
			}
			String facts = info == null ? "" : Pages.dayFacts(info);
			if (!facts.isEmpty()) p.line(facts, "F2", 10, 0, faded);
			for (Entry e : entries(day)) {
				String time = e.local().format(DateTimeFormatter.ofPattern("HH:mm"));
				boolean own = e.kind() == Kind.NOTE && e.manual;
				p.line(time + "   " + e.title, own ? "F2" : "F1", 11, 0, own ? blue : ink);
				if (e.hasPos()) p.line(Names.dimension(e.dim) + " · " + e.x + " / " + e.y + " / " + e.z, "F2", 9, 34, faded);
				if (!e.lost.isEmpty()) p.line("Lost: " + String.join(", ", e.lost), "F2", 9, 34, red);
				if (!e.note.isEmpty()) p.line(e.note, "F2", 11, 34, blue);
				if (e.file != null && e.kind() == Kind.PICTURE && !e.file.contains("/") && !e.file.contains("..")) {
					File f = new File(shots, e.file);
					byte[] jpg = f.isFile() ? jpeg(f) : null;
					if (jpg != null) {
						BufferedImage im = ImageIO.read(new java.io.ByteArrayInputStream(jpg));
						p.image(jpg, im.getWidth(), im.getHeight());
					}
				}
			}
		}
		// write the file: catalog, pages, fonts, pictures, contents
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		List<Integer> offsets = new ArrayList<>();
		int nPages = p.pages.size(), nImg = p.jpgs.size();
		// objects: 1 catalog, 2 pages, 3-5 fonts, then per picture 1, per page 2 (page + content)
		int firstImg = 6, firstPage = firstImg + nImg;
		int total = firstPage + nPages * 2 - 1;
		write(out, "%PDF-1.4\n%âãÏÓ\n");
		offsets.add(out.size());
		write(out, "1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj\n");
		offsets.add(out.size());
		StringBuilder kids = new StringBuilder();
		for (int i = 0; i < nPages; i++) kids.append(firstPage + i * 2).append(" 0 R ");
		write(out, "2 0 obj << /Type /Pages /Count " + nPages + " /Kids [" + kids + "] >> endobj\n");
		String[] fonts = {"Times-Roman", "Times-Italic", "Times-Bold"};
		for (int i = 0; i < 3; i++) {
			offsets.add(out.size());
			write(out, (3 + i) + " 0 obj << /Type /Font /Subtype /Type1 /BaseFont /" + fonts[i] + " /Encoding /WinAnsiEncoding >> endobj\n");
		}
		for (int i = 0; i < nImg; i++) {
			offsets.add(out.size());
			byte[] jpg = p.jpgs.get(i);
			int[] sz = p.sizes.get(i);
			write(out, (firstImg + i) + " 0 obj << /Type /XObject /Subtype /Image /Width " + sz[0] + " /Height " + sz[1]
				+ " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length " + jpg.length + " >> stream\n");
			out.write(jpg);
			write(out, "\nendstream endobj\n");
		}
		for (int i = 0; i < nPages; i++) {
			PdfPage pg = p.pages.get(i);
			int pageObj = firstPage + i * 2, contObj = pageObj + 1;
			StringBuilder xo = new StringBuilder();
			for (int im : pg.images) xo.append("/Im").append(im).append(' ').append(firstImg + im).append(" 0 R ");
			offsets.add(out.size());
			write(out, pageObj + " 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 " + (int) PW + " " + (int) PH + "] /Resources << /Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R >>"
				+ (xo.isEmpty() ? "" : " /XObject << " + xo + ">>") + " >> /Contents " + contObj + " 0 R >> endobj\n");
			byte[] content = pg.ops.toString().getBytes(StandardCharsets.ISO_8859_1);
			offsets.add(out.size());
			write(out, contObj + " 0 obj << /Length " + content.length + " >> stream\n");
			out.write(content);
			write(out, "\nendstream endobj\n");
		}
		int xref = out.size();
		StringBuilder x = new StringBuilder("xref\n0 " + (total + 1) + "\n0000000000 65535 f \n");
		for (int off : offsets) x.append(String.format("%010d 00000 n \n", off));
		x.append("trailer << /Size ").append(total + 1).append(" /Root 1 0 R >>\nstartxref\n").append(xref).append("\n%%EOF\n");
		write(out, x.toString());
		return out.toByteArray();
	}

	private static void write(ByteArrayOutputStream out, String s) {
		byte[] b = s.getBytes(StandardCharsets.ISO_8859_1);
		out.write(b, 0, b.length);
	}
}
