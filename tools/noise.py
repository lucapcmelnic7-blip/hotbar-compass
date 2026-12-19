# Same maths as gen/Noise.java (64-bit wraparound), vectorised with numpy for previews.
import numpy as np
M=(1<<64)-1
def _u(v): return np.asarray(v).astype(np.uint64)
def mix(h):
    h=_u(h)
    with np.errstate(over='ignore'):
        h ^= h>>np.uint64(33); h*=np.uint64(0xff51afd7ed558ccd)
        h ^= h>>np.uint64(33); h*=np.uint64(0xc4ceb9fe1a85ec53)
        h ^= h>>np.uint64(33)
    return h
def hash2(seed,x,z):
    with np.errstate(over='ignore'):
        x=np.asarray(x).astype(np.int64).astype(np.uint64); z=np.asarray(z).astype(np.int64).astype(np.uint64)
        s=np.uint64(seed & M)
        h=mix(s ^ (x*np.uint64(0x9E3779B97F4A7C15)) ^ (z*np.uint64(0xC2B2AE3D27D4EB4F)))
    return (h>>np.uint64(11)).astype(np.float64)*2.0**-53
def smooth(t): return t*t*(3-2*t)
def value(seed,x,z):
    x0=np.floor(x); z0=np.floor(z); fx=smooth(x-x0); fz=smooth(z-z0)
    x0=x0.astype(np.int64); z0=z0.astype(np.int64)
    a=hash2(seed,x0,z0); b=hash2(seed,x0+1,z0); c=hash2(seed,x0,z0+1); d=hash2(seed,x0+1,z0+1)
    t=a+(b-a)*fx; bo=c+(d-c)*fx; return t+(bo-t)*fz
def octaves(seed,x,z,scale,n):
    s=0;amp=1;norm=0;f=1/scale
    for i in range(n):
        s=s+value(seed+i*101,x*f,z*f)*amp; norm+=amp; amp*=0.5; f*=2.03
    return s/norm
def ridged(seed,x,z,scale,n):
    s=0;amp=1;norm=0;f=1/scale;w=1
    for i in range(n):
        v=1-np.abs(value(seed+i*131,x*f,z*f)*2-1); v=v*v; v=v*w; w=np.minimum(1,v*2)
        s=s+v*amp; norm+=amp; amp*=0.5; f*=2.1
    return s/norm
def quint(t): return t*t*t*(t*(t*6-15)+10)
def grad(seed,x,z):
    """2D gradient noise, about -1..1. Gradient angle from the hash; same as Noise.grad in Java."""
    x0=np.floor(x).astype(np.int64); z0=np.floor(z).astype(np.int64)
    fx=x-x0; fz=z-z0
    def g(ix,iz,dx,dz):
        a=hash2(seed,ix,iz)*2*np.pi
        return np.cos(a)*dx+np.sin(a)*dz
    n00=g(x0,z0,fx,fz); n10=g(x0+1,z0,fx-1,fz); n01=g(x0,z0+1,fx,fz-1); n11=g(x0+1,z0+1,fx-1,fz-1)
    u=quint(fx); v=quint(fz)
    return (n00+(n10-n00)*u + (n01-n00)*v + (n00-n10-n01+n11)*u*v)*1.41
ROT=[(np.cos(a),np.sin(a)) for a in [0.0,0.61,1.27,2.03,2.71,3.37,4.11,4.79]]
def fbm2(seed,x,z,scale,n):
    """Gradient fbm, rotated per octave (no grid look), 0..1."""
    s=0;amp=1;norm=0;f=1/scale
    for i in range(n):
        c,sn=ROT[i]; xr=(x*c-z*sn)*f; zr=(x*sn+z*c)*f
        s=s+grad(seed+i*101,xr,zr)*amp; norm+=amp; amp*=0.5; f*=2.0
    return np.clip(s/norm*0.5+0.5,0,1)
def ridge2(seed,x,z,scale,n):
    s=0;amp=1;norm=0;f=1/scale;w=1
    for i in range(n):
        c,sn=ROT[i]; xr=(x*c-z*sn)*f; zr=(x*sn+z*c)*f
        v=1-np.abs(grad(seed+i*131,xr,zr)); v=v*v; v=v*w; w=np.clip(v*1.6,0,1)
        s=s+v*amp; norm+=amp; amp*=0.5; f*=2.0
    return s/norm
