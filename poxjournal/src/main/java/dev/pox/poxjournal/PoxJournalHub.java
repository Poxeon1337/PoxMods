package dev.pox.poxjournal;

import dev.pox.poxjournal.book.BookScreen;
import dev.pox.poxjournal.core.PoxEntrypoint;
import dev.pox.poxjournal.core.PoxEntry;
import dev.pox.poxjournal.core.PoxHub;

import java.time.LocalDate;

/** PoxJournal tile in the mod list: opens the journal, the gear opens the settings. Status: entries today. */
public final class PoxJournalHub implements PoxEntrypoint {
	@Override
	public void registerPox(PoxHub hub) {
		hub.add(PoxEntry.of("poxjournal", "PoxJournal")
			.description("Diary of this world: deaths, finds, places, Pokémon, builds, pictures")
			.iconImage(PoxJournalHub.class, "/assets/poxjournal/textures/gui/hub.png").color(PoxJournal.COLOR)
			.opens(parent -> new BookScreen(parent, false))
			.settings(parent -> new BookScreen(parent, true))
			.status(() -> {
				if (!Store.loaded()) return "Not in a world";
				int n = Store.of(LocalDate.now()).size();
				return n + (n == 1 ? " entry" : " entries") + " today";
			}));
	}
}
