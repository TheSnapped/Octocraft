"""terr/*.npz -> worldmap/landchart.png: a byte a chunk. bits 0-2 kind (0 water, 1 open, 2 wood, 3 rough, 4 mountain), 8 a river to cross, 16 way east, 32 way south"""
import numpy as np, numba as nb, glob, sys
from PIL import Image; Image.MAX_IMAGE_PIXELS=None
CX0,CZ0,W,H=-2336,-1184,4672,2368
CLIFF=4
OUT='C:/Users/scorp/Desktop/octocraft/src/main/resources/assets/octocraft/worldmap/landchart.png'
T=np.lib.format.open_memmap('C:/OctocraftTmp/terr/T.npy','w+',np.int16,(H*4,W*4)); T[:]=-999
K=np.zeros((H*4,W*4),np.uint8)      # cells: 0 water, 1 dry, 2 ford
F=np.zeros((H*4,W*4),np.bool_)
n=0
for f in glob.glob('C:/OctocraftTmp/terr/r.*.npz'):
    rx,rz=map(int,f.replace('\\','/').split('/')[-1].split('.')[1:3]); a=np.load(f); t,c=a['T'],a['C']
    x0,z0=(rx*32-CX0)*4,(rz*32-CZ0)*4
    k=np.where(c[...,0]>=8,1,np.where((c[...,0]>=4)|(c[...,0]+c[...,1]>=8),2,0)).astype(np.uint8)
    xs,zs=max(0,x0),max(0,z0); xe,ze=min(W*4,x0+128),min(H*4,z0+128)
    if xe<=xs or ze<=zs: continue
    s=np.s_[zs-z0:ze-z0,xs-x0:xe-x0]
    T[zs:ze,xs:xe]=t[s]; K[zs:ze,xs:xe]=k[s]; F[zs:ze,xs:xe]=(c[...,3]*3>=np.maximum(1,c[...,0]))[s]&(c[...,0][s]>=8); n+=1
print(n,'regions; dry cells',(K==1).sum())
@nb.njit(parallel=True,cache=True)
def narrow(K,R):
    h,w=K.shape; o=np.zeros_like(K)
    for z in nb.prange(h):
        for x in range(w):
            if K[z,x]: continue
            for dx,dz in ((1,0),(0,1),(1,1),(1,-1)):
                a=99; b=99
                for r in range(1,R+1):
                    zz,xx=z+dz*r,x+dx*r
                    if a==99 and 0<=zz<h and 0<=xx<w and K[zz,xx]: a=r
                    zz,xx=z-dz*r,x-dx*r
                    if b==99 and 0<=zz<h and 0<=xx<w and K[zz,xx]: b=r
                if a+b-1<=R: o[z,x]=1; break
    return o
X=narrow(K,4)
@nb.njit(cache=True)
def label(K,X,T,z0,x0,hh,ww,L):
    """components of the walkable cells (rivers to be crossed count) of a window; L: labels"""
    L[:]=0; n=0; st=np.zeros((64,2),np.int64)
    for z in range(hh):
        for x in range(ww):
            if L[z,x] or not(K[z0+z,x0+x] or X[z0+z,x0+x]): continue
            n+=1; L[z,x]=n; st[0,0]=z; st[0,1]=x; d=1
            while d:
                d-=1; a,b=st[d,0],st[d,1]
                for dz,dx in ((0,1),(0,-1),(1,0),(-1,0)):
                    c,e=a+dz,b+dx
                    if not(0<=c<hh and 0<=e<ww) or L[c,e] or not(K[z0+c,x0+e] or X[z0+c,x0+e]): continue
                    if abs(int(T[z0+a,x0+b])-int(T[z0+c,x0+e]))>CLIFF: continue
                    L[c,e]=n; st[d,0]=c; st[d,1]=e; d+=1
    return n
@nb.njit(cache=True)
def main(L):
    """a cell of the largest component of a 4x4 window"""
    best=0; bz=bx=-1
    for k in range(1,17):
        c=0; z1=x1=-1
        for z in range(4):
            for x in range(4):
                if L[z,x]==k:
                    c+=1; z1=z; x1=x
        if c>best: best=c; bz=z1; bx=x1
    return best,bz,bx
@nb.njit(parallel=True,cache=True)
def build(K,X,T,F,W,H):
    O=np.zeros((H,W),np.uint8); M=np.full((H,W,2),-1,np.int8)
    for z in nb.prange(H):
        L=np.zeros((8,8),np.int64)
        for x in range(W):
            if label(K,X,T,z*4,x*4,4,4,L)==0: continue
            c,bz,bx=main(L)
            dry=0; wood=0; riv=0; lo=999; hi=-999
            for a in range(4):
                for b in range(4):
                    k=K[z*4+a,x*4+b]
                    if k:
                        dry+=1; t=int(T[z*4+a,x*4+b]); lo=min(lo,t); hi=max(hi,t)
                    elif X[z*4+a,x*4+b]: riv+=1
                    if F[z*4+a,x*4+b]: wood+=1
            if c<3: continue
            M[z,x,0]=bz; M[z,x,1]=bx
            r=hi-lo
            O[z,x]=(4 if r>16 else 3 if r>8 else 2 if wood>=6 else 1)|(8 if riv>=2 else 0)
    for z in nb.prange(H):
        L=np.zeros((8,8),np.int64)
        for x in range(W):
            if M[z,x,0]<0: continue
            if x+1<W and M[z,x+1,0]>=0:
                label(K,X,T,z*4,x*4,4,8,L)
                if L[M[z,x,0],M[z,x,1]]==L[M[z,x+1,0],4+M[z,x+1,1]]: O[z,x]|=16
            if z+1<H and M[z+1,x,0]>=0:
                label(K,X,T,z*4,x*4,8,4,L)
                if L[M[z,x,0],M[z,x,1]]==L[4+M[z+1,x,0],M[z+1,x,1]]: O[z,x]|=32
    return O
O=build(K,X,np.array(T),F,W,H)
land=(O&7)>0
print('land chunks',land.sum(),'open/wood/rough/mountain',[int(((O&7)==k).sum()) for k in (1,2,3,4)],'rivers',int(((O&8)>0).sum()),'ways east',round(((O&16)>0).sum()/land.sum(),3),'south',round(((O&32)>0).sum()/land.sum(),3))
O[:32]=0; O[-32:]=0; O[:,:32]=0; O[:,-32:]=0      # the rim outside the map
Image.fromarray(O).save(OUT,optimize=True)
import os; print(os.path.getsize(OUT))
