package offline;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.DoubleBuffer;
import java.util.*;

import static np.NominalBjt.LEAKAGE_SIEMENS;

/** Frozen-topology offline numerical owner; no PG or Minecraft references. */
public final class OwnedPointEngine implements AutoCloseable {
    record Scalar(double[] values,int index,boolean integer){
        double get(){return values[index];}
        void value(double value){values[index]=value;}
        long bits(){return integer?(long)(int)get():Double.doubleToRawLongBits(get());}
        void bits(long bits){value(integer?(int)bits:Double.longBitsToDouble(bits));}
    }
    record WireSeed(int[] rows,int[] columns,boolean[] negative,double aggregate,int ticks,double conductance){}
    static final class Wire {
        final long[] coordinates;
        final boolean[] negative;
        final double[] extra;final Scalar aggregate,ticks,conductance;
        Wire(WireSeed seed,Scalar sharedConductance,int size){
            int[] rows = seed.rows();
            int[] columns = seed.columns();
            negative = seed.negative().clone();
            if (rows.length == 0 || rows.length != columns.length || rows.length != negative.length)
                throw new IllegalArgumentException("Invalid compiled stamp");
            coordinates = new long[rows.length];
            for (int i = 0; i < rows.length; i++) {
                if (rows[i] < 0 || rows[i] >= size || columns[i] < 0 || columns[i] >= size)
                    throw new IllegalArgumentException("Invalid compiled row");
                coordinates[i] = ((long) columns[i] << 32) | Integer.toUnsignedLong(rows[i]);
            }
            extra=sharedConductance==null?new double[]{seed.aggregate(),seed.ticks(),seed.conductance()}:new double[]{seed.aggregate(),seed.ticks()};
            aggregate=new Scalar(extra,0,false);ticks=new Scalar(extra,1,true);conductance=sharedConductance==null?new Scalar(extra,2,false):sharedConductance;
        }
        void stamp(double change,ByteBuffer commands,OwnedPointEngine owner){
            // A BJT stores the new slope even when a change is tiny.
            // Its next slope difference starts from that value, not the last command.
            if(change==0)return;
            owner.conductanceDelta+=Math.abs(change);
            emit(change,commands);
        }
        void emit(double change,ByteBuffer commands){
            // PG writes the row first and the column second in the command buffer's byte order.
            boolean littleEndian = commands.order() == ByteOrder.LITTLE_ENDIAN;
            for (int i = 0; i < coordinates.length; i++) {
                long coordinate = coordinates[i];
                commands.putLong(littleEndian ? coordinate : Long.rotateLeft(coordinate, 32));
                commands.putDouble(negative[i] ? -change : change);
            }
        }
    }
    static final class Point {
        final boolean bjt;final double[] packet;
        final int[] inputRows,inputSlots,outputG,residualRows,residualSlots;
        // The extracted BJT overwrites each conductance before reading it.
        // PG pull, publication, rollback and the next iteration share those five slots.
        final boolean packed;
        final int collector,base,emitter;
        final Wire[] wires;final int pnG,pnLimit;
        Point(boolean bjt,double[] inputs,int[] inputRows,int[] inputSlots,int[] outputG,int[] residualRows,int[] residualSlots,int pnG,int pnLimit,List<WireSeed> seeds,int rows){
            this.bjt=bjt;packet=inputs.clone();this.inputRows=inputRows.clone();this.inputSlots=inputSlots.clone();this.outputG=outputG.clone();this.residualRows=residualRows.clone();this.residualSlots=residualSlots.clone();this.pnG=pnG;this.pnLimit=pnLimit;
            if(inputRows.length!=inputSlots.length||residualRows.length!=residualSlots.length||seeds.size()!=(bjt?5:1)||outputG.length!=(bjt?5:0))throw new IllegalArgumentException("Invalid model layout");
            for(int row:inputRows)if(row<0||row>=rows)throw new IllegalArgumentException("Unassigned compiled terminal");
            for(int row:residualRows)if(row<0||row>=rows)throw new IllegalArgumentException("Unassigned residual terminal");
            for(int index:inputSlots)checkSlot(index);for(int index:outputG)checkSlot(index);for(int index:residualSlots)checkSlot(index);if(!bjt){checkSlot(pnG);checkSlot(pnLimit);}
            packed=bjt && packet.length==24 && Arrays.equals(inputSlots,new int[]{16,17,18})
                    && Arrays.equals(outputG,new int[]{19,20,21,22,23})
                    && Arrays.equals(residualSlots,new int[]{13,12,14}) && Arrays.equals(inputRows,residualRows);
            collector=packed?inputRows[0]:-1;
            base=packed?inputRows[1]:-1;
            emitter=packed?inputRows[2]:-1;
            wires=new Wire[seeds.size()];
            for(int i=0;i<wires.length;i++){
                if(packed)packet[19+i]=seeds.get(i).conductance();
                Scalar live=packed?new Scalar(packet,19+i,false):bjt?null:new Scalar(packet,pnG,false);
                wires[i]=new Wire(seeds.get(i),live,rows);
            }
        }
        void checkSlot(int index){if(index<0||index>=packet.length)throw new IllegalArgumentException("Invalid packet index");}
        void iterate(int iteration,double[] voltages,ByteBuffer commands,OwnedPointEngine owner){
            for(int i=0;i<inputRows.length;i++)packet[inputSlots[i]]=voltages[inputRows[i]];
            update(iteration,commands,owner);
        }
        void iterateNative(int iteration,DoubleBuffer voltages,ByteBuffer commands,OwnedPointEngine owner){
            if(packed){
                double c=voltages.get(collector),b=voltages.get(base),e=voltages.get(emitter);
                packet[16]=Double.isFinite(c)?c:0.0;
                packet[17]=Double.isFinite(b)?b:0.0;
                packet[18]=Double.isFinite(e)?e:0.0;
            }else for (int i = 0; i < inputRows.length; i++) {
                double voltage = voltages.get(inputRows[i]);
                packet[inputSlots[i]] = Double.isFinite(voltage) ? voltage : 0.0;
            }
            update(iteration,commands,owner);
        }
        private void update(int iteration,ByteBuffer commands,OwnedPointEngine owner){
            if(packed) {
                double a=packet[19],b=packet[20],c=packet[21],d=packet[22],e=packet[23];
                PurePoints.bjt(packet,iteration);
                // Normalize the fifth stamp before computing its change, including
                // on handover from a direct PG solve with its higher conductance.
                packet[23]=LEAKAGE_SIEMENS;
                if(owner.batch) {
                    owner.stamps.add(packet[19]-a,owner);
                    owner.stamps.add(packet[20]-b,owner);
                    owner.stamps.add(packet[21]-c,owner);
                    owner.stamps.add(packet[22]-d,owner);
                    owner.stamps.add(packet[23]-e,owner);
                } else {
                    wires[0].stamp(packet[19]-a,commands,owner);
                    wires[1].stamp(packet[20]-b,commands,owner);
                    wires[2].stamp(packet[21]-c,commands,owner);
                    wires[3].stamp(packet[22]-d,commands,owner);
                    wires[4].stamp(packet[23]-e,commands,owner);
                }
            }else if(bjt){
                PurePoints.bjt(packet,iteration);
                packet[outputG[4]]=LEAKAGE_SIEMENS;
                for(int i=0;i<wires.length;i++){
                    double next=packet[outputG[i]],change=next-wires[i].conductance.get();
                    if(owner.batch)owner.stamps.add(change,owner);
                    else wires[i].stamp(change,commands,owner);
                    wires[i].conductance.value(next);
                }
            }else{
                double previous=packet[pnG];PurePoints.pn(packet,iteration);
                // PN's iteration-limit branch returns before its original update.
                int limit=(int)packet[pnLimit];if(limit>0&&iteration>limit)return;
                // Only the audited transistor model has the paired callback correction.
                double change=packet[pnG]-previous;
                if(!(Math.abs(change)<1e-9))wires[0].stamp(change,commands,owner);
            }
        }
        private double residualChange(int index) {
            double change = packet[residualSlots[index]];
            return !bjt && index == 1 ? -change : change;
        }
        void residual(double[] values) {
            for (int i = 0; i < residualRows.length; i++) {
                values[residualRows[i]] -= residualChange(i);
            }
        }
        void residual(DoubleBuffer values) {
            if(packed) {
                values.put(collector,values.get(collector)-packet[13]);
                values.put(base,values.get(base)-packet[12]);
                values.put(emitter,values.get(emitter)-packet[14]);
                return;
            }
            for (int i = 0; i < residualRows.length; i++) {
                int row = residualRows[i];
                values.put(row, values.get(row) - residualChange(i));
            }
        }
    }
    final OrderedStamps stamps;
    int applied;
    final Point[] points;final int rows,maxCommandBytes;final long owner;
    boolean failed,closed;long evaluations;double conductanceDelta;
    OwnedPointEngine(int rows,List<Point> points){
        if(rows<1||points.isEmpty())throw new IllegalArgumentException("Empty numerical owner");
        this.rows=rows;this.points=points.toArray(Point[]::new);owner=Thread.currentThread().threadId();
        long commands=0;for(Point point:this.points)for(Wire wire:point.wires)commands=Math.addExact(commands,wire.coordinates.length);
        if(commands>Integer.MAX_VALUE/16)throw new IllegalArgumentException("Command buffer size overflow");maxCommandBytes=(int)commands*16;stamps=OrderedStamps.make(this.points,rows);
        boolean share=stamps!=null;
        if(share){
            var unique=new IdentityHashMap<Point,Boolean>();
            for(Point p:this.points)if(!p.packed||unique.put(p,Boolean.TRUE)!=null){share=false;break;}
        }
        bins=share?new int[512]:null;peers=share?new int[this.points.length]:null;
        pre=share?new double[this.points.length][19]:null;
    }
    void ready(){if(Thread.currentThread().threadId()!=owner)throw new IllegalStateException("Wrong numerical owner");if(closed)throw new IllegalStateException("Closed numerical owner");if(failed)throw new IllegalStateException("Failed numerical owner must be discarded");}
    void iterate(int iteration,double[] voltages,ByteBuffer commands){
        ready();if(voltages.length!=rows||commands.remaining()<maxCommandBytes)throw new IllegalArgumentException("Invalid numerical buffers");
        try{for(Point point:points)point.iterate(iteration,voltages,commands,this);evaluations+=points.length;}
        catch(RuntimeException|Error error){failed=true;throw error;}
    }
    DoubleBuffer nativeVoltages(ByteBuffer input) {
        var bytes = input.duplicate().order(ByteOrder.nativeOrder());
        var voltages = bytes.clear().asDoubleBuffer();
        // A truncated native vector must fail before changing any device or command.
        if (voltages.remaining() < rows) throw new BufferUnderflowException();
        return voltages;
    }

    // Lookup is a hint only. Never copy any answer from a previous callback.
    // Snapshot only donors' input fields overwritten by PG. Never share wire state.
    private final int[] bins, peers;
    private final double[][] pre;
    private boolean learning;
    private int passes;
    private long reused;
    private void beginPass(){
        learning=(passes++ & 63)==0;
        if(learning){
            Arrays.fill(bins,-1);
            Arrays.fill(peers,-1);
        }
    }
    private static boolean finite(double[] values,int stop){
        for(int k=0;k<stop;k++)if(!Double.isFinite(values[k]))return false;
        return true;
    }
    private void learn(int id,double[] p){
        long key=Double.doubleToRawLongBits(p[16]) ^ Long.rotateLeft(Double.doubleToRawLongBits(p[17]),23)
                    ^ Long.rotateLeft(Double.doubleToRawLongBits(p[18]),39);
        key*=0x9e3779b97f4a7c15L;
        int slot=(int)(key>>>55);
        int source=bins[slot];
        if(source<0){bins[slot]=id;return;}
        // Never designate a follower as a donor. Only row voltage bits are
        // used for prediction. All math inputs must match at the time of use.
        if(Arrays.equals(points[source].packet,16,19,p,16,19)){
            peers[source]=-2;
            peers[id]=source;
        }
    }
    // If the proposed voltage exceeds the threshold and the previous value was below
    // zero or the threshold, both PG clamp branches have the same answer.
    private static double outsideLimit(double[] p,double voltage,double saved,double critical) {
        if(!(voltage>critical))return voltage;
        if(saved<0. || saved<critical)return critical;
        return PurePoints.bjtLimit(p,voltage,saved,critical);
    }
// Offline comparison, limited to the frozen PG packed 24-double transistor layout.
    // Keep both limit calls in BC, BE order, including PG's first-call history.
    static void cutCurrent(double[] p,int it) {
        double c=p[16], b=p[17], e=p[18], be=b-e, bc=b-c;
        if(it==0){p[0]=be;p[1]=bc;}
        double sign=(int)p[2];
        bc=sign*outsideLimit(p,sign*bc,sign*p[1],p[3]);
        be=sign*outsideLimit(p,sign*be,sign*p[0],p[3]);
        if((int)p[4]!=it){p[1]=bc;p[0]=be;}
        p[4]=it;
        double sat=p[6], re=p[7], rc=p[9];
        double x=p[5]+(sat*re+sign*be)/.025;
        double y=p[8]+(sat*rc+sign*bc)/.025;
        double ie,ic,ge,gc;
        double wx=x<=-66 && re>=.1 && sat>=1e-12?0.0:x<=-3.34145955276862?Math.exp(x):PurePoints.omega4(x);
        ie=.025*wx/re-sat;
        ge=Math.max(wx/(re*(1.+wx)),1.e-8);
        double wy=y<=-66 && rc>=.1 && sat>=1e-12?0.0:y<=-3.34145955276862?Math.exp(y):PurePoints.omega4(y);
        ic=.025*wy/rc-sat;
        gc=Math.max(wy/(rc*(1.+wy)),1.e-8);
        double iE=sign*(ic*p[10]-ie);
        double iC=sign*(ie*p[11]-ic);
        double iB=-iE-iC;
        double a=-ge*p[11], d=-gc*p[10];
        p[19]=ge;p[20]=gc;p[21]=a;p[22]=d;p[23]=LEAKAGE_SIEMENS;
        p[12]=iB-(gc+d)*bc-(ge+a)*be;
        p[13]=iC+gc*bc+a*be;
        p[14]=iE+ge*be+d*bc;
        double power=0;
        if(be>0)power+=be*iB;
        if(bc>0)power+=bc*iB;
        if(iC>0)power+=(c-e)*iC;
        if(iE>0)power+=(e-c)*iE;
        p[15]=power;
    }

    private void propose(double[] p,int it) {
        double c=p[16], b=p[17], e=p[18], be=b-e, bc=b-c;
        // Restore the same signed junctions and histories. Preserve the general path
        // for arbitrary input polarity, including a tag that converts to zero.
        double sign=p[2];
        if(Math.abs(sign)!=1.0){emitOther(p,it);return;}
        if(it==0){p[0]=be;p[1]=bc;}
        double sc=sign*bc,se=sign*be;
        if(sc>p[3])sc=outsideLimit(p,sc,sign*p[1],p[3]);
        if(se>p[3])se=outsideLimit(p,se,sign*p[0],p[3]);
        bc=sign*sc;be=sign*se;
        if((int)p[4]!=it){p[1]=bc;p[0]=be;}
        p[4]=it;
        double sat=p[6], re=p[7], rc=p[9];
        double x=p[5]+(sat*re+se)/.025;
        double y=p[8]+(sat*rc+sc)/.025;
        double ie,ic,ge,gc;
        double wx=x<=-66 && re>=.1 && sat>=1e-12?0.0:x<=-3.34145955276862?Math.exp(x):PurePoints.omega4(x);
        ie=.025*wx/re-sat;
        ge=Math.max(wx/(re*(1.+wx)),1.e-8);
        double wy=y<=-66 && rc>=.1 && sat>=1e-12?0.0:y<=-3.34145955276862?Math.exp(y):PurePoints.omega4(y);
        ic=.025*wy/rc-sat;
        gc=Math.max(wy/(rc*(1.+wy)),1.e-8);
        double iE=sign*(ic*p[10]-ie);
        double iC=sign*(ie*p[11]-ic);
        double iB=-iE-iC;
        double a=-ge*p[11], d=-gc*p[10];
        stamps.add(ge-p[19],this);
        stamps.add(gc-p[20],this);
        stamps.add(a-p[21],this);
        stamps.add(d-p[22],this);
        stamps.add(LEAKAGE_SIEMENS-p[23],this);
        p[19]=ge;p[20]=gc;p[21]=a;p[22]=d;p[23]=LEAKAGE_SIEMENS;
        p[12]=iB-(gc+d)*bc-(ge+a)*be;
        p[13]=iC+gc*bc+a*be;
        p[14]=iE+ge*be+d*bc;
        double power=0;
        if(be>0)power+=be*iB;
        if(bc>0)power+=bc*iB;
        if(iC>0)power+=(c-e)*iC;
        if(iE>0)power+=(e-c)*iE;
        p[15]=power;
    }

    private void emitOther(double[] p,int it) {
        double g0=p[19],g1=p[20],g2=p[21],g3=p[22],g4=p[23];
        cutCurrent(p,it);
        stamps.add(p[19]-g0,this);
        stamps.add(p[20]-g1,this);
        stamps.add(p[21]-g2,this);
        stamps.add(p[22]-g3,this);
        stamps.add(p[23]-g4,this);
    }

    private void model(double[] p,int iteration,int id){
        if(learning){
            learn(id,p);
            propose(p,iteration);
            return;
        }
        int donor=peers[id];
        if(donor==-2){
            double[] original=pre[id];
            System.arraycopy(p,0,original,0,19);
            propose(p,iteration);
            if(!finite(original,19)||!finite(p,24))original[0]=Double.NaN;
            return;
        }
        if(donor>=0){
            double[] input=pre[donor],q=points[donor].packet;
            if(Double.isFinite(input[0]) && Arrays.equals(input,0,19,p,0,19)){
                stamps.add(q[19]-p[19],this);
                stamps.add(q[20]-p[20],this);
                stamps.add(q[21]-p[21],this);
                stamps.add(q[22]-p[22],this);
                stamps.add(q[23]-p[23],this);
                System.arraycopy(q,0,p,0,24);
                reused++;
                return;
            }
        }
        propose(p,iteration);
    }

    // This owner has verified unique, packed points, each emitting exactly five stamps.
    private void packedPass(int it, DoubleBuffer v){
        beginPass();
        for (int k=0;k<points.length;k++) {
            Point at=points[k];
            double[] p=at.packet;
            double c=v.get(at.collector),b=v.get(at.base),e=v.get(at.emitter);
            p[16]=Double.isFinite(c)?c:0.0;
            p[17]=Double.isFinite(b)?b:0.0;
            p[18]=Double.isFinite(e)?e:0.0;

            model(p,it,k);
        }
    }
    boolean batch;
    void iterateNative(int iteration,DoubleBuffer voltages,ByteBuffer commands) {
        ready();
        if (voltages.limit() < rows || commands.remaining() < maxCommandBytes)
            throw new IllegalArgumentException("Invalid numerical buffers");
        try {
            batch=stamps!=null && commands.position()==0;
            if(batch && bins!=null)packedPass(iteration,voltages);
            else for (Point point : points) point.iterateNative(iteration,voltages,commands,this);
            applied=batch?stamps.finish(points,commands):0;
            batch=false;
            evaluations += points.length;
        } catch(RuntimeException | Error error) {
            failed = true;
            throw error;
        }
    }
    void residual(double[] values){ready();if(values.length!=rows)throw new IllegalArgumentException("Invalid residual buffer");for(Point point:points)point.residual(values);}
    void residualNative(ByteBuffer input) {
        ready();
        var values = input.duplicate().order(ByteOrder.nativeOrder()).clear().asDoubleBuffer();
        if (values.remaining() < rows) throw new BufferUnderflowException();
        if (values.isReadOnly()) throw new java.nio.ReadOnlyBufferException();
        for (Point point : points) point.residual(values);
    }
    public void close(){if(Thread.currentThread().threadId()!=owner)throw new IllegalStateException("Wrong numerical owner");closed=true;}
}
