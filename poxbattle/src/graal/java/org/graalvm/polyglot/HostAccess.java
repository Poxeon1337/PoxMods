package org.graalvm.polyglot;

/** Compile-time stand-in, see {@link Context}. */
public final class HostAccess {
	private HostAccess() {}

	public static final HostAccess NONE = null;
}
