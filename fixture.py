"""Loopback-only RTSP and SIYI test fixture. Needs imageio-ffmpeg."""
import base64, binascii, re, socket, socketserver, struct, subprocess, threading, time
import imageio_ffmpeg

raw = subprocess.check_output([imageio_ffmpeg.get_ffmpeg_exe(), "-loglevel", "error", "-f", "lavfi", "-i", "testsrc2=size=1280x720:rate=15", "-frames:v", "15", "-c:v", "libx264", "-tune", "zerolatency", "-preset", "ultrafast", "-x264-params", "aud=1:repeat-headers=1:slices=1", "-f", "h264", "-"])
nals = re.split(b'\x00\x00\x00?\x01', raw)[1:]
sps,pps = [base64.b64encode(n).decode() for n in nals if n[0]&31 in (7,8)][:2]
frames = []
for nal in nals:
    if nal[0]&31 == 9: frames.append([])
    frames[-1].append(nal)

hevc = subprocess.check_output([imageio_ffmpeg.get_ffmpeg_exe(), "-loglevel", "error", "-f", "lavfi", "-i", "testsrc2=size=1920x1080:rate=15", "-frames:v", "8", "-c:v", "libx265", "-tune", "zerolatency", "-preset", "ultrafast", "-x265-params", "pools=2:log-level=error:aud=1:repeat-headers=1", "-f", "hevc", "-"])
units = re.split(b'\x00\x00\x00?\x01', hevc)[1:]
vps5,sps5,pps5 = [base64.b64encode(n).decode() for n in units if (n[0]>>1)&63 in (32,33,34)][:3]
frames5 = []
for n in units:
    if (n[0]>>1)&63 == 35: frames5.append([])
    frames5[-1].append(n)

def fragments(nal, h265):
    if len(nal) < 1250:
        yield nal
        return
    offset = 2 if h265 else 1
    for i in range(offset,len(nal),1200):
        flags = (128 if i == offset else 0) | (64 if i+1200>=len(nal) else 0)
        header = [98,nal[1],((nal[0]>>1)&63)|flags] if h265 else [(nal[0]&224)|28, (nal[0]&31)|flags]
        yield bytes(header)+nal[i:i+1200]

class Server(socketserver.ThreadingTCPServer):
    daemon_threads = True
    allow_reuse_address = False

class Camera(socketserver.StreamRequestHandler):
    def handle(self):
        try: self.session()
        except (OSError,ValueError): pass

    def session(self):
        udp = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
        udp.bind(('127.0.0.1',0))
        addr = None
        while True:
            line = self.rfile.readline()
            if not line: return
            cmd, url, _ = line.decode().strip().split()
            h265 = 'hevc' in url
            hdr = {}
            while True:
                f = self.rfile.readline().decode().strip()
                if not f: break
                k,v = f.split(':',1)
                hdr[k.lower()] = v.strip()
            s = "RTSP/1.0 200 OK\r\nCSeq: "+hdr["cseq"]+"\r\n"
            body = ""
            if cmd == "OPTIONS": s+="Public: OPTIONS, DESCRIBE, SETUP, PLAY, TEARDOWN\r\n"
            if cmd == "DESCRIBE":
                body = f"v=0\r\no=- 0 0 IN IP4 127.0.0.1\r\ns=Mock\r\nc=IN IP4 127.0.0.1\r\nt=0 0\r\na=control:*\r\nm=video 0 RTP/AVP 96\r\na=rtpmap:96 H264/90000\r\na=fmtp:96 packetization-mode=1;sprop-parameter-sets={sps},{pps}\r\na=control:trackID=0\r\n"
                if h265:
                    body=body.replace("H264","H265").replace(f"packetization-mode=1;sprop-parameter-sets={sps},{pps}",f"sprop-vps={vps5};sprop-sps={sps5};sprop-pps={pps5}")
                s+=f"Content-Type: application/sdp\r\nContent-Base: {url}/\r\nContent-Length: {len(body)}\r\n"
            if cmd == "SETUP":
                tr = hdr["transport"]
                if "client_port" in tr:
                    addr=("127.0.0.1",int(re.search("client_port=(\\d+)",tr)[1]))
                    p = udp.getsockname()[1]
                    tr+=f";server_port={p}-{p+1}"
                s+="Transport: "+tr+"\r\n"
            if cmd in ("SETUP","PLAY"): s+="Session: 12345678\r\n"
            self.wfile.write((s+"\r\n"+body).encode())
            if cmd == "PLAY": break
        print("PLAY",url,"udp" if addr else "tcp",flush=True)
        seq=0
        for i in range(15*90):
            group=frames5[i%len(frames5)] if h265 else frames[i%len(frames)]
            for j,n in enumerate(group):
                for frag in fragments(n,h265):
                    mark=j==len(group)-1 and (len(n)<1250 or frag[2 if h265 else 1]&64)
                    pkt=struct.pack("!BBHII",128,224 if mark else 96,seq&65535,i*6000,42)+frag
                    seq+=1
                    if addr: udp.sendto(pkt,addr)
                    else: self.wfile.write(b'$'+struct.pack('!BH',0,len(pkt))+pkt)
            if 'drop' in url and i==25: return
            time.sleep(1/15)

def control(sock):
    config=struct.pack("<BBHHHB",1,1,1280,720,3000,15)
    recording=struct.pack("<BBHHHB",0,2,1920,1080,12000,30)
    state=0
    toggles=0
    while True:
        b,addr=sock.recvfrom(512)
        if binascii.crc_hqx(b[:-2],0)!=int.from_bytes(b[-2:],"little"): continue
        cmd=b[7]
        payload=b[8:-2]
        if cmd==1: data=bytes([3,3,0,0,12,4,0,0,0,0,0,0])
        elif cmd==2: data=b'7300000000\0\0'
        elif cmd==10: data=bytes([0,0,0,state,1,1,0])
        elif cmd==12 and payload==b'\2':
            toggles+=1
            if toggles != 3: state=1-state
            print('toggle',toggles,flush=True)
            continue
        elif cmd==12 and payload==b'\0':
            cmd=11
            data=b'\0'
        elif cmd==0x20 and payload==b'\1': data=config
        elif cmd==0x20 and payload==b'\0': data=recording
        elif cmd==0x20 and payload==b'\2': data=config
        elif cmd==0x21 and payload==struct.pack("<BBHHHB",0,2,3840,2160,20000,0):
            data=b'\0\1'
            recording=payload[:-1]+b'\x19'
        elif cmd==0x21 and b[8:-2]==struct.pack("<BBHHHB",1,2,1920,1080,4200,0):
            data=b'\1\1'
            config=b[8:-3]+b'\x1e'
        else: continue
        res=b'\x55\x66\x02'+struct.pack('<H',len(data))+b[5:7]+bytes([cmd])+data
        sock.sendto(res+struct.pack("<H",binascii.crc_hqx(res,0)^1),addr)
        sock.sendto(res+struct.pack("<H",binascii.crc_hqx(res,0)),addr)

if __name__ == "__main__":
    serv=Server(("127.0.0.1",18554),Camera)
    sock=socket.socket(socket.AF_INET,socket.SOCK_DGRAM)
    sock.bind(("127.0.0.1",37260))
    threading.Thread(target=control,args=(sock,),daemon=True).start()
    threading.Thread(target=serv.serve_forever,daemon=True).start()
    print('ready',flush=True)
    time.sleep(600)
