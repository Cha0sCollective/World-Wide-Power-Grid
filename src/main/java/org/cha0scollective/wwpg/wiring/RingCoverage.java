package org.cha0scollective.wwpg.wiring;

import java.util.*;

/**
 * A structural proof that PG's ordered DFS cannot attempt an open line.
 * Supports undirected simple graphs with vertex-disjoint cycles. Caller must
 * check stable adjacency order, owners and the live open bits on each use.
 */
public final class RingCoverage {
    private final int[] pre, end;
    private final int[][] rings, forward, reverse;
    private final boolean[][] cycle;
    private RingCoverage(int[] pre,int[] end,List<int[]> paths,int[][] next) {
        this.pre=pre; this.end=end;
        rings=paths.toArray(int[][]::new);
        forward=new int[rings.length][];
        reverse=new int[rings.length][];
        cycle=new boolean[next.length][];
        for (int i=0;i<next.length;i++) cycle[i]=new boolean[next[i].length];
        for (int i=0;i<rings.length;i++) {
            var path=rings[i]; int m=path.length;
            int[] r=reverse[i]=new int[m], f=forward[i]=new int[m];
            for (int j=0;j<m;j++) {
                int u=path[j];
                r[j]=slot(next[u],path[(j+m-1)%m]);
                f[j]=slot(next[u],path[(j+1)%m]);
                cycle[u][f[j]]=cycle[u][r[j]]=true;
            }
        }
    }
    private static int slot(int[] row,int value) {
        for(int j=0;j<row.length;j++) if(row[j]==value)return j;
        return -1;
    }
    public static RingCoverage build(int[][] next) {
        int n=next.length;
        if(n<2)return null;
        for(int v=0;v<n;v++){
            int[] row=next[v];
            if(row.length==0||row.length>32)return null;
            for(int k=0;k<row.length;k++){
                int u=row[k];
                if(u<0||u>=n||u==v||slot(row,u)!=k||slot(next[u],v)<0)return null;
            }
        }
        // An iterative DFS numbers each subtree as an interval. Each back
        // edge closes one ring. Reject overlapping rings or disconnected input.
        int[] pre=new int[n], end=new int[n], parent=new int[n], at=new int[n];
        boolean[] used=new boolean[n];
        List<int[]> paths=new ArrayList<>();
        int clk=1,v=0; pre[0]=1; parent[0]=-1;
        while(v>=0) {
            if(at[v]==next[v].length) {end[v]=clk;v=parent[v];continue;}
            int u=next[v][at[v]++];
            if(u==parent[v])continue;
            if(pre[u]==0){pre[u]=++clk;parent[u]=v;v=u;continue;}
            if(pre[v]<pre[u])continue;
            int m=1;
            for(int p=v;p!=u;p=parent[p]){
                if(p<0||used[p])return null;
                used[p]=true; m++;
            }
            if(used[u] || m<3)return null;
            used[u]=true;
            int[] ring=new int[m];int p=v;
            for(int j=m-1;j>=0;j--){ring[j]=p;p=parent[p];}
            paths.add(ring);
        }
        return clk==n ? new RingCoverage(pre,end,paths,next) : null;
    }
    public boolean inCycle(int v,int j){return cycle[v][j];}

    // Precondition: every bridge is resolved. The entry vertex of a ring is
    // the deepest vertex on the recorded path that contains the new root.
    // The earlier of its two ring edges is followed; the last is a back
    // edge to an already visited node. The other branches can only supply
    // resolved edges. Walk backwards along this path to model the original
    // continueResolving return. A cold tail need not return true.
    public boolean unchanged(int root,boolean[][] linked) {
        int r=pre[root];
        for(int i=0;i<rings.length;i++){
            int[] a=rings[i], f=forward[i], b=reverse[i];
            int m=a.length,k=0;
            for(int j=m-1;j>0;j--){
                int v=a[j];
                if(pre[v]<=r&&r<=end[v]){k=j;break;}
            }
            boolean positive=f[k]<b[k];
            int[] towardsEntry=positive?b:f;
            int j=k;
            for(int step=1;step<m;step++){
                if(positive){if(--j<0)j=m-1;}else if(++j==m)j=0;
                int v=a[j];
                // A child with a true return must itself be attached to
                // a resolved edge, or this path has already been rejected.
                if(!linked[v][towardsEntry[j]] &&
                        (linked[v].length>2 || linked[v][f[j]] || linked[v][b[j]]))return false;
            }
        }
        return true;
    }
}
