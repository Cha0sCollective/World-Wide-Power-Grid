package offline;

import java.nio.ByteBuffer;

/** Only a validated, complete set of live PG transistor stamps is eligible. Retain the original input, model and conductance update order. */
final class OrderedStamps {
    static final boolean ENABLED=Boolean.parseBoolean(System.getProperty("wwpg.pivot3","true"))&&!Boolean.getBoolean("np.runtimePointOracle");
    private static volatile boolean unavailable;
    private static final boolean REPORT=Boolean.getBoolean("wwpg.pivot3.report");
    private static boolean announced;
    private static native long accepted();
    private static synchronized void announce(){
        if(!announced && accepted()>0){
            announced=true;
            System.getLogger("wwpg").log(System.Logger.Level.INFO,"WWPG Pivot3 confirmed a reduced solve against the original equations");
        }
    }
    private static native int apply(int[] coordinates,double[] values);
    private final int[] coordinates;
    private final double[] values;
    int cursor;
    long batches,commands,misses;
    private OrderedStamps(int[] coordinates) {
        this.coordinates=coordinates;
        values=new double[coordinates.length/4];
    }
    static OrderedStamps make(OwnedPointEngine.Point[] points,int rows) {
        if(!ENABLED||unavailable||rows<32||rows>2048||points.length==0||points.length>1024/5)return null;
        var owners=new java.util.IdentityHashMap<OwnedPointEngine.Point,Boolean>();
        int[] encoded=new int[4*5*points.length];
        int cursor=0;
        for(var point:points) {
            if(!point.packed||point.wires.length!=5||owners.put(point,Boolean.TRUE)!=null)return null;
            if(point.collector==point.base||point.base==point.emitter||point.collector==point.emitter)return null;
            for(var wire:point.wires) {
                if(wire.coordinates.length!=4)return null;
                for(int i=0;i<wire.coordinates.length;i++) {
                    long pair=wire.coordinates[i];
                    int col=(int)(pair>>>32),row=(int)pair;
                    if((col!=point.collector&&col!=point.base&&col!=point.emitter)||
                       (row!=point.collector&&row!=point.base&&row!=point.emitter))return null;
                    int xy=(col<<16)|(row+1);
                    encoded[cursor+i]=wire.negative[i]?~xy:xy;
                }
                cursor+=4;
            }
        }
        return new OrderedStamps(encoded);
    }
    void add(double d,OwnedPointEngine owner){
        // Keep one entry per BJT branch, including exact zero placeholders.
        owner.conductanceDelta+=Math.abs(d);
        values[cursor++]=d;
    }
    int finish(OwnedPointEngine.Point[] points,ByteBuffer output){
        if(cursor!=values.length)throw new IllegalStateException("Incomplete conductance pass");
        cursor=0;
        int n=-1;
        if(!unavailable) {
            // A missing entry point has performed no writes. Never retry an exception
            // after a successful writer, even when diagnostics are enabled.
            try { n=apply(coordinates,values); }
            catch(UnsatisfiedLinkError missing) {
                unavailable=true;
                System.getLogger("wwpg").log(System.Logger.Level.WARNING,"Pivot3 native writer missing, using ordinary PG commands",missing);
            }
            if(n>=0 && REPORT && !announced && (batches&31)==0)announce();
        }
        if(n>=0){batches++;commands+=n;return n;}
        // No matrix change on a miss. Submit the ordered changes without repeating a model.
        misses++;
        int i=0;
        for(var point:points)for(var wire:point.wires){
            double d=values[i++];
            if(d!=0)wire.emit(d,output);
        }
        return 0;
    }
}
