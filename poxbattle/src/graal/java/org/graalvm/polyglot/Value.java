package org.graalvm.polyglot;

/** Compile-time stand-in, see {@link Context}. */
public final class Value {
	private Value() {}

	public Value getMember(String identifier) { throw new UnsupportedOperationException(); }
	public Value execute(Object... arguments) { throw new UnsupportedOperationException(); }
	public boolean canExecute() { return false; }
	public boolean isNull() { return true; }
	public boolean isString() { return false; }
	public String asString() { throw new UnsupportedOperationException(); }
	@Override
	public String toString() { throw new UnsupportedOperationException(); }
}
