"""per chunk of the 1:500 map: kind of ground, passable to the east / south, height -> C:/OctocraftTmp/terr/r.x.z.npy"""
import numpy as np, numba as nb, zlib, struct, os, sys, time
from multiprocessing import Pool
F='G:/OctocraftMaps/world_1-500/region/'; OUT='C:/OctocraftTmp/terr/'
CX0,CZ0,W,H=-2336,-1184,4672,2368
def h(s):
    v=14695981039346656037
    for c in s.encode(): v=((v^c)*1099511628211)&0xFFFFFFFFFFFFFFFF
    return v
AIR=['air','cave_air','void_air','short_grass','grass','fern','tall_grass','large_fern','dead_bush','dandelion','poppy','blue_orchid','allium','azure_bluet','red_tulip','orange_tulip','white_tulip','pink_tulip','oxeye_daisy','cornflower','lily_of_the_valley','sunflower','lilac','rose_bush','peony','sugar_cane','vine','brown_mushroom','red_mushroom','sweet_berry_bush','torch','wall_torch','snow','oak_sapling','spruce_sapling','birch_sapling','jungle_sapling','acacia_sapling','dark_oak_sapling','wheat','carrots','potatoes','beetroots','fire','cobweb','bamboo_sapling','rail','hanging_roots','glow_lichen','pink_petals','torchflower','powder_snow']
WATER=['water','seagrass','tall_seagrass','kelp','kelp_plant','bubble_column','ice','frosted_ice','lily_pad']
HA=np.array([h('minecraft:'+x) for x in AIR],np.uint64); HW=np.array([h('minecraft:'+x) for x in WATER],np.uint64)
@nb.njit(cache=True)
def u16(b,p): return (np.int64(b[p])<<8)|np.int64(b[p+1])
@nb.njit(cache=True)
def i32(b,p):
    v=(np.int64(b[p])<<24)|(np.int64(b[p+1])<<16)|(np.int64(b[p+2])<<8)|np.int64(b[p+3])
    return v-(1<<32) if v>=(1<<31) else v
@nb.njit(cache=True)
def skip(b,p,t):
    """skips a payload with an explicit stack: returns the position after it"""
    st_t=np.zeros(64,np.int64); st_n=np.zeros(64,np.int64); d=0
    # kinds on the stack: 10 compound, 9 list (element type in st_t high)
    cur=t
    while True:
        if cur==1: p+=1
        elif cur==2: p+=2
        elif cur==3 or cur==5: p+=4
        elif cur==4 or cur==6: p+=8
        elif cur==7: p+=4+i32(b,p)
        elif cur==8: p+=2+u16(b,p)
        elif cur==11: p+=4+4*i32(b,p)
        elif cur==12: p+=4+8*i32(b,p)
        elif cur==9:
            et=np.int64(b[p]); n=i32(b,p+1); p+=5
            st_t[d]=et; st_n[d]=n; d+=1
        elif cur==10:
            st_t[d]=-1; d+=1
        # next
        while True:
            if d==0: return p
            if st_t[d-1]==-1:
                k=np.int64(b[p]); p+=1
                if k==0: d-=1; continue
                p+=2+u16(b,p); cur=k; break
            else:
                if st_n[d-1]<=0: d-=1; continue
                st_n[d-1]-=1; cur=int(st_t[d-1]); break
@nb.njit(cache=True)
def eq(b,p,n,s):
    if n!=len(s): return False
    for i in range(n):
        if b[p+i]!=s[i]: return False
    return True
S_SEC=np.frombuffer(b'sections',np.uint8); S_Y=np.frombuffer(b'Y',np.uint8); S_BS=np.frombuffer(b'block_states',np.uint8); S_PAL=np.frombuffer(b'palette',np.uint8); S_DATA=np.frombuffer(b'data',np.uint8); S_NAME=np.frombuffer(b'Name',np.uint8)
@nb.njit(cache=True)
def cls(b,p,n,HA,HW):
    v=np.uint64(14695981039346656037)
    for i in range(n): v=(v^np.uint64(b[p+i]))*np.uint64(1099511628211)
    for x in HA:
        if x==v: return 0
    for x in HW:
        if x==v: return 1
    if n>6 and b[p+n-6]==108 and b[p+n-5]==101 and b[p+n-4]==97 and b[p+n-3]==118 and b[p+n-2]==101 and b[p+n-1]==115: return 2   # leaves
    if n>4 and b[p+n-4]==95 and b[p+n-3]==108 and b[p+n-2]==111 and b[p+n-1]==103: return 3                                           # _log
    if n>5 and b[p+n-5]==115 and b[p+n-4]==116 and b[p+n-3]==101 and b[p+n-2]==109 and b[p+n-1]==0: return 3
    return 4
@nb.njit(cache=True)
def chunk(b,HA,HW,S_SEC,S_Y,S_BS,S_PAL,S_DATA,S_NAME,top,wat,can):
    """top: ground height (leaves, plants, logs aside); wat: depth of water over it; can: a canopy"""
    vol=np.full((24,4096),-1,np.int8)
    p=3+u16(b,1)
    while True:
        k=np.int64(b[p]); p+=1
        if k==0: break
        n=u16(b,p); q=p+2; p=q+n
        if k==9 and eq(b,q,n,S_SEC):
            p+=1; cnt=i32(b,p); p+=4
            for _ in range(cnt):
                y=-99; pal=np.zeros(4096,np.int8); np_=0; dp=-1; dn=0
                while True:
                    k2=np.int64(b[p]); p+=1
                    if k2==0: break
                    n2=u16(b,p); q2=p+2; p=q2+n2
                    if k2==1 and eq(b,q2,n2,S_Y):
                        y=np.int64(b[p]); y=y-256 if y>127 else y; p+=1
                    elif k2==10 and eq(b,q2,n2,S_BS):
                        while True:
                            k3=np.int64(b[p]); p+=1
                            if k3==0: break
                            n3=u16(b,p); q3=p+2; p=q3+n3
                            if k3==9 and eq(b,q3,n3,S_PAL):
                                p+=1; np_=i32(b,p); p+=4
                                for i in range(np_):
                                    while True:
                                        k4=np.int64(b[p]); p+=1
                                        if k4==0: break
                                        n4=u16(b,p); q4=p+2; p=q4+n4
                                        if k4==8 and eq(b,q4,n4,S_NAME):
                                            m=u16(b,p); pal[i]=cls(b,p+2,m,HA,HW); p+=2+m
                                        else: p=skip(b,p,k4)
                            elif k3==12 and eq(b,q3,n3,S_DATA):
                                dn=i32(b,p); dp=p+4; p+=4+8*dn
                            else: p=skip(b,p,k3)
                    else: p=skip(b,p,k2)
                s=y+4
                if 0<=s<24 and np_>0:
                    if np_==1 or dp<0: vol[s,:]=pal[0]
                    else:
                        bits=4
                        while (1<<bits)<np_: bits+=1
                        per=64//bits; mask=(1<<bits)-1
                        for i in range(4096):
                            w=dp+8*(i//per); sh=(i%per)*bits
                            # big endian long: read the bits
                            v=0
                            for j in range(8): v=(v<<8)|np.int64(b[w+j])
                            vol[s,i]=pal[(v>>sh)&mask]
        else: p=skip(b,p,k)
    for z in range(16):
        for x in range(16):
            y=383; wd=0; c=0; g=-64
            while y>=0:
                v=vol[y>>4,((y&15)<<8)|(z<<4)|x]
                if v==4: g=y-64; break
                if v==1: wd+=1
                elif v==2 and wd==0: c=1
                elif v==3 and wd==0: c=1
                y-=1
            top[z,x]=g; wat[z,x]=wd; can[z,x]=c
sea=None
def region(a):
    rx,rz=a; o=OUT+f'r.{rx}.{rz}.npy'
    if os.path.exists(o): return 0
    global sea
    if sea is None:
        from PIL import Image; Image.MAX_IMAGE_PIXELS=None
        sea=np.array(Image.open('G:/OctocraftMaps/1-500/seamask.png').convert('L'))>127
    try: b=open(F+f'r.{rx}.{rz}.mca','rb').read()
    except FileNotFoundError: return 0
    if len(b)<8192: return 0
    T=np.full((128,128),-999,np.int16); C=np.zeros((128,128,4),np.uint8)   # 4-block cells: height; dry, ford, deep, canopy counts
    top=np.zeros((16,16),np.int16); wat=np.zeros((16,16),np.int16); can=np.zeros((16,16),np.int16)
    n=0
    for i in range(1024):
        cx,cz=rx*32+i%32,rz*32+i//32; mx,mz=cx-CX0,cz-CZ0
        if not(0<=mx<W and 0<=mz<H) or sea[mz,mx]: continue
        off=int.from_bytes(b[i*4:i*4+3],"big")*4096
        if not off: continue
        L=struct.unpack('>I',b[off:off+4])[0]
        if b[off+4]!=2: continue
        d=np.frombuffer(zlib.decompress(b[off+5:off+4+L]),np.uint8)
        chunk(d,HA,HW,S_SEC,S_Y,S_BS,S_PAL,S_DATA,S_NAME,top,wat,can); n+=1
        x,z=(i%32)*4,(i//32)*4
        surf=(top+np.minimum(wat,1)*wat).reshape(4,4,4,4).transpose(0,2,1,3).reshape(4,4,16)
        w4=wat.reshape(4,4,4,4).transpose(0,2,1,3).reshape(4,4,16); c4=can.reshape(4,4,4,4).transpose(0,2,1,3).reshape(4,4,16)
        T[z:z+4,x:x+4]=np.sort(surf,-1)[...,8]
        C[z:z+4,x:x+4,0]=(w4==0).sum(-1); C[z:z+4,x:x+4,1]=(w4==1).sum(-1); C[z:z+4,x:x+4,2]=(w4>1).sum(-1); C[z:z+4,x:x+4,3]=((c4>0)&(w4==0)).sum(-1)
    if n: np.savez_compressed(o[:-4]+'.npz',T=T,C=C); 
    return n
if __name__=='__main__':
    R=[tuple(map(int,f.split('.')[1:3])) for f in os.listdir(F) if f.endswith('.mca')]
    from PIL import Image; Image.MAX_IMAGE_PIXELS=None
    s=np.array(Image.open('G:/OctocraftMaps/1-500/seamask.png').convert('L'))>127
    def land(r):
        x,z=r[0]*32-CX0,r[1]*32-CZ0
        a=s[max(0,z):max(0,z+32),max(0,x):max(0,x+32)]; return a.size and not a.all()
    R=sorted(r for r in R if land(r) and not os.path.exists(OUT+f'r.{r[0]}.{r[1]}.npz'))
    print(len(R),'regions with land',flush=True)
    if len(sys.argv)>1:
        t=time.time(); print(region((3,-20)),time.time()-t); t=time.time(); print(region((4,-20)),time.time()-t); sys.exit()
    t=time.time(); n=0
    with Pool(4) as p:
        for k,c in enumerate(p.imap_unordered(region,R,4)):
            n+=c
            if k%250==0: print(k,n,round(time.time()-t),flush=True)
    print('done',n,time.time()-t)
