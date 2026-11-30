package dev.pox.poxhotbar;

import dev.pox.poxhotbar.editor.EditorGuard;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** PoxHud's own mixins stay off while the old PoxHotbar is still installed (it would draw everything twice). */
public final class MainMixinPlugin implements IMixinConfigPlugin {
	@Override public void onLoad(String mixinPackage) {}
	@Override public String getRefMapperConfig() { return null; }
	@Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) { return EditorGuard.HUD; }
	@Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
	@Override public List<String> getMixins() { return null; }
	@Override public void preApply(String t, ClassNode c, String m, IMixinInfo i) {}
	@Override public void postApply(String t, ClassNode c, String m, IMixinInfo i) {}
}
