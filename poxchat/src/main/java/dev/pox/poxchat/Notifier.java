package dev.pox.poxchat;

import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

/**
 * Windows notifications ("toasts") while Minecraft is in the background, through the PowerShell that comes with
 * Windows (no extra library). At most one every 4 seconds; more in that time are counted into the next one.
 * Optionally the taskbar button flashes too. On other systems only the taskbar flashes.
 */
public final class Notifier {
	private Notifier() {}

	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	/** PowerShell's own app id: Windows only shows toasts of apps it knows. */
	private static final String APP_ID = "{1AC14E77-02E7-4E5D-B744-2EB1AE5198B7}\\WindowsPowerShell\\v1.0\\powershell.exe";
	private static long last;
	private static int skipped;

	public static void show(String title, String body) {
		Config c = Config.get();
		MinecraftClient mc = MinecraftClient.getInstance();
		if (c.notifyFlash) mc.execute(() -> GLFW.glfwRequestWindowAttention(mc.getWindow().getHandle()));
		// owner: the Windows pop-up (shown through PowerShell) can be switched off on its own; the taskbar flash stays
		if (!WINDOWS || !c.notifyToast) return;
		long now = System.currentTimeMillis();
		if (now - last < 4000) {
			skipped++;
			return;
		}
		last = now;
		String t = title + (skipped > 0 ? " (+" + skipped + " more)" : "");
		skipped = 0;
		String b = body == null ? "" : body.length() > 200 ? body.substring(0, 200) + "..." : body;
		Thread th = new Thread(() -> toast(t, b), "PoxChat notification");
		th.setDaemon(true);
		th.start();
	}

	private static void toast(String title, String body) {
		String xml = "<toast><visual><binding template=\"ToastGeneric\"><text>" + xml(title) + "</text><text>" + xml(body)
			+ "</text></binding></visual><audio silent=\"true\"/></toast>";
		String script = "$ErrorActionPreference='Stop';"
			+ "[Windows.UI.Notifications.ToastNotificationManager, Windows.UI.Notifications, ContentType = WindowsRuntime] > $null;"
			+ "[Windows.Data.Xml.Dom.XmlDocument, Windows.Data.Xml.Dom.XmlDocument, ContentType = WindowsRuntime] > $null;"
			+ "$x = New-Object Windows.Data.Xml.Dom.XmlDocument;"
			+ "$x.LoadXml('" + xml.replace("'", "''") + "');"
			+ "$n = [Windows.UI.Notifications.ToastNotification]::new($x);"
			+ "[Windows.UI.Notifications.ToastNotificationManager]::CreateToastNotifier('" + APP_ID + "').Show($n);";
		String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
		try {
			Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden",
				"-ExecutionPolicy", "Bypass", "-EncodedCommand", encoded).redirectErrorStream(true).start();
			p.getInputStream().readAllBytes();
			if (p.waitFor() != 0) PoxChat.LOG.warn("Windows notification failed (PowerShell exit " + p.exitValue() + ")");
		} catch (Exception e) {
			PoxChat.LOG.warn("Windows notification failed: " + e);
		}
	}

	private static String xml(String s) {
		return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
	}

	/** Test from the settings (shown even while the game is in front). */
	public static void test() {
		last = 0;
		show("PoxChat", "This is how chat notifications look.");
	}
}
