import tempfile,unittest,time
from pathlib import Path
import relay

class RelayTests(unittest.TestCase):
 def setUp(self):
    self.dir=tempfile.TemporaryDirectory()
    self.old=(relay.STATE,relay.PAIR)
    relay.STATE=Path(self.dir.name);relay.PAIR=relay.STATE/"pair.json"
    self.c={"token":"a"*43}
 def tearDown(self):
    relay.STATE,relay.PAIR=self.old;self.dir.cleanup()
 def test_origin(self):
    self.assertEqual(relay.canonical_dot("https://chatgpt.com/dots/test/?x=1"),"https://chatgpt.com/dots/test")
    for x in ["http://chatgpt.com/dots/a","https://chatgpt.com.evil.test/dots/a","https://u@chatgpt.com/dots/a","https://chatgpt.com/dots/..","https://chatgpt.com/","https://chatgpt.com/dots/a/b"]:
        self.assertEqual(relay.canonical_dot(x),"")
 def test_pair_single_use(self):
    code=relay.issue_pair(self.c);self.assertEqual(len(code),8)
    self.assertTrue(relay.consume_pair(self.c,code));self.assertFalse(relay.consume_pair(self.c,code))
 def test_attempts(self):
    code=relay.issue_pair(self.c);wrong="00000000" if code!="00000000" else "11111111"
    for _ in range(5):self.assertFalse(relay.consume_pair(self.c,wrong))
    self.assertFalse(relay.consume_pair(self.c,code))
 def test_expired(self):
    code=relay.issue_pair(self.c);relay.atomic_json(relay.PAIR,{"expires":time.time()-1,"attempts":0,"digest":relay.code_hash(self.c["token"],code)})
    self.assertFalse(relay.consume_pair(self.c,code))
 def test_auth(self):
    self.assertTrue(relay.authorized(self.c,"Bearer "+"a"*43))
    self.assertFalse(relay.authorized(self.c,"Bearer "+"b"*43));self.assertFalse(relay.authorized(self.c,None))
 def test_ready(self):
    self.assertTrue(relay.can_start({"correct":True,"start":1,"end":0}))
    for s in [{"correct":False,"start":1,"end":0},{"correct":True,"start":2,"end":0},{"correct":True,"start":1,"end":1}]:
        self.assertFalse(relay.can_start(s))
 def test_pcm(self):
    self.assertEqual(relay.RATE*2//50,relay.FRAME)
if __name__=="__main__":unittest.main()
