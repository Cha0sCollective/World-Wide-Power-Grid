/* The full assembly validates this network first. The retained
   reduced coefficients are already in the factor owner's input block.
   KLU writes the factors and separate workspace, never this input. */
#include "step_mask.h"
static int prepare_step(step_mask *w,const cut_plan *p){
    unsigned char requested[P3_ENTRIES]={0},touched[4096]={0};
    if(!w->slots||w->span<=0||w->span>4096||p->nz<1||p->nz>4096||
       p->nload+p->guards!=p->entries||p->ndelta<0||p->ndelta>65535)return 0;
    for(int k=0;k<w->span;k++){
        int code=w->slots[k];
        if(code==0)continue;
        if(code < -p->entries || code>p->entries)return 0;
        requested[abs(code)-1]=1;
    }
    w->reads=0;w->terms=0;
    /* Every potential write must match an original coefficient retained
       in the reduced system. An interior or unknown slot disqualifies it. */
    for(int i=0;i<p->nload;i++){
        int a=p->load[i].from,b=p->load[i].to;
        if((unsigned)a>=p->entries||(unsigned)b>=(unsigned)p->nz)return 0;
        if(!requested[a])continue;
        if(w->reads==STEP_REFRESH_MAX||touched[b])return 0;
        requested[a]=0;touched[b]=1;
        w->load[w->reads].from=a;w->load[w->reads++].to=b;
    }
    for(int i=0;i<p->entries;i++)if(requested[i])return 0;
    for(int i=0;i<p->ndelta;i++){
        int b=p->delta[i].ix;
        if((unsigned)b>=(unsigned)p->nz)return 0;
        if(!touched[b])continue;
        if(w->terms==STEP_EDGES_MAX)return 0;
        w->sub[w->terms++]=i;
    }
    w->plan=p;
    return w->reads>0;
}

static int refresh_step(step_mask *w, wwpg_klu *o,const sparsematrix_t *m){
    const cut_plan *p=o->plan;
    if(!w||w->state<0)return assemble(o,m);
    unsigned fp=_mm_getcsr();
    if(w->state==1 && w->plan==p && (fp&0xffc0)==0x1f80 && (fp&w->flags)==w->flags){
        /* Rewrite all possible destinations, in original source order, and
           reapply all their fixed subtractions in the original order. */
        double *restrict a=o->block;
        for(int k=0;k<w->reads;k++)a[w->load[k].to]=m->m_elements[w->load[k].from];
        for(int k=0;k<w->terms;k++){
            const term *z=p->delta+w->sub[k];
            a[z->ix]-=z->v;
        }
        return p3_finite(a,p->nz);
    }
    w->state=-1;w->checked=0;
    if((fp&0xffc0)!=0x1f80)return assemble(o,m);
    if(!assemble(o,m))return 0;
    /* A successful full pass has checked the entire layout and every
       interior value. Its sticky flags cover all fixed subtractions.
       Require them to be set on entry to any selective pass. */
    w->flags=_mm_getcsr()&63u;
    if(prepare_step(w,p))w->state=1;
    return 1;
}
