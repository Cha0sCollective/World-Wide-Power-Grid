package np.mixin;
import np.PointScope;
import net.minecraft.server.level.ServerLevel;
import org.cha0scollective.wwpg.bridge.ServerElectricalSchedule;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.spongepowered.asm.mixin.Mixin;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

@Mixin(value=ServerElectricalSchedule.class,remap=false)
public abstract class PointScheduleMixin {
    @WrapMethod(method="solve")
    private static void np$scheduled(ServerLevel level,ElectricalNetwork network,Operation<Void> original) {
        try(var scope=PointScope.open(level,network)){original.call(level,network);}
    }
}
