import struct,subprocess,os,time
E=lambda t,c,v:struct.pack('<IIHHi',0,0,t,c,v); S=E(0,0,0)
def key(c,v,scan=None): return (E(4,4,scan) if scan else b'')+E(1,c,v)+S
def run(events,orders):
    open('/tmp/pv/ev','wb').write(b'');os.path.exists('/tmp/pv/fifo') and os.remove('/tmp/pv/fifo');os.mkfifo('/tmp/pv/fifo')
    w=os.open('/tmp/pv/fifo',os.O_RDWR)
    p=subprocess.Popen(['qemu-arm-static','./libcontrole.so','teste','/tmp/pv/fifo','/tmp/pv/out'],stdin=subprocess.PIPE,stdout=subprocess.PIPE)
    p.stdin.write(orders.encode());p.stdin.flush();time.sleep(.5)
    for e in events: os.write(w,e);time.sleep(.01)
    time.sleep(.5);p.stdin.close();p.wait(5);out=p.stdout.read().decode().split('\n')
    b=open('/tmp/pv/out','rb').read();ev=[struct.unpack('<IIHHi',b[i:i+16])[2:] for i in range(0,len(b),16)]
    return [l for l in out if l and l[0] in'kL'],[e for e in ev if e[0]==1],ev
o,k,ev=run([key(103,1,1),key(103,0,1),key(114,1,0xc00ea),key(114,2,0xc00ea),key(114,0,0xc00ea),key(139,1),key(139,0),key(172,1),key(172,0)],'i 139 114 115 113\n.\n')
assert o==['k 114 1','k 114 0','k 139 1','k 139 0'],o
assert k==[(1,103,1),(1,103,0),(1,172,1),(1,172,0)],k
assert sum(e[0]==4 for e in ev)==2,ev
o,k,_=run([key(28,1),key(28,0),key(580,1),key(580,2),key(580,0),key(580,1),key(580,0)],'i 139\nl\n')
assert o==['L 580'] and k==[(1,28,1),(1,28,0),(1,580,1),(1,580,0)],(o,k)
# sem notícias, encerra sozinho
t=time.time();p=subprocess.Popen(['qemu-arm-static','./libcontrole.so'],stdin=subprocess.PIPE,stdout=subprocess.PIPE);p.wait(20);assert 11<time.time()-t<15;print('controle ok',p.stdout.read()[:40])
