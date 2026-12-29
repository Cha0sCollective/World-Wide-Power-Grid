/* The immutable passive elimination plan already orders the degrees.
   Use only when this has been verified. Stream the entries in tape order. */
typedef struct { int end[4]; } pass_runs;
static int describe_pass(pass_runs *out,const cut_plan *p,int edges){
    if(!p || !p->cuts || !p->edges || p->n<1 || p->n>=p->size || edges<0 || edges>6*p->size)return 0;
    int off=0,k=0;
    pass_runs runs={{0}};
    for(int d=1;d<=3;d++){
        while(k<p->size-p->n && p->cuts[k].nl==d){
            const cut *z=p->cuts+k;
            if(z->nu!=d || z->first!=off || (unsigned)z->i>=p->size || off+2*d>edges ||
               !isfinite(z->d) || z->d==0.)return 0;
            for(int j=0;j<2*d;j++){
                const term *e=p->edges+off+j;
                if((unsigned)e->ix>=p->size || !isfinite(e->v))return 0;
            }
            off+=2*d;
            k++;
        }
        runs.end[d]=k;
    }
    if(k!=p->size-p->n || off!=edges)return 0;
    *out=runs;
    return 1;
}
/* Single layout compiled once. Each side is consumed in order.
   No reordering for ordered plans. The optional split test sorts independent rows. */
enum {PASS_N=P3_ROWS};
typedef struct {uint16_t i,a,b,c;} pass_index;
typedef struct {pass_index id[PASS_N];double data[4*PASS_N];} pass_side;
typedef struct {pass_runs shape;pass_side f,b;} pass_rows;
static void fill_side(pass_side *side,const cut_plan *p,const pass_runs *r,int back,int split){
    int count=0,weight=0;
    for(int group=0;group<3;group++){
        int d=back?3-group:group+1;
        int lo=r->end[d-1],n=r->end[d]-lo;
        int seq[PASS_N];
        if(split){
            int last[PASS_N]={0},buckets[PASS_N+1]={0},rank[PASS_N];
            for(int t=0;t<n;t++){
                int j=back?lo+n-1-t:lo+t;
                const cut *c=p->cuts+j;
                const term *a=p->edges+c->first+(back?d:0);
                int level=last[c->i];
                for(int k=0;k<d;k++)if(last[a[k].ix]>level)level=last[a[k].ix];
                rank[t]=level;
                buckets[level]++;
                last[c->i]=level+1;
                if(!back)for(int k=0;k<d;k++)last[a[k].ix]=level+1;
            }
            int offset=0;
            for(int k=0;k<n;k++){int len=buckets[k];buckets[k]=offset;offset+=len;}
            for(int t=0;t<n;t++)seq[buckets[rank[t]]++]=back?lo+n-1-t:lo+t;
        }else{
            for(int t=0;t<n;t++)seq[t]=back?lo+n-1-t:lo+t;
        }
        for(int t=0;t<n;t++){
            const cut *c=p->cuts+seq[t];
            pass_index *row=side->id+count++;
            const term *e=p->edges+c->first+(back?d:0);
            row->i=c->i;row->a=e[0].ix;
            if(d>=2)row->b=e[1].ix;
            if(d==3)row->c=e[2].ix;
            for(int j=0;j<d;j++)side->data[weight++]=e[j].v;
            if(back)side->data[weight++]=c->d;
        }
    }
}
static int fill_rows(pass_rows *out,const cut_plan *p,int edges,int split){
    if(!describe_pass(&out->shape,p,edges))return 0;
    /* Generated tape only. No repeats or references to a previously cut row. */
    unsigned char gone[PASS_N]={0};
    for(int i=0;i<out->shape.end[3];i++){
        const cut *c=p->cuts+i;
        if(gone[c->i])return 0;
        gone[c->i]=1;
        for(int j=0;j<c->nl+c->nu;j++)if(gone[p->edges[c->first+j].ix])return 0;
    }
    fill_side(&out->f,p,&out->shape,0,split);
    fill_side(&out->b,p,&out->shape,1,split);
    return 1;
}
static inline __attribute__((always_inline)) void pass_block(const pass_side *s,double *restrict x,int first,int past,int offset,int d,int back){
    const double *w=s->data+offset;
    for(int k=first;k<past;k++,w+=d+back){
        const pass_index *r=s->id+k;
        double v=x[r->i];
        if(!back){
            x[r->a]-=v*w[0];
            if(d>=2)x[r->b]-=v*w[1];
            if(d>=3)x[r->c]-=v*w[2];
        }else{
            v-=x[r->a]*w[0];
            if(d>=2)v-=x[r->b]*w[1];
            if(d>=3)v-=x[r->c]*w[2];
            x[r->i]=v/w[d];
        }
    }
}
static inline void rows_fwd(const pass_rows *p,double *x){
    const int *e=p->shape.end;
    pass_block(&p->f,x,0,e[1],0,1,0);
    pass_block(&p->f,x,e[1],e[2],e[1],2,0);
    pass_block(&p->f,x,e[2],e[3],2*e[2]-e[1],3,0);
}
static inline void rows_rev(const pass_rows *p,double *x){
    const int *e=p->shape.end;
    int n=e[3],a=n-e[2],b=n-e[1];
    pass_block(&p->b,x,0,a,0,3,1);
    pass_block(&p->b,x,a,b,4*a,2,1);
    pass_block(&p->b,x,b,n,a+3*b,1,1);
}
