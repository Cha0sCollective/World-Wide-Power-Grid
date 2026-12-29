/* Symbolic only. Work on the union of the stored pattern and its transpose,
 * including explicit zeros. No electrical values or block coordinates enter. */
#pragma once
#include <math.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include <limits.h>

enum { NG_LEAVES=16, NG_STEPS=88, NG_MAX=6144, NG_MIN=1536, NG_EMPTY=-1 };
typedef struct { int to,next,cap; } ng_edge;
typedef struct { double x; int id; } ng_key;
typedef struct {
    int n,used,cap,source,sink;
    int *head,*level,*cursor,*queue,*ids,*label,*best,*degree,*start,*neighbors;
    ng_edge *edges;
    ng_key *key;
    double *x;
} ng_graph;

static int ng_compare(const void *a,const void *b){
    const ng_key *x=a,*y=b;
    return x->x==y->x?x->id-y->id:(x->x<y->x?-1:1);
}
static int ng_link(ng_graph *g,int a,int b,int cap){
    int j=g->used;
    if(j+2>g->cap)return 0;
    g->edges[j]=(ng_edge){b,g->head[a],cap};
    g->edges[j+1]=(ng_edge){a,g->head[b],0};
    g->head[a]=j;g->head[b]=j+1;g->used+=2;return 1;
}
static int ng_level(ng_graph *g){
    int count=0;
    for(int i=0;i<=g->sink;i++)g->level[i]=NG_EMPTY;
    g->level[g->source]=0;g->queue[count++]=g->source;
    for(int i=0;i<count;i++){
        int u=g->queue[i];
        for(int j=g->head[u];j>=0;j=g->edges[j].next){
            ng_edge e=g->edges[j];
            if(e.cap && g->level[e.to]<0){
                g->level[e.to]=g->level[u]+1;g->queue[count++]=e.to;
            }
        }
    }
    return g->level[g->sink];
}
static int ng_push(ng_graph *g,int u){
    if(u==g->sink)return 1;
    for(int *p=g->cursor+u;*p>=0;*p=g->edges[*p].next){
        ng_edge *e=g->edges+*p;
        if(e->cap && g->level[e->to]==g->level[u]+1 &&
            g->level[e->to]<=g->level[g->sink] && ng_push(g,e->to)){
            --e->cap;++g->edges[*p^1].cap;return 1;
        }
    }
    return 0;
}
/* Split each vertex into an input and an output with unit capacity.
 * Only these edges may enter the cut. Recursion and flow rounds are bounded. */
static int ng_cut(ng_graph *g,int node,int m,int tail,double *best){
    int n=g->n;g->used=0;
    for(int i=0;i<=g->sink;i++)g->head[i]=NG_EMPTY;
    for(int i=0;i<m;i++){
        int u=g->key[i].id;
        if(!ng_link(g,u,u+n,1))return 0;
        if(i<tail&&!ng_link(g,g->source,u,n+1))return 0;
        if(i>=m-tail&&!ng_link(g,u+n,g->sink,n+1))return 0;
        for(int j=g->start[u];j<g->start[u+1];j++){
            int v=g->neighbors[j];
            if(g->label[v]==node&&!ng_link(g,u+n,v,n+1))return 0;
        }
    }
    int rounds=0,flow=0;
    for(int d;(d=ng_level(g))>=0;){
        if(d>128||++rounds>32)return 0;
        memcpy(g->cursor,g->head,(g->sink+1)*sizeof(int));
        int prev=flow;
        while(ng_push(g,g->source))if(++flow>m/6)return 0;
        if(flow==prev)return 0;
    }
    int a=0,b=0;
    for(int t=0;t<m;t++){
        int u=g->ids[t];
        if(g->level[u+n]>=0)a++;
        else if(g->level[u]<0)b++;
    }
    if(a+b+flow!=m||a<m/4||b<m/4)return 0;
    double score=flow+0.012*abs(a-b)+0.32*fmax(0,abs(a-b)-0.08*m);
    if(score<*best){
        *best=score;
        for(int t=0;t<m;t++){
            int u=g->ids[t];
            g->best[u]=g->level[u+n]>=0?2*node:(g->level[u]<0?2*node+1:-node);
        }
    }
    return 1;
}
/* Centered Lanczos on the largest connected component. Inner products use
 * degree weights, so the random walk is self-adjoint. This approximation is
 * only for finding a cut; LU and the electrical certificate never use it. */
static double ng_center(ng_graph *g,int m,double *x,int volume){
    double sum=0,norm=0;
    for(int t=0;t<m;t++){int u=g->ids[t];sum+=g->degree[u]*x[u];}
    double average=sum/volume;
    for(int t=0;t<m;t++){
        int u=g->ids[t];x[u]-=average;norm+=g->degree[u]*x[u]*x[u];
    }
    return sqrt(norm);
}
static int ng_spectral(ng_graph *g,int node,int m){
    int n=g->n,volume=0;
    double a[NG_STEPS],b[NG_STEPS]={0},v[NG_STEPS],diag[NG_STEPS];
    uint32_t seed=1907+node;
    for(int t=0;t<m;t++){
        int u=g->ids[t],d=0;
        for(int j=g->start[u];j<g->start[u+1];j++)d+=g->label[g->neighbors[j]]==node;
        if(!d)return 0;
        volume+=d;g->degree[u]=d;
        seed=seed*1664525u+1013904223u;g->x[u]=seed/4294967296.-.5;
    }
    double norm=ng_center(g,m,g->x,volume);
    int h=0;
    for(int i=0;i<NG_STEPS&&i<m-1&&norm>1.e-11;i++){
        double *x=g->x+n*i,*y=x+n,sum=0;
        double f=1/norm;
        for(int t=0;t<m;t++)x[g->ids[t]]*=f;
        for(int t=0;t<m;t++){
            int u=g->ids[t];double r=0;
            for(int j=g->start[u];j<g->start[u+1];j++){
                int l=g->neighbors[j];if(g->label[l]==node)r+=x[l];
            }
            y[u]=r/g->degree[u]-(i?b[i-1]*x[u-n]:0);
            sum+=x[u]*y[u]*g->degree[u];
        }
        a[i]=sum;
        for(int t=0;t<m;t++){int u=g->ids[t];y[u]-=sum*x[u];}
        norm=b[i]=ng_center(g,m,y,volume);h++;
    }
    if(h<2)return 0;
    /* Bisect for the largest eigenvalue of the small tridiagonal projection.
       Shift above it for two bounded inverse iterations. */
    double lo=-1.01,hi=1.01;
    for(int step=0;step<43;step++){
        double x=(lo+hi)*.5,d=x-a[0];
        for(int i=1;i<h&&d>0;i++)d=x-a[i]-b[i-1]*b[i-1]/d;
        if(d>0)hi=x;else lo=x;
    }
    for(int i=0;i<h;i++)v[i]=1;
    for(int iter=0;iter<2;iter++){
        for(int i=0;i<h;i++){
            double l=i?b[i-1]/diag[i-1]:0;
            diag[i]=hi+1.e-9-a[i]-(i?l*b[i-1]:0);
            if(!(diag[i]>0))return 0;
            if(i)v[i]+=l*v[i-1];
        }
        for(int i=h-1;i>=0;i--)v[i]=(v[i]+(i+1<h?b[i]*v[i+1]:0))/diag[i];
    }
    for(int t=0;t<m;t++){
        int u=g->ids[t];double y=0;
        for(int i=0;i<h;i++)y+=g->x[u+n*i]*v[i];
        if(!isfinite(y))return 0;
        g->key[t]=(ng_key){y,u};
    }
    qsort(g->key,m,sizeof(ng_key),ng_compare);return 1;
}
static int ng_split(ng_graph *g,int node){
    /* Disconnected pieces are assigned whole. A separator is only necessary
       inside a component large enough to dominate this bisection. */
    int total=0,top=0,first=0,n=g->n;
    for(int i=0;i<n;i++)g->cursor[i]=0;
    for(int u=0;u<n;u++)if(g->label[u]==node&&!g->cursor[u]){
        int a=total;g->queue[total++]=u;g->cursor[u]=1;
        for(int j=a;j<total;j++){
            int v=g->queue[j];
            for(int k=g->start[v];k<g->start[v+1];k++){
                int w=g->neighbors[k];
                if(g->label[w]==node&&!g->cursor[w]){
                    g->queue[total++]=w;g->cursor[w]=1;
                }
            }
        }
        g->cursor[u]=total-a;
        if(total-a>top){top=total-a;first=a;}
    }
    if(total<16)return 0;
    int m=0,off=n;
    /* The max-flow workspace is independent of these component lists. */
    for(int i=0;i<total;){
        int cnt=g->cursor[g->queue[i]];
        if(i==first&&top*100>=54*total){
            for(int j=i;j<i+cnt;j++)g->ids[m++]=g->queue[j];
        }else{
            for(int j=i;j<i+cnt;j++)g->label[g->queue[j]]=0;
            for(int j=i;j<i+cnt;j++)g->ids[--off]=g->queue[j];
            g->best[g->ids[off]]=cnt;
        }
        i+=cnt;
    }
    int left=0,right=0;
    if(m){
        double best=1e30;
        if(!ng_spectral(g,node,m))return 0;
        ng_cut(g,node,m,m*32/100,&best);
        ng_cut(g,node,m,m*40/100,&best);
        ng_cut(g,node,m,m*46/100,&best);
        if(best>m*.18)return 0;
        for(int t=0;t<m;t++){
            int u=g->ids[t],l=g->best[u];g->label[u]=l;
            left+=l==2*node;right+=l==2*node+1;
        }
    }
    while(off<n){
        int cnt=g->best[g->ids[off]],side=left>right;
        if(cnt<1||cnt>n-off)return 0;
        for(int i=0;i<cnt;i++)g->label[g->ids[off++]]=2*node+side;
        if(side)right+=cnt;else left+=cnt;
    }
    /* Drop any redundant cut vertex without creating a cross-sibling edge. */
    for(int u=0;u<n;u++)if(g->label[u]==-node){
        int touch=0;
        for(int j=g->start[u];j<g->start[u+1];j++){
            int v=g->label[g->neighbors[j]];
            if(v==2*node)touch|=1;
            if(v==2*node+1)touch|=2;
        }
        if(touch==3)continue;
        if(touch==1||(!touch&&left<=right)){g->label[u]=2*node;left++;}
        else{g->label[u]=2*node+1;right++;}
    }
    return left>=total/5&&right>=total/5;
}
static int ng_ancestor(int a,int b){
    while(a>b)a/=2;
    return a==b;
}
static size_t ng_space(int n,int nz){
    return (size_t)n*(sizeof(ng_key)+(NG_STEPS+1)*sizeof(double))+
        (size_t)(4*nz+4*n)*sizeof(ng_edge)+(size_t)(14*n+9+2*nz)*sizeof(int);
}
/* Returns a postorder of the original columns, with the initial KLU order
 * preserved inside each of the sixteen interiors and fifteen separators. */
static int ng_order(int n,int nz,const int *cc,const int *rr,const int *q,int *order,
                    unsigned char *zones,void *pool){
    if(!pool||n<NG_MIN||n>NG_MAX||nz<n||nz>8*n||cc[0]||cc[n]!=nz)return 0;
    ng_graph g={0};g.n=n;g.cap=4*nz+4*n;g.source=2*n;g.sink=2*n+1;
    g.key=pool;g.x=(double*)(g.key+n);
    g.edges=(ng_edge*)(g.x+(NG_STEPS+1)*n);g.head=(int*)(g.edges+g.cap);
    g.level=g.head+2*n+2;g.cursor=g.level+2*n+2;g.queue=g.cursor+2*n+2;
    g.ids=g.queue+2*n+2;g.label=g.ids+n;g.best=g.label+n;g.degree=g.best+n;
    g.start=g.degree+n;g.neighbors=g.start+n+1;
    memset(g.degree,0,n*sizeof(int));
    for(int j=0;j<n;j++){
        if(cc[j]<0||cc[j]>cc[j+1]||cc[j+1]>nz||q[j]<0||q[j]>=n)return 0;
        int diag=0;
        for(int k=cc[j];k<cc[j+1];k++){
            int i=rr[k];if(i<0||i>=n)return 0;
            if(i==j)diag++;else{g.degree[i]++;g.degree[j]++;}
        }
        if(diag!=1)return 0;
    }
    g.start[0]=0;
    for(int i=0;i<n;i++){
        if(g.degree[i]>128)return 0;
        g.start[i+1]=g.start[i]+g.degree[i];g.label[i]=1;g.degree[i]=0;
    }
    for(int j=0;j<n;j++)for(int k=cc[j];k<cc[j+1];k++){
        int i=rr[k];if(i==j)continue;
        g.neighbors[g.start[i]+g.degree[i]++]=j;
        g.neighbors[g.start[j]+g.degree[j]++]=i;
    }
    /* Each directed stamp is often mirrored. Deduplicate once. */
    int out=0;
    for(int i=0;i<n;i++)g.best[i]=-1;
    for(int u=0;u<n;u++){
        int first=g.start[u];g.start[u]=out;
        for(int i=first;i<g.start[u+1];i++){
            int v=g.neighbors[i];if(g.best[v]!=u){g.best[v]=u;g.neighbors[out++]=v;}
        }
    }
    g.start[n]=out;
    for(int t=1;t<NG_LEAVES;t++)if(!ng_split(&g,t))return 0;
    int count[31]={0},pos[31],sum=0;
    for(int j=0;j<n;j++){
        int u=abs(g.label[j]);if(!u||u>31)return 0;
        for(int k=cc[j];k<cc[j+1];k++){
            int v=abs(g.label[rr[k]]);
            if(!ng_ancestor(u,v)&&!ng_ancestor(v,u))return 0;
        }
        int part=u>=16?u-16:31-u;
        count[part]++;g.best[j]=part;
    }
    if(count[30]>n/18)return 0;
    for(int j=0;j<31;j++){pos[j]=sum;sum+=count[j];}
    if(sum!=n)return 0;
    for(int i=0;i<n;i++)g.degree[i]=0;
    for(int j=0;j<n;j++){
        int u=q[j];if(g.degree[u]++)return 0;
        int part=g.best[u],idx=pos[part]++;
        order[idx]=u;zones[idx]=(unsigned char)part;
    }
    return 1;
}