package dev.pox.poxchat;

import dev.pox.poxchat.screen.HistoryScreen;
import dev.pox.poxchat.screen.SettingsScreen;
import dev.pox.poxchat.core.PoxEntrypoint;
import dev.pox.poxchat.core.PoxEntry;
import dev.pox.poxchat.core.PoxHub;

/** PoxChat tile in the mod list: opens the chat history, the gear opens the settings. */
public final class PoxChatHub implements PoxEntrypoint {
	@Override
	public void registerPox(PoxHub hub) {
		hub.add(PoxEntry.of("poxchat", "PoxChat")
			.description("Chat tabs, highlights, history and notifications")
			.iconImage(PoxChatHub.class, "/assets/poxchat/textures/gui/hub.png").color(0xE879F9)
			.opens(HistoryScreen::new)
			.settings(SettingsScreen::new)
			.status(PoxChatHub::status));
	}

	/** "Tab: Party - 3 unread" (null = description). */
	private static String status() {
		if (!Config.get().tabs) return null;
		String tab = Config.get().activeTab;
		int unread = ChatLogic.totalUnread();
		if (ChatTab.ALL.equals(tab) && unread == 0) return null;
		return "Tab: " + tab + (unread > 0 ? " - " + unread + " unread" : "");
	}
}
