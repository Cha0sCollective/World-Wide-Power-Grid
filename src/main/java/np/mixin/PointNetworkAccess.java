package np.mixin;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value=ElectricalNetwork.class,remap=false)
public interface PointNetworkAccess {
    @Accessor("conductanceDelta") double np$conductanceDelta();
    @Accessor("conductanceDelta") void np$conductanceDelta(double value);
}
