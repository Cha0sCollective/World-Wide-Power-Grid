package org.cha0scollective.wwpg.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalIntRef;
import np.LateTrial;
import org.ejml.data.DMatrixD1;
import org.ejml.data.DMatrixRMaj;
import org.patryk3211.powergrid.electricity.sim.solver.JavaMNA;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Grade the evaluated state, including the last line search at the iteration cap. */
@Mixin(value = JavaMNA.class, remap = false)
abstract class PgJavaTrialMixin {
    @Shadow private double maxSearchAlpha;
    @Shadow private double minimumAllowedPrecision;
    @Shadow private double absoluteStoppingCriterion;
    @Shadow private double relativeStoppingCriterion;
    @Shadow protected DMatrixRMaj StateVector;
    @Shadow private void verifyConvergence(double norm, int step, int limit) { throw new AssertionError(); }

    @Unique private double[] wwpg$start;
    @Unique private boolean wwpg$tried;
    @Unique private boolean wwpg$confirm;
    @Unique private double wwpg$priorNorm;
    @Unique private double wwpg$trialNorm;
    @Unique private boolean wwpg$invalidTrial;

    @Inject(method = "singleTick", at = @At("HEAD"), cancellable = true)
    private void wwpg$beginSearch(CallbackInfo ci) {
        // Without any model evaluations (zero iteration budget), there is no answer.
        wwpg$trialNorm = Double.POSITIVE_INFINITY;
        wwpg$tried = wwpg$confirm = false;
        wwpg$invalidTrial = !Double.isFinite(minimumAllowedPrecision) || minimumAllowedPrecision < 0
                || !Double.isFinite(absoluteStoppingCriterion) || absoluteStoppingCriterion < 0
                || !Double.isFinite(relativeStoppingCriterion) || relativeStoppingCriterion < 0
                || !(maxSearchAlpha >= 0 && maxSearchAlpha <= 1);
        if (wwpg$invalidTrial) {
            verifyConvergence(Double.POSITIVE_INFINITY, 0, 0);
            ci.cancel();
        } else {
            wwpg$start = StateVector == null ? null : LateTrial.startJava((JavaMNA) (Object) this,
                    wwpg$start, StateVector.data, StateVector.getNumElements());
        }
    }

    @WrapOperation(method = "singleTick", at = @At(value = "INVOKE", ordinal = 1,
            target = "Lorg/patryk3211/powergrid/electricity/sim/solver/JavaMNA;iterHooks(II)V"),
            require = 1, allow = 1)
    private void wwpg$boundedDirection(JavaMNA owner, int i, int limit, Operation<Void> original,
                                        @Local(index = 1) LocalIntRef bound) {
        if (i == LateTrial.ITERATION && !wwpg$tried && wwpg$start != null && !wwpg$invalidTrial
                && absoluteStoppingCriterion >= 1e-8 && minimumAllowedPrecision >= 1e-8
                && wwpg$trialNorm >= absoluteStoppingCriterion) {
            wwpg$tried = true;
            // EJML's own finite check happens before it rescales the trial.
            for (int k = 0; k < StateVector.getNumElements(); ++k)
                wwpg$invalidTrial |= !Double.isFinite(StateVector.data[k]);
            var attempt = wwpg$invalidTrial ? null : LateTrial.offerJava(owner, limit, wwpg$start, StateVector.data);
            if (attempt != null) {
                wwpg$confirm = attempt.offered();
                wwpg$priorNorm = wwpg$trialNorm;
                // A handoff has a different direction from PG's StateDelta. Evaluate it once.
                // A failed private search still consumes part of the original budget.
                bound.set(wwpg$confirm ? i + 1 : limit - attempt.spent());
            }
        }
        original.call(owner, i, limit);
    }

    @ModifyExpressionValue(method = "verifyConvergence", at = @At(value = "FIELD",
            target = "Lorg/patryk3211/powergrid/electricity/sim/solver/JavaMNA;minimumAllowedPrecision:D"),
            require = 1, allow = 1)
    private double wwpg$checkedTolerance(double limit) {
        // Infinity > NaN and infinity > infinity are both false in Java.
        return Double.isFinite(limit) && limit >= 0 ? limit : 0;
    }

    @ModifyExpressionValue(method = "singleTick", at = @At(value = "FIELD",
            target = "Lorg/patryk3211/powergrid/electricity/sim/solver/JavaMNA;maxSearchAlpha:D"),
            require = 1, allow = 1)
    private double wwpg$evaluateUndampedTrial(double alpha) {
        // Alpha zero disables damping. PG must still run the model once at the full step.
        if (wwpg$confirm) return 0;
        return alpha == 0 ? Double.MIN_VALUE : alpha;
    }

    @WrapOperation(method = "singleTick", at = @At(value = "INVOKE",
            target = "Lorg/ejml/dense/row/CommonOps_DDRM;add(Lorg/ejml/data/DMatrixD1;DLorg/ejml/data/DMatrixD1;Lorg/ejml/data/DMatrixD1;)Lorg/ejml/data/DMatrixD1;"),
            require = 1, allow = 1)
    private DMatrixD1 wwpg$moveOnlyToEvaluatedTrials(DMatrixD1 state, double scale, DMatrixD1 delta, DMatrixD1 out,
                                                     Operation<DMatrixD1> original) {
        // PG passes -(1 - alpha) / 2. Its next alpha is exactly 1 + scale.
        // If the loop will end, retain the point whose residual and stamps we have.
        return !wwpg$confirm && 1 + scale < maxSearchAlpha ? original.call(state, scale, delta, out) : state;
    }

    @ModifyExpressionValue(method = "singleTick", at = @At(value = "INVOKE",
            target = "Lorg/ejml/dense/row/MatrixFeatures_DDRM;hasUncountable(Lorg/ejml/data/DMatrixD1;)Z"),
            require = 1, allow = 1)
    private boolean wwpg$rememberInvalidSolve(boolean invalid) {
        wwpg$invalidTrial |= invalid;
        return invalid;
    }

    @Redirect(method = "singleTick", at = @At(value = "INVOKE",
            target = "Lorg/ejml/dense/row/CommonOps_DDRM;elementMaxAbs(Lorg/ejml/data/DMatrixD1;)D"),
            require = 2, allow = 2)
    private double wwpg$measureTrial(DMatrixD1 residual) {
        // EJML's maximum can ignore a NaN. Check every row as part of the same pass.
        double norm = 0;
        for (int r = 0, size = residual.getNumElements(); r < size; r++)
            norm = Math.max(norm, Math.abs(residual.data[r]));
        wwpg$invalidTrial |= !Double.isFinite(norm);
        wwpg$trialNorm = norm;
        return norm;
    }

    @ModifyArg(method = "singleTick", at = @At(value = "INVOKE",
            target = "Lorg/patryk3211/powergrid/electricity/sim/solver/JavaMNA;verifyConvergence(DII)V"),
            index = 0, require = 1, allow = 1)
    private double wwpg$gradeLastTrial(double previousNorm) {
        if (wwpg$invalidTrial || !Double.isFinite(wwpg$trialNorm)) return Double.POSITIVE_INFINITY;
        for (int i = 0, size = StateVector.getNumElements(); i < size; i++)
            if (!Double.isFinite(StateVector.data[i])) return Double.POSITIVE_INFINITY;
        if (wwpg$confirm && (!(wwpg$trialNorm < wwpg$priorNorm)
                || !(wwpg$trialNorm < absoluteStoppingCriterion)
                || wwpg$trialNorm > Math.min(5e-8, minimumAllowedPrecision))) return Double.POSITIVE_INFINITY;
        return wwpg$trialNorm;
    }
}
