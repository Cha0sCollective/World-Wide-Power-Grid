/* After every successful KLU factorization and permutation check.
   Each external destination still receives all subtractions in column order. */
static void cells_forward(wwpg_klu *o,double *restrict w) {
    klu_numeric *v=o->numeric;
    int n=v->n;
    if(!o->groups || !o->maps || !o->groups->rc_ready) {
        klu_lsolve(n,v->Lip,v->Llen,v->LUbx[0],1,w);
        return;
    }
    const rc_map *map=&o->groups->cell_map;
    const double *lu=v->LUbx[0];
    int k=0,g=0;
    for(;;){
        const rc_cell *r=map->cells+g;
        int i=r->start;
        for(;k<i;k++){
            int len=v->Llen[k];
            const double *base=lu+v->Lip[k],*a=base+(len+1)/2;
            const p3_index *row=(const p3_index*)base;
            double x=w[k];int j=0;
            if(len>=3){
                w[row[0]]-=a[0]*x;w[row[1]]-=a[1]*x;w[row[2]]-=a[2]*x;
                j=3;
                if(len>=4){w[row[3]]-=a[3]*x;j=4;}
            }
            for(;j<len;j++)w[row[j]]-=a[j]*x;
        }
        if(k==n)break;
        const double *x=lu+r->lo0,*y=lu+r->lo1;
        double a=w[i],b=w[i+1]-x[0]*a,c=(w[i+2]-x[2]*a)-y[0]*b;
        w[i+1]=b;w[i+2]=c;
        w[r->e0]=((w[r->e0]-x[1]*a)-y[1]*b)-lu[r->lo30]*c;
        w[r->e1]=(w[r->e1]-y[2]*b)-lu[r->lo40]*c;
        w[r->e2]-=lu[r->lo50]*c;
        k+=3;g++;
    }
}
