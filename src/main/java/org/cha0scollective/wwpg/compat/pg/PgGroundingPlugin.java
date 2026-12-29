package org.cha0scollective.wwpg.compat.pg;

import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.io.IOException;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/** Only patch individually inspected PG 0.6.2 classes. A same-version upstream backport opts out. */
public final class PgGroundingPlugin implements IMixinConfigPlugin {
    private static final String NETWORK_SHA256 =
            "b63e0b16ba664247a5db604e117d91f5992a59dd705265c3f08cc9d1d9200397";

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        var mods = LoadingModList.get();
        var file = mods == null ? null : mods.getModFileById("powergrid");
        if (file == null || file.getMods().stream().noneMatch(mod ->
                mod.getModId().equals("powergrid") && mod.getVersion().toString().equals("0.6.2"))) return false;
        // A local upstream backport can have the same version. Check before transformation.
        try {
            var path = file.getFile().findResource(targetClassName.replace('.', '/') + ".class");
            var hash = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(path));
            String expected = switch (targetClassName) {
                case "org.patryk3211.powergrid.electricity.sim.ElectricalNetwork" -> NETWORK_SHA256;
                case "org.patryk3211.powergrid.electricity.battery.BatteryBlockEntity" ->
                        "1988a0f97eb80741c9d64bcd5f4a6dc63dddeb5e940ba22d31eca89dc1edb336";
                case "org.patryk3211.powergrid.electricity.gauge.EnergyMeterBlockEntity" ->
                        "1e6a00ce1cb3aa892ffb85701efbbbefba97e130a35a8110f053b0161f7aaa37";
                case "org.patryk3211.powergrid.electricity.contactor.ContactorBlockEntity" ->
                        "26c9baf12f35cb4f8cdf30926c245a20e89b32521c58ce37764089157818ffd4";
                case "org.patryk3211.powergrid.electricity.sim.AbstractElectricWire" ->
                        "62b961e89b22d442378c9c22ecf1de30d27c10a7914cef8d0c6fb4b7ba6bb410";
                case "org.patryk3211.powergrid.electricity.sim.special.CompoundWire" ->
                        "66af20f295dd36138b095df048843bbeef5a9fe31efbc3e84d673228c5366fef";
                case "org.patryk3211.powergrid.electricity.sim.special.CapacitorWire" ->
                        "9d8b17ab63a6da5cec61762eb5c1deaa358823be5633e4139ed6beab0f006948";
                case "org.patryk3211.powergrid.electricity.sim.special.BJTWire" ->
                        "c0341840af532087ac7b95f7749cf1ebfa77577b63c19e67c8c7637e2498d4f0";
                case "org.patryk3211.powergrid.electricity.sim.solver.JavaMNA" ->
                        "46e61ad415e57a441f2a121c81eb78b579d6c618b948db6e41c91f933e799277";
                default -> "";
            };
            return expected.equals(HexFormat.of().formatHex(hash));
        } catch (IOException | NoSuchAlgorithmException unavailable) {
            return false;
        }
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String name, ClassNode target, String mixin, IMixinInfo info) {}
    @Override public void postApply(String name, ClassNode target, String mixin, IMixinInfo info) {}
}
