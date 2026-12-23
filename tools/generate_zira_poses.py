#!/usr/bin/env python3
"""Build full-rig procedural glTF clips on Zira's existing skin. Requires numpy/scipy.
Keeps the original mesh, texture, skin and binary data byte for byte. Coordinates are
glTF Y-up, +Z front. All clips key the same joints so cross-fades reset every limb."""
import argparse, copy, json, math, struct
from pathlib import Path
import numpy as np
from scipy.spatial.transform import Rotation as R, Slerp

def unit(v):
    v=np.asarray(v,dtype=float); return v/max(np.linalg.norm(v),1e-12)

def swing(a,b):
    a,b=unit(a),unit(b); c=np.cross(a,b); sn=np.linalg.norm(c); cs=np.dot(a,b)
    if sn<1e-9:
        if cs>0: return R.identity()
        c=np.cross(a,[1,0,0] if abs(a[0])<.8 else [0,1,0]);return R.from_rotvec(unit(c)*math.pi)
    return R.from_rotvec(c/sn*math.atan2(sn,cs))

class Rig:
    def __init__(self,j,blob):
        self.j=j;self.blob=blob;self.nodes=j['nodes'];self.parent={c:i for i,n in enumerate(self.nodes) for c in n.get('children',[])}
        self.t0=np.array([n.get('translation',[0.,0.,0.]) for n in self.nodes],float)
        self.q0=R.from_quat([n.get('rotation',[0,0,0,1]) for n in self.nodes])
        self.reset();self.restp,self.restr=self.world()
        prim=j['meshes'][0]['primitives'][0]
        self.vertices=self.access(prim['attributes']['POSITION'])
        self.joints=self.access(prim['attributes']['JOINTS_0']).astype(int)
        self.weights=self.access(prim['attributes']['WEIGHTS_0'])
        self.invbind=self.access(j['skins'][0]['inverseBindMatrices']).reshape(-1,4,4).transpose(0,2,1)
        self.skin_nodes=np.asarray(j['skins'][0]['joints'])
        self.vh=np.c_[self.vertices,np.ones(len(self.vertices))]
    def access(self,i):
        a=self.j['accessors'][i]; v=self.j['bufferViews'][a['bufferView']]
        dims={'SCALAR':1,'VEC2':2,'VEC3':3,'VEC4':4,'MAT4':16}[a['type']]
        dt={5126:'<f4',5123:'<u2',5125:'<u4',5121:'u1'}[a['componentType']]
        offset=v.get('byteOffset',0)+a.get('byteOffset',0)
        return np.frombuffer(self.blob,dtype=dt,offset=offset,count=a['count']*dims).reshape(-1,dims)
    def reset(self):
        self.t=self.t0.copy();self.q=list(self.q0)
    def world(self):
        p=[];r=[]
        for i,n in enumerate(self.nodes):
            par=self.parent.get(i)
            if par is None:p.append(self.t[i].copy());r.append(self.q[i])
            else:p.append(p[par]+r[par].apply(self.t[i]));r.append(r[par]*self.q[i])
        return np.asarray(p),r
    def set_world_rot(self,i,rot):
        par=self.parent.get(i);_,r=self.world()
        self.q[i]=r[par].inv()*rot if par is not None else rot
    def hip(self,y,z,tilt=0):
        p,r=self.world(); target=np.array([0,y,z]);delta=target-p[1]
        self.t[1]+=r[0].inv().apply(delta)
        self.set_world_rot(1,R.from_euler('x',tilt,degrees=True)*self.restr[1])
    def torso(self,lean=0,turn=0,headpitch=0,headyaw=0):
        # Pelvis tilt already supplies the body lean; distribute extra movement across spine.
        for i,f in [(2,.40),(3,.33),(4,.27)]:
            _,r=self.world(); self.set_world_rot(i,R.from_euler('xyz',[lean*f,turn*f,0],degrees=True)*r[i])
        _,r=self.world()
        self.set_world_rot(6,R.from_euler('xyz',[headpitch,headyaw,0],degrees=True)*r[6])
    def aim(self,i,child,direction,twist=0):
        # Minimal swing from anatomical REST orientation, not relative to arbitrary Euler axes.
        direction=unit(direction)
        restdir=self.restr[i].apply(self.t0[child])
        rot=swing(restdir,direction)*self.restr[i]
        if twist: rot=R.from_rotvec(direction*math.radians(twist))*rot
        self.set_world_rot(i,rot)
    def limb(self,a,b,c,end,pole):
        p,_=self.world(); start=p[a];end=np.array(end,float)
        l1=np.linalg.norm(self.t0[b]);l2=np.linalg.norm(self.t0[c])
        d=end-start;dist=np.clip(np.linalg.norm(d),abs(l1-l2)+.001,l1+l2-.001);axis=unit(d)
        bend=np.array(pole,float)-axis*np.dot(pole,axis)
        if np.linalg.norm(bend)<1e-6:bend=np.cross(axis,[0,0,1])
        bend=unit(bend); along=(l1*l1-l2*l2+dist*dist)/(2*dist)
        height=math.sqrt(max(l1*l1-along*along,0))
        elbow=start+axis*along+bend*height; endpoint=start+axis*dist
        # Align primary bone axis; use minimal twist preserving original skin orientation.
        self.aim(a,b,elbow-start);self.aim(b,c,endpoint-elbow)
    def hand(self,i,dir,twist=0):
        child=i+5 # middle finger proximal; use hand longitudinal axis for fingers
        # Rest local Y points toward fingers.
        direction=unit(dir)
        rot=swing(self.restr[i].apply([0,1,0]),direction)*self.restr[i]
        if twist:rot=R.from_rotvec(direction*math.radians(twist))*rot
        self.set_world_rot(i,rot)
    def foot(self,i,angle=0):
        self.set_world_rot(i,R.from_euler('x',angle,degrees=True)*self.restr[i])
    def floor(self,cap=.13):
        p,r=self.world();w=np.tile(np.eye(4),(len(self.nodes),1,1))
        w[:,:3,:3]=np.array([q.as_matrix() for q in r]);w[:,:3,3]=p
        skin=w[self.skin_nodes]@self.invbind
        out=np.zeros((len(self.vertices),4))
        for k in range(4):
            out+=np.einsum('nij,nj->ni',skin[self.joints[:,k]],self.vh)*self.weights[:,k:k+1]
        ymin=float(out[:,1].min()); delta=np.clip(.003-ymin,-cap,cap)
        self.t[1]+=r[0].inv().apply([0,delta,0])
        return ymin,delta
    def pose(self,name,phase):
        self.reset()
        breathe=math.sin(phase); sway=math.sin(phase*.999)
        if name=='Zira_Seated':
            self.hip(.135,-.145,-9);self.torso(5+breathe*.8,1.4*sway,-2,2*sway)
        elif name=='Zira_Kneeling':
            self.hip(.455,-.08,0);self.torso(1+breathe*.8,0,0,1.5*sway)
        elif name=='Zira_Crouch':
            self.hip(.46,-.19,16);self.torso(14+breathe*.9,0,-9,2*sway)
        else:
            self.hip(self.restp[1,1],self.restp[1,2],0)
            extra=3 if name=='Zira_Thinking' else 0
            self.torso(extra+breathe*.7,1.1*sway, -4 if name=='Zira_Thinking' else 0, 3*sway)
        for sign,thigh,calf,foot,upper,lower,hand in [(1,55,56,57,8,9,10),(-1,60,61,62,32,33,34)]:
            if name=='Zira_Seated':
                self.limb(thigh,calf,foot,[sign*.25,.165,.365],[sign*.35,1,.7]);self.foot(foot)
            elif name=='Zira_Crouch':
                self.limb(thigh,calf,foot,[sign*.19,.165,.035],[sign*.25,.10,1]);self.foot(foot)
            elif name=='Zira_Kneeling':
                self.aim(thigh,calf,[sign*.11,-.97,.24]);self.aim(calf,foot,[sign*.06,.01,-1]);self.foot(foot,115)
            else:
                # Feet remain in original bind-pose ground contacts.
                self.aim(thigh,calf,self.restp[calf]-self.restp[thigh])
                self.aim(calf,foot,self.restp[foot]-self.restp[calf]);self.foot(foot)
            if name=='Zira_Hands_On_Hips':
                self.limb(upper,lower,hand,[sign*.205,1.065,.065],[sign*1,-.10,-.22])
                self.hand(hand,[-sign*.32,-.85,.38],twist=sign*12)
            elif name in ('Zira_Speaking','Zira_Gesture'):
                # conversational, open-palmed gestures, asymmetric to avoid robotic mirroring.
                amount=.035*math.sin(phase+(0 if sign==1 else 1.7))
                if name=='Zira_Gesture' and sign==1:
                    end=[.28,1.25+amount,.24+amount]
                    handdir=[.35,.70,.55]
                else:
                    end=[sign*(.245+amount),1.15+amount,.23+amount]
                    handdir=[sign*.20,.45,.86]
                self.limb(upper,lower,hand,end,[sign*.7,-1,-.10])
                self.hand(hand,handdir,twist=-sign*28)
            elif name=='Zira_Thinking' and sign==1:
                self.limb(upper,lower,hand,[.105,1.40,.145],[.65,-1,-.1]);self.hand(hand,[-.25,.76,.25],twist=-10)
            elif name=='Zira_Listening':
                self.aim(upper,lower,[sign*.17,-1,.04]);self.aim(lower,hand,[sign*.09,-1,.09])
                self.hand(hand,[sign*.05,-1,.06])
            elif name in ('Zira_Seated','Zira_Crouch'):
                p,_=self.world();k=p[calf]
                # Hands rest outside the knee cap; elbow points down and outward.
                wrist=k+np.array([sign*.055,.067,-.025])
                self.limb(upper,lower,hand,wrist,[sign*.8,-1,-.35])
                self.hand(hand,[sign*.025,-.40,.90],twist=-sign*12)
            else:
                self.aim(upper,lower,[sign*.15,-1,.015]);self.aim(lower,hand,[sign*.08,-1,.02])
                self.hand(hand,[sign*.06,-1,.02])
        ymin,correction=self.floor()
        return np.array([q.as_quat() for q in self.q]),self.t[1].copy(),ymin,correction

def read_glb(path):
    raw=Path(path).read_bytes();n=struct.unpack_from('<I',raw,12)[0];j=json.loads(raw[20:20+n]);off=20+n
    size,typ=struct.unpack_from('<II',raw,off);assert typ==0x004e4942
    return j,raw[off+8:off+8+size]

def main():
    ap=argparse.ArgumentParser();ap.add_argument('source');ap.add_argument('output');args=ap.parse_args()
    j,base=read_glb(args.source);rig=Rig(j,base);binbuf=bytearray(base)
    # Preserve old accessor, bufferView, skin, mesh and original animation data; author
    # new complete channel clips ordered by name. Legacy partial clip is retained last.
    legacy=copy.deepcopy(j.get('animations',[]));j['animations']=[]
    def accessor(arr,typ,limits=False):
        data=np.asarray(arr,dtype='<f4')
        while len(binbuf)%4: binbuf.append(0)
        offset=len(binbuf);raw=data.tobytes();binbuf.extend(raw)
        vi=len(j['bufferViews']);j['bufferViews'].append({'buffer':0,'byteOffset':offset,'byteLength':len(raw)})
        ai=len(j['accessors']);a={'bufferView':vi,'componentType':5126,'count':len(data),'type':typ}
        if limits:a.update(min=[float(np.min(data))],max=[float(np.max(data))])
        j['accessors'].append(a);return ai
    names=['Zira_Idle','Zira_Hands_On_Hips','Zira_Seated','Zira_Kneeling','Zira_Crouch','Zira_Gesture','Zira_Listening','Zira_Thinking','Zira_Speaking']
    joint_ids=[1,2,3,4,5,6,7,8,9,10,31,32,33,34,55,56,57,58,60,61,62,63]
    def add_clip(name,t,q,translations,loop=False):
        if loop:
            q[-1]=q[0];translations[-1]=translations[0]
        for i in range(1,len(q)):
            q[i]=np.where((q[i]*q[i-1]).sum(axis=1,keepdims=True)<0,-q[i],q[i])
        ti=accessor(t,'SCALAR',True);a={'name':name,'samplers':[],'channels':[]}
        for node in joint_ids:
            oi=accessor(q[:,node,:],'VEC4');si=len(a['samplers']);a['samplers'].append({'input':ti,'output':oi,'interpolation':'LINEAR'});a['channels'].append({'sampler':si,'target':{'node':node,'path':'rotation'}})
        oi=accessor(translations,'VEC3');si=len(a['samplers']);a['samplers'].append({'input':ti,'output':oi,'interpolation':'LINEAR'});a['channels'].append({'sampler':si,'target':{'node':1,'path':'translation'}})
        j['animations'].append(a)
    for name in names:
        duration=4.8 if name in ('Zira_Seated','Zira_Kneeling','Zira_Crouch') else 4.
        t=np.linspace(0,duration,17);poses=[rig.pose(name,2*math.pi*i/(len(t)-1)) for i in range(len(t))]
        q=np.asarray([p[0] for p in poses]);translations=np.asarray([p[1] for p in poses])
        add_clip(name,t,q,translations,loop=True)
        print(name,'channels',len(j['animations'][-1]['channels']),'floor pre-adjust range',round(min(x[2] for x in poses),4),round(max(x[2] for x in poses),4))
    # Dedicated floor transitions: eased quaternion motion sampled densely, with skin-space
    # ground correction at every key. Play forward to the pose or backward to stand.
    # This is a grounded procedural transition, not motion capture/foot-lock IK.
    stand=rig.pose('Zira_Idle',0)
    for target,duration in [('Seated',2.0),('Kneeling',1.85),('Crouch',1.55)]:
        finish=rig.pose('Zira_'+target,0)
        turns=[Slerp([0,1],R.from_quat([a,b])) for a,b in zip(stand[0],finish[0])]
        ts=np.linspace(0,duration,41);qs=[];ps=[];max_shift=0
        for t in ts:
            u=t/duration;u=u*u*(3-2*u)
            rig.reset();rig.q=[s([u])[0] for s in turns];rig.t[1]=(1-u)*stand[1]+u*finish[1]
            _,d=rig.floor(.35);max_shift=max(max_shift,abs(d))
            qs.append([r.as_quat() for r in rig.q]);ps.append(rig.t[1].copy())
        add_clip('Zira_To_'+target,ts,np.asarray(qs),np.asarray(ps))
        print('Grounded transition',target,'duration',duration,'max correction',round(max_shift,4))
    j['animations']+=legacy
    # Subtle emission uses the existing approved artwork; no opacity changes or new texture.
    for mat in j.get('materials',[]):
        tex=mat.get('pbrMetallicRoughness',{}).get('baseColorTexture')
        if tex:mat['emissiveTexture']=copy.deepcopy(tex);mat['emissiveFactor']=[.07,.16,.32]
    j['buffers'][0]['byteLength']=len(binbuf)
    while len(binbuf)%4:binbuf.append(0)
    js=json.dumps(j,separators=(',',':')).encode();js+=b' '*(-len(js)%4)
    out=struct.pack('<III',0x46546c67,2,12+8+len(js)+8+len(binbuf))+struct.pack('<II',len(js),0x4e4f534a)+js+struct.pack('<II',len(binbuf),0x004e4942)+binbuf
    assert bytes(binbuf[:len(base)])==base
    Path(args.output).write_bytes(out);print('Size',len(out),'original buffer bytes preserved',len(base),'clips',len(j['animations']))
if __name__=='__main__':main()
