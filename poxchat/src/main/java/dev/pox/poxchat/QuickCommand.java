package dev.pox.poxchat;

/** A command button in the chat panel's side bar. */
public final class QuickCommand {
	/** Text on the button (empty: the command itself). */
	public String label = "";
	public String command = "";
	/** true: sent at once on click; false: only written into the input field (e.g. "/warp " to complete). */
	public boolean send = true;

	public QuickCommand() {}

	public QuickCommand(String label, String command, boolean send) {
		this.label = label == null ? "" : label;
		this.command = command == null ? "" : command;
		this.send = send;
	}

	public String label() {
		return label == null || label.isBlank() ? command.strip() : label.strip();
	}

	public QuickCommand copy() {
		return new QuickCommand(label, command, send);
	}
}
