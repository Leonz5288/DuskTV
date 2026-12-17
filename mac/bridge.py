#!/usr/bin/python3
"""DuskTV user agent. No listener, no arbitrary command channel."""
import subprocess, time, socket, re, pathlib
home = pathlib.Path.home()
cfg = home/'.config/dusktv'
adb = str(home/'.local/platform-tools/adb')
finder = str(home/'.local/bin/dusktv-find')
pkg = 'dev.dusk.tv'
proxy = '127.0.0.1:10913'

def command(*args):
    return subprocess.check_output(args,timeout=9,stderr=subprocess.DEVNULL,text=True).strip()

def device(tv,*args):
    return command(adb,'-s',tv,*args)

def authorized(tv):
    path = device(tv,'shell','pm','path',pkg).splitlines()[0].removeprefix('package:')
    if not re.fullmatch(r'/data/app/[\w./=+~-]+/base.apk',path): return False
    return device(tv,'shell','sha256sum',path).split()[0] == (cfg/'apk.sha256').read_text().strip()

def listening():
    try:
        with socket.create_connection(('127.0.0.1',10913),timeout=1): return True
    except OSError: return False

def switch(tv,wanted):
    actual = device(tv,'shell','settings','get','global','http_proxy')
    if actual not in ('',':0','null',proxy): return
    if wanted=='on':
        if not listening(): return
        device(tv,'reverse','tcp:10913','tcp:10913')
        device(tv,'shell','settings','put','global','http_proxy',proxy)
    elif wanted=='off' and actual==proxy:
        device(tv,'shell','settings','put','global','http_proxy',':0')
        device(tv,'reverse','--remove','tcp:10913')

def boot(tv):
    marker=cfg/'last-boot'
    actual=device(tv,'shell','cat','/proc/sys/kernel/random/boot_id')
    if not re.fullmatch('[0-9a-f-]{36}',actual): return
    if not marker.exists():
        marker.write_text(actual)
        return
    if actual==marker.read_text().strip(): return
    uptime=float(device(tv,'shell','cat','/proc/uptime').split()[0])
    if uptime>240:
        marker.write_text(actual)
        return
    if uptime<25 or device(tv,'shell','getprop','sys.boot_completed')!='1': return
    focus=device(tv,'shell','dumpsys window | grep mCurrentFocus')
    if 'com.jamdeo.tv.vod/com.ju.main.launcher.LauncherActivity' not in focus:
        if 'null' not in focus and uptime>60: marker.write_text(actual)
        return
    if 'mWakefulness=Awake' not in device(tv,'shell','dumpsys power | grep mWakefulness='): return
    if not authorized(tv): return
    if 'com.jamdeo.tv.vod/com.ju.main.launcher.LauncherActivity' not in device(tv,'shell','dumpsys window | grep mCurrentFocus'): return
    marker.write_text(actual)
    device(tv,'shell','am','start','-n',pkg+'/.MainActivity')

def work(tv):
    # Only the signed, locally installed build may request a change.
    if not authorized(tv): return
    next_signal=0.0
    while True:
        if device(tv,'shell','getprop','ro.serialno') != (cfg/'serial').read_text().strip(): return
        boot(tv)
        req=device(tv,'shell','run-as',pkg,'sh','-c',"'if test -f files/dusk-request; then cat files/dusk-request; rm -f files/dusk-request; fi'")
        match=re.fullmatch(r'(on|off) ([0-9]{10})',req)
        if match and abs(time.time()-int(match[2]))<12 and authorized(tv):
            switch(tv,match[1])
        if not re.fullmatch(r'[\w.:\[\]-]+',tv): return
        if time.monotonic() >= next_signal:
            next_signal=time.monotonic()+6
            status='ready' if listening() else 'stopped'
            device(tv,'shell','run-as',pkg,'sh','-c',"'echo "+status+" > files/dusk-mac'")
        time.sleep(2)

if __name__=='__main__':
    while True:
        try: work(command(finder))
        except (OSError,subprocess.SubprocessError,IndexError,ValueError): pass
        time.sleep(8)
