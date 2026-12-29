package np.mixin;

import np.PointScope;
import np.ResidualOracle;
import offline.NativePointOwner;
import java.nio.*;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import org.patryk3211.powergrid.electricity.sim.ElectricalNetwork;
import org.patryk3211.powergrid.electricity.sim.solver.NativeMNA;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Existing native owner/factors/algorithm remain in place. Opt-in local helper. */
@Mixin(value=NativeMNA.class,remap=false)
public abstract class PointNativeMixin {
    @Shadow @Final public ElectricalNetwork network;
    @Shadow private ByteBuffer stateBuffer;
    @Shadow @Final private ByteBuffer jacobianOps;
    @Shadow private static void processJacobianBuffer(long pointer,int count){throw new AssertionError();}
    @Shadow @Final private long nativePtr;
    @Unique private NativePointOwner np$owner;
    @Unique private boolean np$lateAttempted;
    @Unique private ByteBuffer np$oracleCommands;
    @Unique private boolean np$recordOracle;
    @Unique private ResidualOracle np$residualOracle;

    @WrapOperation(method="singleTick()V",at=@At(value="INVOKE",target="Lorg/patryk3211/powergrid/electricity/sim/solver/NativeMNA;singleTick(JII)Ljava/nio/ByteBuffer;"))
    private ByteBuffer np$solve(NativeMNA solver,long pointer,int iterations,int commands,Operation<ByteBuffer> original) {
        np$lateAttempted = false;
        if(!PointScope.contains(network)||solver.getClass()!=NativeMNA.class)return original.call(solver,pointer,iterations,commands);
        if (np$owner == null || !np$owner.beginIfReusable()) {
            if (np$owner != null) {
                np$owner.close();
                np$owner = null;
            }
            np$owner = NativePointOwner.compile(network, solver, network.size());
            if (np$owner == null) {
                PointScope.unsupported++;
                return original.call(solver,pointer,iterations,commands);
            }
            PointScope.compiled++;
            np.ProbeOutput.bound(network.size(), ((Number) np$owner.report().get("models")).intValue());
            if (!np$owner.begin()) return original.call(solver,pointer,iterations,commands);
        }
        PointScope.substeps++;
        try{return original.call(solver,pointer,iterations,commands);}
        finally{if(np$owner!=null&&np$owner.current()){np$owner.finish();PointScope.publications++;}else if(np$owner!=null)np$owner.abort();}
    }
    @Unique private boolean np$active() {
        if(np$owner==null||!np$owner.current()){if(np$owner!=null)np$owner.abort();return false;}return true;
    }
    @WrapMethod(method="runIterHooks")
    private int np$iterate(int iteration,ByteBuffer state,Operation<Integer> original) {
        boolean active = np$active();
        if (iteration == np.LateTrial.ITERATION && !np$lateAttempted) {
            np$lateAttempted = true;
            np.LateTrial.offerNative((NativeMNA) (Object) this, state, active ? np$owner : null);
        }
        if (!active) return original.call(iteration, state);
        network.countUpdates=false;stateBuffer=state.order(ByteOrder.nativeOrder());
        double beforeDelta=PointScope.ORACLE?((PointNetworkAccess)network).np$conductanceDelta():0;
        ByteBuffer pending=np$owner.iterate(iteration,state);
        if(PointScope.ORACLE) {
            double numericalDelta=((PointNetworkAccess)network).np$conductanceDelta();
            if(np$oracleCommands==null||np$oracleCommands.capacity()<pending.remaining())np$oracleCommands=ByteBuffer.allocate(Math.max(65536,pending.remaining())).order(ByteOrder.nativeOrder());
            np$oracleCommands.clear();np$recordOracle=true;((PointNetworkAccess)network).np$conductanceDelta(beforeDelta);
            try{if(original.call(iteration,state)!=0)throw new IllegalStateException("Original point oracle wrote uncaptured native commands");}
            finally{np$recordOracle=false;}
            if(np$oracleCommands.position()!=pending.remaining())throw new IllegalStateException("Point oracle command count differs");
            for(int i=0;i<pending.remaining();i++)if(np$oracleCommands.get(i)!=pending.get(i))throw new IllegalStateException("Point oracle command byte differs at "+i);
            np$owner.checkOriginalFields();
            if(Double.doubleToRawLongBits(numericalDelta)!=Double.doubleToRawLongBits(((PointNetworkAccess)network).np$conductanceDelta()))throw new IllegalStateException("Point oracle conductance bookkeeping differs");
            PointScope.oracleIterations++;
        }
        while(pending.hasRemaining()) {
            int oldLimit=pending.limit(),amount=Math.min(pending.remaining(),jacobianOps.remaining());pending.limit(pending.position()+amount);jacobianOps.put(pending);pending.limit(oldLimit);
            if(!jacobianOps.hasRemaining()){processJacobianBuffer(nativePtr,256);jacobianOps.clear();}
        }
        network.countUpdates=true;int count=jacobianOps.position()/16;jacobianOps.clear();PointScope.iterations++;return count;
    }
    @Inject(method="jacobianAdd",at=@At("HEAD"),cancellable=true)
    private void np$captureOracle(int row,int column,double value,CallbackInfo ci) {
        if(!np$recordOracle)return;
        if(value!=0)np$oracleCommands.putInt(row).putInt(column).putDouble(value);ci.cancel();
    }
    @WrapMethod(method="runAddResidual")
    private void np$residual(ByteBuffer residual,Operation<Void> original) {
        if(!np$active()){original.call(residual);return;}
        residual.order(ByteOrder.nativeOrder());
        if(PointScope.ORACLE) {
            if(np$residualOracle==null)np$residualOracle=new ResidualOracle();
            np$residualOracle.compare(residual,()->original.call(residual),np$owner::residual);
            PointScope.oracleResiduals++;
        } else np$owner.residual(residual);
        PointScope.residuals++;
    }
    @WrapMethod(method="reportConvergenceProblems")
    private void np$warning(double norm,int iteration,ByteBuffer residual,Operation<Void> original) {
        if(np$owner!=null&&np$owner.current()){np$owner.abort();PointScope.aborts++;PointScope.publications++;}
        original.call(norm,iteration,residual);
    }
    @WrapMethod(method="cleanup")
    private void np$cleanup(Operation<Void> original) {
        if(np$owner!=null){np$owner.close();np$owner=null;}original.call();
    }
}
