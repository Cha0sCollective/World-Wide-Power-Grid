/* Bounded immutable elimination recipe. All indices belong to this live matrix. */
typedef struct observation {
    int col[P3_ROWS+1],row[P3_ENTRIES],cc[P3_ROWS+1],rr[P3_ENTRIES+P3_ROWS*9],live[P3_ROWS],keep[P3_ROWS];
    cut steps[P3_ROWS]; term edge[P3_ROWS*6],guards[P3_ENTRIES],delta[P3_ROWS*9];pair_ix load[P3_ENTRIES];
    cut_plan plan;
    int ready;
    pass_rows passive;
} observation;
static int generate(int size0,int entries,void *work,const double *v,observation *fx){
    double (*a)[size0]=work;
    int (*ix)[size0]=(void*)(a+size0);
    unsigned char (*adj)[size0]=(void*)(ix+size0);
    int degree[P3_ROWS]={0},off[P3_ROWS]={0};
    int n=0,edges=0;
    for(int i=0;i<size0;i++){
        for(int k=fx->col[i];k<fx->col[i+1];k++){
            int j=fx->row[k];
            a[i][j]=v[k];ix[i][j]=k+1;
            if(i!=j&&!adj[i][j]){
                adj[i][j]=adj[j][i]=1;degree[i]++;degree[j]++;
            }
        }
    }
    for(;;){
        int size=4,i=-1;
        for(int j=0;j<size0;j++)if(!fx->keep[j]&&!off[j]&&degree[j]<size){size=degree[j];i=j;}
        if(i<0)break;
        double d=a[i][i];int ids[3],t=0;
        for(int j=0;j<size0;j++)if(adj[i][j]){if(t>=3)return 0;ids[t++]=j;}
        if(t!=size||edges+6>size0*6||n>=size0)return 0;
        int skip=d==0||!isfinite(d);
        for(int p=0;p<t;p++)if(fabs(a[i][ids[p]])>fabs(d))skip=1;
        if(skip){fx->keep[i]=1;continue;}
        cut *z=fx->steps+n++;z->i=i;z->first=edges;z->d=d;
        for(int p=0;p<t;p++){int j=ids[p];if(ix[i][j]){fx->edge[edges++]=(term){j,a[i][j]/d};z->nl++;}}
        for(int p=0;p<t;p++){int j=ids[p];if(ix[j][i]){fx->edge[edges++]=(term){j,a[j][i]};z->nu++;}}
        const term *l=fx->edge+z->first,*u=l+z->nl;
        for(int p=0;p<z->nu;p++)for(int q=0;q<z->nl;q++){
            int c=u[p].ix,r=l[q].ix;
            a[c][r]-=l[q].v*u[p].v;
            if(!ix[c][r])ix[c][r]=-1;
        }
        off[i]=1;
        for(int p=0;p<t;p++){
            int r=ids[p];adj[r][i]=0;degree[r]--;
            for(int q=0;q<t;q++)if(p!=q&&!adj[r][ids[q]]){adj[r][ids[q]]=1;degree[r]++;}
        }
    }
    int reduced=0,nz=0,g=0,b=0,nd=0,id[P3_ROWS];
    for(int i=0;i<size0;i++)if(!off[i]){id[i]=reduced;fx->live[reduced++]=i;}
    if(n<1||reduced<1||reduced+n!=size0)return 0;
    for(int c=0;c<size0;c++){
        for(int j=fx->col[c];j<fx->col[c+1];j++)if(off[c]||off[fx->row[j]])fx->guards[g++]=(term){j,v[j]};
        if(off[c])continue;
        for(int r=0;r<size0;r++)if(!off[r]&&ix[c][r]){
            if(nz>=P3_ENTRIES+P3_ROWS*9||!isfinite(a[c][r]))return 0;
            if(ix[c][r]>0)fx->load[b++]=(pair_ix){nz,ix[c][r]-1};
            fx->rr[nz]=id[r];ix[c][r]=++nz;
        }
        fx->cc[id[c]+1]=nz;
    }
    if(g+b!=entries)return 0;
    for(int i=0;i<n;i++){
        const cut *z=fx->steps+i;const term *l=fx->edge+z->first,*u=l+z->nl;
        for(int p=0;p<z->nu;p++)for(int q=0;q<z->nl;q++){
            int c=u[p].ix,r=l[q].ix;
            if(!off[c]&&!off[r]){
                int k=ix[c][r]-1;
                if(k<0||k>=nz||nd>=9*size0)return 0;
                fx->delta[nd++]=(term){k,l[q].v*u[p].v};
            }
        }
    }
    fx->plan=(cut_plan){size0,entries,reduced,nz,g,nd,b,fx->col,fx->row,fx->cc,fx->rr,fx->live,fx->steps,fx->edge,fx->guards,fx->delta,fx->load};
    for(int k=0;k<edges;k++)if(!isfinite(fx->edge[k].v))return 0;
    for(int k=0;k<nd;k++)if(!isfinite(fx->delta[k].v))return 0;
    fx->ready=fill_rows(&fx->passive,&fx->plan,edges,1);
    return 1;
}
