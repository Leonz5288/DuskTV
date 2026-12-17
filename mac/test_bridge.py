import tempfile,unittest,pathlib
from unittest.mock import patch
import bridge

class Checks(unittest.TestCase):
    @patch('bridge.listening',return_value=True)
    @patch('bridge.device')
    def test_switch(self,adb,listener):
        adb.return_value=':0'
        bridge.switch('tv','on')
        self.assertEqual(adb.call_args_list[1].args,('tv','reverse','tcp:10913','tcp:10913'))
        self.assertEqual(adb.call_args.args[-1],bridge.proxy)
        adb.reset_mock()
        adb.return_value=bridge.proxy
        bridge.switch('tv','off')
        self.assertEqual(adb.call_args_list[1].args[-1],':0')
        self.assertEqual(adb.call_args.args,('tv','reverse','--remove','tcp:10913'))
        adb.reset_mock()
        adb.return_value='example:80'
        bridge.switch('tv','on')
        self.assertEqual(adb.call_count,1)

    @patch('bridge.authorized',return_value=True)
    @patch('bridge.device')
    def test_boot(self,adb,verified):
        with tempfile.TemporaryDirectory() as folder, patch.object(bridge,'cfg',pathlib.Path(folder)):
            focus='com.jamdeo.tv.vod/com.ju.main.launcher.LauncherActivity'
            old='a'*36
            new='b'*36
            adb.side_effect=[old,new,'35 0','1',focus,'mWakefulness=Awake',focus,'ok',new]
            for _ in range(3): bridge.boot('tv')
            self.assertEqual(sum('start' in c.args for c in adb.call_args_list),1)
            adb.reset_mock()
            adb.side_effect=['c'*36,'65 0','1','com.spotify.tv.android']
            bridge.boot('tv')
            self.assertFalse(any('start' in c.args for c in adb.call_args_list))

if __name__=='__main__': unittest.main()
