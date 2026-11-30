package org.graalvm.polyglot;

/**
 * Compile-time stand-in for the part of Graal's polyglot API that PoxBattle calls (own code, no Graal code): the real
 * classes come from Cobblemon at runtime. Only the signatures matter; nothing of this is put into the jar.
 */
public final class Context implements AutoCloseable {
	private Context() {}

	public static Builder newBuilder(String... permittedLanguages) { throw new UnsupportedOperationException(); }

	public Value eval(String languageId, CharSequence source) { throw new UnsupportedOperationException(); }

	public Value getBindings(String languageId) { throw new UnsupportedOperationException(); }

	@Override
	public void close() {}

	public final class Builder {
		Builder() {}
		public Builder allowIO(boolean enabled) { return this; }
		public Builder allowExperimentalOptions(boolean enabled) { return this; }
		public Builder allowHostAccess(HostAccess config) { return this; }
		public Builder allowCreateThread(boolean enabled) { return this; }
		public Builder allowNativeAccess(boolean enabled) { return this; }
		public Builder allowCreateProcess(boolean enabled) { return this; }
		public Builder option(String key, String value) { return this; }
		public Context build() { throw new UnsupportedOperationException(); }
	}
}
