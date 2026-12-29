package org.cha0scollective.wwpg.wiring;

import java.util.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LevelAccessor;
import org.patryk3211.powergrid.electricity.WorldNetworks;
import org.patryk3211.powergrid.electricity.GlobalElectricNetworks;
import org.patryk3211.powergrid.electricity.wire.*;
import org.patryk3211.powergrid.electricity.sim.node.OwnedFloatingNode;
import org.patryk3211.powergrid.electricity.sim.special.TransmissionLinePart;
import org.cha0scollective.wwpg.bridge.RestorationCoordinator;
import org.cha0scollective.wwpg.extension.WalkApi;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

/** One world's last large supported component, used only inside PG nodeHolderAdded.
 * No queuing, no retained visited state, and no reuse of a terminal or line result. */
public final class RestorationWalk {
    private static final int MIN=64,MAX=32768;
    private Plan plan;
    private boolean active,nested;
    private IWireEndpoint current;
    private int tick=-1, builds;
    private Set<IWireEndpoint> captured;
    private static final boolean SHADOW=false;

    public void clear(){plan=null;tick=-1;builds=0;if(active)nested=true;}

    public void run(WorldNetworks w,IWireEndpoint ep,Map<OwnedFloatingNode,Set<TransmissionLinePart>> parts,Operation<Void> original){
        if(active){clear();original.call(w,ep);return;}
        if(!(w.world instanceof ServerLevel level)||!level.getServer().isSameThread()
                || !RestorationCoordinator.active(level)||!OwnerCheck.REVIEWED||ep.getClass()!=BlockWireEndpoint.class){
            clear();original.call(w,ep);return;
        }
        int t=level.getServer().getTickCount();
        if(t!=tick){clear();tick=t;}
        active=true; nested=false; current=ep;
        boolean done=false;
        try{
            int code=1;
            if(plan!=null && plan.ids.get(ep)!=null){
                code=plan.canSkip(w,level,ep,parts);
                if(code>=10 && code<20)plan=null;
            }
            if(nested)code=3;
            if(code==0&&!SHADOW){done=true;return;}
            original.call(w,ep);
            if(!nested&&captured!=null&&captured.size()>=MIN&&captured.size()<=MAX
                    &&(plan==null||!plan.ids.containsKey(ep)) && builds<4){
                builds++;
                plan=Plan.from(captured,w,parts);
            }
            done=true;
        } finally {
            if(!done||nested)plan=null;
            active=false;current=null;captured=null;
        }
    }
    public void seen(IWireEndpoint root,Set<IWireEndpoint> visited){
        if(active&&!nested&&root==current)captured=visited;
    }
    private static final class Plan{
        final Map<IWireEndpoint,Integer> ids;
        final BlockWireEndpoint[] pins;
        final OwnedFloatingNode[] nodes;
        final TransmissionLinePart[][] arcs;
        final int[][] next;
        final boolean[][] linked;
        RingCoverage rings;
        private Plan(int n) {
            ids=new HashMap<>(2*n);pins=new BlockWireEndpoint[n];nodes=new OwnedFloatingNode[n];
            arcs=new TransmissionLinePart[n][];next=new int[n][];linked=new boolean[n][];
        }
        static Plan from(Set<IWireEndpoint> seen,WorldNetworks w,Map<OwnedFloatingNode,Set<TransmissionLinePart>> map){
            Plan p=new Plan(seen.size()); int k=0;
            for(var raw:seen){
                if(raw.getClass()!=BlockWireEndpoint.class)return null;
                var pin=(BlockWireEndpoint)raw;
                var node=w.globalExternalNodes.get(pin);
                if(node==null||node.getClass()!=OwnedFloatingNode.class||node.endpoint==null
                        ||node.endpoint.getClass()!=BlockWireEndpoint.class||!pin.equals(node.endpoint))return null;
                if(p.ids.put(pin,k)!=null)return null;
                p.pins[k]=pin;p.nodes[k++]=node;
            }
            for(int i=0;i<k;i++){
                var set=map.get(p.nodes[i]);
                if(set==null||set.isEmpty()||set.size()>32)return null;
                var row=p.arcs[i]=set.toArray(TransmissionLinePart[]::new);
                p.next[i]=new int[row.length];p.linked[i]=new boolean[row.length];
                for(int j=0;j<row.length;j++){
                    var part=row[j];
                    if(part==null||part.getClass()!=TransmissionLinePart.class)return null;
                    var a=part.getNode1();var b=part.getNode2();
                    var other=a==p.nodes[i]?b:b==p.nodes[i]?a:null;
                    if(other==null)return null;
                    var index=p.ids.get(other.endpoint);
                    if(index==null||p.nodes[index]!=other)return null;
                    p.next[i][j]=index;
                }
            }
            p.rings=RingCoverage.build(p.next);
            if(p.rings==null)return null;
            for(int i=0;i<k;i++)for(int j=0;j<p.arcs[i].length;j++){
                int v=p.next[i][j];
                boolean ok=false;
                for(var opposite:p.arcs[v])if(opposite==p.arcs[i][j])ok=true;
                if(!ok)return null;
            }
            return p;
        }
        // Code 0 only when all PG actions would be no-ops. The current root
        // migration already ran. SplitAt still executes afterwards.
        int canSkip(WorldNetworks w,ServerLevel level,IWireEndpoint root,Map<OwnedFloatingNode,Set<TransmissionLinePart>> map){
            int r=ids.get(root);
            if(arcs[r].length==1)return 2;
            var cache=TerminalCache.get(level);
            if(cache==null||!cache.api().isEmpty()||!WalkApi.noSavedOwners(level)
                    ||GlobalElectricNetworks.getWorldNetworks((LevelAccessor)level)!=w)return 4;
            boolean open=false;
            for(int i=0;i<nodes.length;i++){
                var pin=pins[i];var node=nodes[i];
                if(w.globalExternalNodes.get(pin)!=node||!pin.equals(node.endpoint))return 10;
                var set=map.get(node);var row=arcs[i];
                if(set==null||set.size()!=row.length)return 11;
                int j=0;
                for(var part:set){
                    if(j>=row.length||row[j]!=part)return 12;
                    var to=nodes[next[i][j]];
                    if(!((part.getNode1()==node&&part.getNode2()==to)||
                            (part.getNode2()==node&&part.getNode1()==to)))return 13;
                    if(!(linked[i][j]=part.getLine()!=null)){
                        if(!rings.inCycle(i,j))return 5;
                        open=true;
                    }
                    j++;
                }
                if(j!=row.length)return 14;
            }
            if(open&&!rings.unchanged(r,linked))return 6;
            for(int i=0;i<pins.length;i++){
                int status=OwnerCheck.check(level,cache,pins[i],nodes[i]);
                if(status!=0)return 20+status;
            }
            return 0;
        }
    }
}
